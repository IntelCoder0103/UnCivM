package com.unciv.ui.screens.online.land

import com.unciv.logic.online.OnlineBarbarians
import com.unciv.logic.online.vassal.LateSupportCheck
import com.unciv.models.translations.tr
import com.unciv.logic.online.OnlineLands
import com.unciv.ui.screens.online.vassal.VassalTexts
import com.badlogic.gdx.Gdx
import com.unciv.UncivGame
import com.unciv.logic.GameInfo
import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.LandAnswer
import com.unciv.logic.online.MyCalendar
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineLandPlay
import com.unciv.logic.online.vassal.OnlineVassalPlay
import com.unciv.logic.online.OnlineResult
import com.unciv.logic.online.OpenLand
import com.unciv.logic.online.fight.OnlineFightPlay
import com.unciv.logic.online.time.TechGate
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.WaitingPopup
import com.unciv.ui.popups.ToastPopup
import com.unciv.ui.popups.popups
import com.unciv.ui.screens.online.NoConnectionPopup
import com.unciv.ui.screens.online.OnlineEntry
import com.unciv.ui.screens.online.fight.FightMode
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread
import com.unciv.utils.withGLContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

/**
 * My own land, played online on the normal world screen ([WorldScreen.land]): like offline, but the land is sent to the
 * server after every Next turn and when leaving it, what comes home from fights is added while it is open, and an
 * attack on it ends the play (the land is frozen until the fight ends). [names]: usernames by player ID.
 */
class LandMode(private val client: OnlineClient, private val play: OnlineLandPlay, land: OpenLand,
               private val myId: Long, private val names: Map<Long, String>,
               /** Looking at my vassal's land: shown as a spectator, never sent, nothing counted or added */
               val lookOnly: Boolean = false) {
    @Volatile var land: OpenLand = land
        private set
    private var screen: WorldScreen? = null
    private var polling: Job? = null
    /** The last upload got no answer: the land here is ahead of the server; sent again at each look and when leaving */
    @Volatile var unsent = false
        private set
    /** Fight versions whose "your turn" alert was shown */
    private val alerted = HashSet<Pair<Long, Int>>()
    @Volatile private var ended = false

    /** Where leaving the land goes, once it is sent */
    enum class Leave { World, MainMenu, Exit }

    /** The land played: my own, or a taken land I hold */
    private val landId get() = play.landId
    /** Looking at my vassal's land: their civ's ID, which the spectator's screen shows when nothing is selected */
    val lookedAtCiv: String? get() = if (lookOnly) landId.toString() else null
    private val isHome get() = landId == myId
    /** The computer controllers of my taken lands play after my own land's Next turn, one run at a time */
    private val controllersRunning = java.util.concurrent.atomic.AtomicBoolean(false)
    /** My home land still had barbarians when opened or at the last turn: its clearing is told once */
    @Volatile private var hadBarbarians = isHome && OnlineBarbarians.report(land.game)?.clear != true
    /** The tribute I pay my master, in percent, as of the last look */
    @Volatile private var myTribute = 0

    /** My calendar as the server last gave it: its year is the one shown, and its era gate is on the land's game */
    val calendar: MyCalendar? get() = if (lookOnly) null else land.calendar

    /** The username for a civ of this land ([civId] is the player's ID), as the top bar shows it */
    fun nameOf(civId: String) = nameOf(names, civId)

    /** Called by [UncivGame.loadGame] for each new world screen of this land */
    fun attach(screen: WorldScreen) {
        this.screen = screen
        screen.land = this
        if (lookOnly) {
            screen.gameInfo.civilizations.firstOrNull { it.civID == landId.toString() }?.let { screen.setSelectedCiv(it) }
            ToastPopup("You are looking at [${names[landId] ?: "?"}]'s land: nothing can be changed here", screen, 5000)
            return
        }
        // a Next turn's copy carries the gate and pace it was made with: give it the newest, and count research to now
        land.installOn(screen.gameInfo)
        if (unsent) ToastPopup(notSent, screen, 4000)
        startPolling(screen)
    }

    /**
     * In the next-turn thread, after [game] (the land's next turn) was played: sends it. True when the new turn may be
     * shown; no answer counts as true (it is sent again later). Otherwise this mode shows why and reloads or leaves.
     */
    suspend fun afterNextTurn(game: GameInfo): Boolean {
        if (lookOnly) return false
        // a vassal pays their share of the turn's gold income, counted from the game shown before the turn
        val goldBefore = screen?.gameInfo?.getCivilization(landId.toString())?.gold
        if (isHome && myTribute > 0 && goldBefore != null) play.payTribute(land, game, goldBefore, myTribute)
        // the last camp destroyed: barbarian units left anywhere flee, so the land is clear
        if (isHome) OnlineBarbarians.fleeWithoutCamps(game)
        // research counted by time up to now goes with the turn
        land.countResearch(game)
        val answer = play.upload(land, game)
        // left meanwhile (attacked, or gone to a fight): the new turn is not shown here
        if (ended) return false
        if (answer == LandAnswer.Stored && isHome) runControllers()
        if (hadBarbarians && OnlineBarbarians.report(game)?.clear == true) {
            hadBarbarians = false
            Concurrency.runOnGLThread { screen?.let { ToastPopup(BarbarianText.cleared, it, 5000) } }
        }
        return when (answer) {
            LandAnswer.Stored, LandAnswer.Superseded -> { unsent = false; true }
            // the new turn's screen tells it (attach)
            is LandAnswer.NoConnection -> { unsent = true; true }
            else -> { Concurrency.runOnGLThread { refused(answer) }; false }
        }
    }

    /** My taken lands with the controller on play one turn each, in the background */
    private fun runControllers() {
        if (!controllersRunning.compareAndSet(false, true)) return
        Concurrency.run("Controllers") {
            try { OnlineVassalPlay(client, myId).runControllers() } finally { controllersRunning.set(false) }
        }
    }

    /** Sends the land as it is and then leaves: to the online world, the main menu, or out of the app */
    fun leave(to: Leave) {
        val screen = screen ?: return
        if (lookOnly) return exit(to)
        if (screen.isNextTurnUpdateRunning()) { ToastPopup("Wait until the turn is over", screen); return }
        val save = land.saveOf(screen.gameInfo)
        val waiting = WaitingPopup(screen, "Sending your land...").apply { open(force = true) }
        Concurrency.run("LandLeave") {
            val answer = play.uploadSaved(land, save)
            launchOnGLThread {
                waiting.close()
                when (answer) {
                    is LandAnswer.NoConnection -> NoConnectionPopup(screen, onBack = { exit(to) }) { leave(to) }.open(force = true)
                    LandAnswer.MovedOn -> message("Your land changed elsewhere: orders since your last Next turn are not kept.") { exit(to) }
                    is LandAnswer.Refused -> message(answer.message) { exit(to) }
                    // under attack: the online world shows the attack
                    else -> exit(to)
                }
            }
        }
    }

    private fun exit(to: Leave) {
        ended = true
        polling?.cancel()
        screen = null
        val game = UncivGame.Current
        when (to) {
            Leave.World -> OnlineEntry.backToWorld()
            Leave.MainMenu -> game.goToMainMenu()
            Leave.Exit -> { Gdx.app.exit(); return }
        }
        game.forgetWorldScreen()
    }

    private fun refused(answer: LandAnswer) {
        if (ended) return
        when (answer) {
            LandAnswer.UnderAttack -> underAttack(null)
            is LandAnswer.Waiting -> { ended = true; polling?.cancel(); message(answer.message) { exit(Leave.World) } }
            LandAnswer.MovedOn -> message("Your land changed elsewhere: it opens as it is now.") { reopen() }
            is LandAnswer.Refused -> message(answer.message) { reopen() }
            else -> Unit
        }
    }

    /** My calendar, with the time items to use */
    fun openCalendar() {
        val screen = screen ?: return
        if (lookOnly) return
        CalendarPopup(screen, this).open()
    }

    /** The time items in my calendar */
    enum class TimeItem { Machine, Accelerator, ResearchAccelerator }

    /** Uses a time [item]; [then] gets the server's refusal, or null once the calendar moved. Call it on the GL thread. */
    fun useItem(item: TimeItem, then: (String?) -> Unit) {
        // research before now counts at the old pace: the research accelerator starts now
        val screen = screen
        if (item == TimeItem.ResearchAccelerator && screen != null && betweenTurns(screen)) land.countResearch(screen.gameInfo)
        Concurrency.run("UseTimeItem") {
            val result = when (item) {
                TimeItem.Machine -> play.useTimeMachine(land)
                TimeItem.Accelerator -> play.useAccelerator(land)
                TimeItem.ResearchAccelerator -> play.useResearchAccelerator(land)
            }
            launchOnGLThread {
                when (result) {
                    is OnlineResult.Ok -> { calendarChanged(); then(null) }
                    is OnlineResult.Refused -> then(result.message)
                    is OnlineResult.NoConnection -> then("No connection: try again later")
                }
            }
        }
    }

    /** The calendar moved: the screen's game gets the new gate, and the top bar the new year */
    private fun calendarChanged() {
        val screen = screen ?: return
        land.installOn(screen.gameInfo)
        screen.shouldUpdate = true
    }

    private val lateSupport = LateSupportCheck { OnlineVassalPlay(client, myId).sendLateSupport() }

    /** Looks at the server every [pollMillis] while this land's screen is up */
    private fun startPolling(screen: WorldScreen) {
        polling?.cancel()
        polling = Concurrency.run("LandPolling") {
            while (UncivGame.Current.worldScreen === screen && this@LandMode.screen === screen && !ended) {
                delay(pollMillis)
                if (UncivGame.Current.screen !== screen) continue
                look(screen)
                // a master in their land sends their vassals' late support from here too
                if (isHome) lateSupport.poll(System.currentTimeMillis())
            }
        }
    }

    private suspend fun look(screen: WorldScreen) {
        if (unsent) {
            val save = withGLContext { if (betweenTurns(screen)) land.saveOf(screen.gameInfo) else null }
            if (save != null) when (val answer = play.uploadSaved(land, save)) {
                LandAnswer.Stored -> { unsent = false; Concurrency.runOnGLThread { if (this@LandMode.screen === screen) ToastPopup("Your land was sent", screen) } }
                is LandAnswer.NoConnection, LandAnswer.Superseded -> Unit
                else -> { Concurrency.runOnGLThread { refused(answer) }; return }
            }
        }
        val fights = client.myFights()
        if (fights is OnlineResult.Ok) {
            // a fight on a taken land does not include me: it is in the world's running fights
            val onLand = if (isHome) fights.value else (client.runningFights() as? OnlineResult.Ok)?.value.orEmpty()
            val attack = onLand.firstOrNull { it.state == "Running" && it.defenderId == landId }
            if (attack != null) { Concurrency.runOnGLThread { if (this@LandMode.screen === screen) underAttack(attack) }; return }
            Concurrency.runOnGLThread {
                val alerts = screen.popups.filterIsInstance<TurnAlert>()
                val stale = staleTurnAlerts(alerts.map { it.fightId }, fights.value, myId)
                for (alert in alerts) if (alert.fightId in stale) alert.close()
            }
            for (fight in fights.value.filter { it.state == "Running" && it.currentPlayer == myId })
                if (alerted.add(fight.id to fight.version)) Concurrency.runOnGLThread { if (this@LandMode.screen === screen) myTurn(fight) }
        }
        if (isHome) (client.ties() as? OnlineResult.Ok)?.value?.let { myTribute = it.myTribute }
        val yearBefore = land.calendar?.year
        if (play.refreshCalendar(land) is OnlineResult.Ok) Concurrency.runOnGLThread {
            if (this@LandMode.screen !== screen || ended) return@runOnGLThread
            // research counts by time: between turns only, as a Next turn plays on a copy that replaces this game
            val science = if (betweenTurns(screen)) land.installOn(screen.gameInfo)
                else { land.calendar?.let { TechGate.of(it).install(screen.gameInfo) }; 0 }
            if (land.calendar?.year != yearBefore || science > 0) screen.shouldUpdate = true
        }
        val deliveries = play.newDeliveries(land)
        if (deliveries is OnlineResult.Ok && deliveries.value.isNotEmpty()) Concurrency.runOnGLThread {
            if (this@LandMode.screen !== screen || ended) return@runOnGLThread
            // a Next turn plays on a copy of the game: added now, they would be thrown away with it (the next look adds them)
            if (!betweenTurns(screen)) return@runOnGLThread
            play.addDeliveries(land, screen.gameInfo, deliveries.value)
            screen.shouldUpdate = true
            // fights bring units home; a master's tribute and given techs say what they are
            val texts = deliveries.value.map { VassalTexts.deliveryText(OnlineLands.readResult(it.result)).tr(hideIcons = true) }.distinct()
            ToastPopup(texts.joinToString("\n"), screen, 4000)
        }
    }

    /** My land is attacked: it is frozen, so the play here ends without sending it; the fight is where to go */
    private fun underAttack(fight: FightInfo?) {
        val screen = screen ?: return
        if (ended || screen.popups.any { it is UnderAttackPopup }) return
        ended = true
        polling?.cancel()
        val attacker = fight?.players?.firstOrNull { it.role == "Attacker" }?.let { names[it.id] } ?: "Someone"
        UnderAttackPopup(screen, attacker, onWorld = { exit(Leave.World) }) {
            if (fight == null) exit(Leave.World) else openFight(fight)
        }.open(force = true)
    }

    /** It is my turn in a fight elsewhere: going there sends my land first */
    private fun myTurn(fight: FightInfo) {
        val screen = screen ?: return
        val place = names[fight.defenderId] ?: "?"
        TurnAlert(screen, fight.id, place) { sendThenOpen(fight) }.open()
    }

    private fun sendThenOpen(fight: FightInfo) {
        val screen = screen ?: return
        if (screen.isNextTurnUpdateRunning()) { ToastPopup("Wait until the turn is over", screen); return }
        val save = land.saveOf(screen.gameInfo)
        Concurrency.run("LandToFight") {
            when (val answer = play.uploadSaved(land, save)) {
                LandAnswer.Stored, LandAnswer.Superseded, is LandAnswer.NoConnection -> launchOnGLThread { openFight(fight) }
                else -> launchOnGLThread { refused(answer) }
            }
        }
    }

    private fun openFight(fight: FightInfo) {
        ended = true
        polling?.cancel()
        screen = null
        Concurrency.run("LandOpenFight") {
            val result = FightMode.enter(OnlineFightPlay(client, myId), myId, fight.id, names.mapKeys { it.key.toString() })
            if (result !is OnlineResult.Ok) launchOnGLThread {
                OnlineEntry.backToWorld()
                UncivGame.Current.forgetWorldScreen()
            }
        }
    }

    /** Opens the land again as the server has it */
    private fun reopen() {
        if (ended) return
        Concurrency.run("LandReopen") {
            when (val result = play.open()) {
                is OnlineResult.Ok -> {
                    land = result.value
                    unsent = false
                    UncivGame.Current.loadGame(result.value.game, skipPlayerReadyScreen = true, land = this@LandMode)
                }
                else -> launchOnGLThread { exit(Leave.World) }
            }
        }
    }

    private fun message(text: String, then: () -> Unit) {
        val screen = screen ?: return then()
        Popup(screen).apply {
            addGoodSizedLabel(text).row()
            addOKButton { then() }
            open(force = true)
        }
    }

    /** "Your turn" in fight [fightId]; closed by the next look once that is no longer so */
    private class TurnAlert(screen: WorldScreen, val fightId: Long, place: String, onOpen: () -> Unit) : Popup(screen) {
        init {
            addGoodSizedLabel("Your turn in the fight on [$place]'s land", hideIcons = true).padBottom(10f).row()
            addCloseButton("Later")
            addOKButton("Open") { onOpen() }
            equalizeLastTwoButtonWidths()
        }
    }

    private class UnderAttackPopup(screen: WorldScreen, attacker: String, onWorld: () -> Unit, onFight: () -> Unit) : Popup(screen) {
        init {
            addGoodSizedLabel("[$attacker] is attacking your land!", size = 24, hideIcons = true).padBottom(6f).row()
            addGoodSizedLabel("Your land waits until the fight ends. Orders since your last Next turn are not kept.").padBottom(10f).row()
            addCloseButton("World map") { onWorld() }
            addOKButton("Open the fight") { onFight() }
            equalizeLastTwoButtonWidths()
        }
    }

    companion object {
        /** How often an open land looks at the server */
        const val pollMillis = 10_000L

        private const val notSent = "No connection: your land was not sent. It is sent again when the connection is back."

        /**
         * Whether the shown game may be changed or saved for sending: between turns. A Next turn plays on a copy of the
         * game, which then replaces it.
         */
        fun deliveriesMayLand(isPlayersTurn: Boolean, nextTurnRunning: Boolean) = isPlayersTurn && !nextTurnRunning

        private fun betweenTurns(screen: WorldScreen) = deliveriesMayLand(screen.isPlayersTurn, screen.isNextTurnUpdateRunning())

        /** Of the fights whose "your turn" alerts are up ([shown]), those where it is no longer my turn */
        fun staleTurnAlerts(shown: Collection<Long>, fights: List<FightInfo>, myId: Long): List<Long> {
            val myTurns = fights.filter { it.state == "Running" && it.currentPlayer == myId }.map { it.id }.toSet()
            return shown.filter { it !in myTurns }
        }

        /** The username of the player whose ID is [civId], or [civId] itself */
        fun nameOf(names: Map<Long, String>, civId: String) = civId.toLongOrNull()?.let { names[it] } ?: civId

        /**
         * Shows my vassal's land ([landId]) as it is stored, to look at only: I am a spectator in it, and it is never
         * sent back (owner 2026-12-15 "why can't i see my vassal's land?")
         */
        suspend fun look(client: OnlineClient, myId: Long, names: Map<Long, String>, landId: Long): OnlineResult<Unit> {
            val stored = when (val result = client.land(landId)) {
                is OnlineResult.Ok -> result.value
                is OnlineResult.Refused -> return result
                is OnlineResult.NoConnection -> return result
            }
            val game = OnlineLands.open(stored, withDeliveries = false)
            val mode = LandMode(client, OnlineLandPlay(client, myId, landId), OpenLand(game, stored.version, emptyList()), myId, names,
                lookOnly = true)
            val spectator = game.getSpectator(myId.toString())
            UncivGame.Current.loadGame(game, skipPlayerReadyScreen = true, viewAs = spectator.civID, land = mode)
            return OnlineResult.Ok(Unit)
        }

        /** Opens my land, or a taken land I hold ([landId]), on the world screen */
        suspend fun enter(client: OnlineClient, myId: Long, names: Map<Long, String>, landId: Long = myId): OnlineResult<Unit> {
            val play = OnlineLandPlay(client, myId, landId)
            return when (val result = play.open()) {
                is OnlineResult.Ok -> {
                    val mode = LandMode(client, play, result.value, myId, names)
                    UncivGame.Current.loadGame(result.value.game, skipPlayerReadyScreen = true, land = mode)
                    OnlineResult.Ok(Unit)
                }
                is OnlineResult.Refused -> result
                is OnlineResult.NoConnection -> result
            }
        }
    }
}
