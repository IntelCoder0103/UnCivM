package com.unciv.ui.screens.online.fight

import com.unciv.logic.online.vassal.LateSupportCheck
import com.unciv.logic.online.vassal.OnlineVassalPlay
import com.unciv.UncivGame
import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.OnlineResult
import com.unciv.logic.online.fight.FightEnd
import com.unciv.logic.online.fight.OnlineFightPlay
import com.unciv.logic.online.fight.OpenFight
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.popups
import com.unciv.ui.screens.online.NoConnectionPopup
import com.unciv.ui.screens.online.OnlineEntry
import com.unciv.ui.screens.worldscreen.WorldScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

/**
 * An online fight shown on the normal world screen ([WorldScreen.fight]): the fight bar, turns sent to the server, and
 * the screen loaded again whenever the fight moves on. [names]: player names by player ID (= civ ID in the copy).
 */
class FightMode(private val play: OnlineFightPlay, open: OpenFight, private val myId: Long, private val names: Map<String, String>) {
    @Volatile var open: OpenFight = open
        private set
    private var screen: WorldScreen? = null
    private var bar: FightBar? = null
    private var polling: Job? = null
    /** A turn is on its way to the server */
    var sending = false
        private set
    /** The version whose late turn this app already tried to play: once per version */
    private var lateTried = -1
    /** No answer at the last look */
    var offline = false
        private set

    val state get() = open.state
    val isRunning get() = open.info.state == "Running" && state.result == null
    val isMyTurn get() = isRunning && state.currentPlayerId() == myId.toString()
    val isOwner get() = state.defenderId == myId.toString()
    val me get() = myId
    fun nameOf(id: String) = names[id] ?: id

    /** Where the fight bar ends at the bottom, so the notifications start below it */
    fun barBottom(): Float? = bar?.let { it.y - 5f }

    /** Called by [UncivGame.loadGame] for each new world screen of this fight */
    fun attach(screen: WorldScreen) {
        this.screen = screen
        screen.fight = this
        val bar = FightBar(this, screen)
        this.bar = bar
        screen.stage.addActor(bar)
        bar.update()
        startPolling(screen)
    }

    /** Every world-screen update, so after every order: settles a taken town, and a fight that just ended ends my turn */
    fun onWorldUpdate() {
        if (isMyTurn && !sending) {
            FightEnd.checkAfterOrder(state)
            if (state.result != null) endTurn()
        }
        bar?.update()
    }

    fun endTurn() = send { play.endTurn(it) }
    fun switchSide() = send { play.switchSide(it) }
    fun leave() = send { play.leave(it) }

    /**
     * Plays [turn] on a copy of the fight and sends it; the screen shows the fight as it was until the answer, with the
     * map locked. [quiet]: a refusal reloads without a message (a late turn another app played first is nothing the
     * player did). [copy]: the copy sent before, to send again after no answer.
     */
    private fun send(quiet: Boolean = false, copy: OpenFight? = null, turn: suspend (OpenFight) -> OnlineResult<FightInfo>) {
        if (sending) return
        sending = true
        screen?.isPlayersTurn = false
        bar?.update()
        val fight = copy ?: play.forSending(open)
        Concurrency.run("FightTurn") {
            val result = turn(fight)
            launchOnGLThread {
                sending = false
                when (result) {
                    is OnlineResult.Ok -> if (result.value.state == "Running") reload() else showEnd(result.value)
                    // someone else's upload came first, or the fight ended meanwhile: show what the server has
                    is OnlineResult.Refused -> if (quiet) reload() else message(result.message) { reload() }
                    // the same turn goes again: it is never played twice
                    // a late turn that got no answer is tried again at the next look
                    is OnlineResult.NoConnection ->
                        if (quiet) lateTried = -1
                        else screen?.let { NoConnectionPopup(it, onBack = { reload() }) { send(copy = fight, turn = turn) }.open(force = true) }
                }
            }
        }
    }

    private val lateSupport = LateSupportCheck { OnlineVassalPlay(play.client, myId).sendLateSupport() }

    /** Looks at the server every [pollMillis] while this fight's screen is up */
    private fun startPolling(screen: WorldScreen) {
        polling?.cancel()
        polling = Concurrency.run("FightPolling") {
            while (UncivGame.Current.worldScreen === screen && this@FightMode.screen === screen) {
                delay(pollMillis)
                if (UncivGame.Current.screen !== screen) continue
                val latest = play.latest(open.info.id)
                launchOnGLThread { if (this@FightMode.screen === screen) look(latest) }
                // a master in a fight sends their vassals' late support from here too
                lateSupport.poll(System.currentTimeMillis())
            }
        }
    }

    private fun look(latest: OnlineResult<FightInfo>) {
        offline = latest is OnlineResult.NoConnection
        bar?.update()
        if (latest !is OnlineResult.Ok || sending) return
        val info = latest.value
        when {
            info.state != "Running" -> showEnd(info)
            info.version != open.info.version -> reload()
            // the player whose turn it is let the time run out, or is a taken land nobody plays:
            // the computer plays that turn, from whichever app is first
            !isMyTurn && (System.currentTimeMillis() > info.deadline + graceMillis || info.currentPlayer in open.computerRun)
                && lateTried != info.version -> {
                lateTried = info.version
                send(quiet = true) { play.playLateTurn(it) }
            }
        }
    }

    /** Loads the fight as the server has it now */
    fun reload() {
        Concurrency.run("FightReload") {
            when (val result = play.open(open.info.id)) {
                is OnlineResult.Ok -> {
                    if (result.value.info.state != "Running") launchOnGLThread { showEnd(result.value.info) }
                    else {
                        open = result.value
                        UncivGame.Current.loadGame(result.value.state.game, skipPlayerReadyScreen = true,
                            viewAs = myId.toString(), fight = this@FightMode)
                    }
                }
                is OnlineResult.Refused -> launchOnGLThread { message(result.message) { backToOnlineWorld() } }
                is OnlineResult.NoConnection -> launchOnGLThread {
                    screen?.let { NoConnectionPopup(it, onBack = { backToOnlineWorld() }) { reload() }.open(force = true) }
                }
            }
        }
    }

    private fun showEnd(info: FightInfo) {
        polling?.cancel()
        val screen = screen ?: return
        if (screen.popups.any { it is FightResultPopup }) return
        val settings = UncivGame.Current.settings
        FightResults.markShown(info.id, settings.online)
        settings.save()
        FightResultPopup(screen, info.result ?: "The fight is over.") { backToOnlineWorld() }.open(force = true)
    }

    private fun message(text: String, then: () -> Unit) {
        val screen = screen ?: return then()
        Popup(screen).apply {
            addGoodSizedLabel(text).row()
            addOKButton { then() }
            open(force = true)
        }
    }

    /** Leaves the fight's screen for the online world (the fight copy is not autosaved: [WorldScreen.fight] is still set) */
    fun backToOnlineWorld() {
        polling?.cancel()
        screen = null
        OnlineEntry.backToWorld()
        UncivGame.Current.forgetWorldScreen()
    }

    companion object {
        /** How often the fight looks at the server */
        const val pollMillis = 3_000L
        /** After a deadline, how long before an app plays the late turn: a little room for the player's own upload */
        private const val graceMillis = 2_000L

        /** Opens fight [fightId] on the world screen */
        suspend fun enter(play: OnlineFightPlay, myId: Long, fightId: Long, names: Map<String, String>): OnlineResult<Unit> =
            when (val result = play.open(fightId)) {
                is OnlineResult.Ok -> {
                    val mode = FightMode(play, result.value, myId, names)
                    UncivGame.Current.loadGame(result.value.state.game, skipPlayerReadyScreen = true, viewAs = myId.toString(), fight = mode)
                    OnlineResult.Ok(Unit)
                }
                is OnlineResult.Refused -> result
                is OnlineResult.NoConnection -> result
            }
    }
}
