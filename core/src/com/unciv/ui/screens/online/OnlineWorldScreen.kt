package com.unciv.ui.screens.online

import com.unciv.ui.components.ButtonPurpose
import com.unciv.logic.online.Me
import com.unciv.ui.screens.online.land.BarbarianText
import com.unciv.models.translations.tr
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.graphics.Color
import com.unciv.logic.GameInfo
import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.fight.FightRole
import com.unciv.logic.online.fight.OnlineFightPlay
import com.unciv.ui.popups.ToastPopup
import com.unciv.ui.screens.online.fight.ChooseUnitsPopup
import com.unciv.ui.screens.online.fight.FightAction
import com.unciv.ui.screens.online.fight.FightAlert
import com.unciv.ui.screens.online.fight.FightChoices
import com.unciv.ui.screens.online.fight.FightMode
import com.unciv.ui.screens.online.land.LandMode
import com.unciv.ui.screens.online.fight.FightResultPopup
import com.unciv.ui.screens.online.fight.FightResults
import com.unciv.ui.screens.online.fight.MyFightsPanel
import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.OnlineLands
import com.unciv.logic.online.OnlineResult
import com.unciv.logic.online.OnlineWorldView
import com.unciv.logic.online.Player
import com.unciv.models.ruleset.RulesetCache
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.KeyCharAndCode
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.popups.Popup
import com.unciv.ui.popups.WaitingPopup
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread
import kotlinx.coroutines.Job
import com.unciv.logic.online.pollWhile
import com.unciv.logic.online.Choice
import com.unciv.logic.online.Ties
import com.unciv.logic.online.vassal.OnlineVassalPlay
import com.unciv.ui.screens.online.vassal.ChoicePopup
import com.unciv.ui.screens.online.vassal.GiveTechPopup
import com.unciv.ui.screens.online.vassal.VassalExtras
import com.unciv.logic.online.SupportRequest
import com.unciv.ui.popups.ConfirmPopup
import com.unciv.ui.screens.online.vassal.Decisions
import com.unciv.ui.screens.online.vassal.VassalActions
import com.unciv.ui.screens.online.vassal.VassalTexts
import com.unciv.ui.screens.online.vassal.VassalsPopup

/** The shared online world: every player's hex, mine and my neighbours marked. Look only; no attacks in v1. */
class OnlineWorldScreen : BaseScreen() {
    private val online = game.settings.online
    private val vanilla = RulesetCache.getVanillaRuleset()
    private val loading = "Loading the world...".toLabel(fontSize = 24)
    private var holder: OnlineKingdomMap? = null
    private val panel = NeighbourPanel(vanilla) { centreOn(it) }
    private var updates: Job? = null
    private var fightUpdates: Job? = null
    /** Every running fight in the world, for the marks and for what I can do to a land */
    private var running = emptyList<FightInfo>()
    /** Attacks on my land already announced */
    private val alerted = HashSet<Long>()
    private val fightsPanel = MyFightsPanel { openFight(it) }
    /** My choices, master, vassals and taken lands as the server last gave them */
    private var ties = Ties()
    /** Capital choices already offered here: Later closes one until the screen opens again */
    private val offeredChoices = HashSet<Long>()
    /** Support requests already told, by fight */
    private val alertedSupport = HashSet<Long>()
    private var disposed = false
    private val shown get() = !disposed && game.screen === this
    var view: OnlineWorldView? = null
        private set

    init {
        loading.setPosition(stage.width / 2 - loading.prefWidth / 2, stage.height / 2)
        stage.addActor(loading)
        globalShortcuts.add(KeyCharAndCode.BACK) { game.popScreen() }
        load()
    }

    private fun load() {
        Concurrency.run("OnlineWorld") {
            val client = OnlineEntry.client(online)
            val me = client.me()
            if (me !is OnlineResult.Ok) { launchOnGLThread { if (shown) problem(me) }; return@run }
            // the first visit after choosing a country makes the starter land
            val land = OnlineLands.ensureMyLand(client, me.value)
            if (land !is OnlineResult.Ok) { launchOnGLThread { if (shown) problem(land) }; return@run }
            // what came home from fights goes into the land now, so its units have their lasting IDs
            OnlineLands.settle(client, me.value.id)
            // no game map: the world map is a meadow with the lands placed by hex maths (owner 2026-12-11)
            val players = client.players()
            if (players !is OnlineResult.Ok) { launchOnGLThread { if (shown) problem(players) }; return@run }
            launchOnGLThread { if (shown) show(me.value.username, players.value.players) }
        }
    }

    private fun problem(result: OnlineResult<*>) {
        when (result) {
            is OnlineResult.NoConnection -> NoConnectionPopup(this, onBack = { game.popScreen() }) { load() }.open(force = true)
            is OnlineResult.Refused -> Popup(this).apply {
                addGoodSizedLabel(result.message).row()
                addButton("Back", style = ButtonPurpose.Leave.style()) { game.popScreen() }
                open(force = true)
            }
            is OnlineResult.Ok -> Unit
        }
    }

    private fun show(username: String, players: List<Player>) {
        ImageGetter.setNewRuleset(vanilla, ignoreIfModsAreEqual = true)
        loading.remove()
        val holder = OnlineKingdomMap { hex -> tapped(hex) }
        this.holder = holder
        holder.setSize(stage.width, stage.height)
        stage.addActor(holder)
        stage.scrollFocus = holder   // the mouse wheel zooms at once, without a click first
        stage.addActor(buttons())
        stage.addActor(panel)
        fightsPanel.isVisible = false
        stage.addActor(fightsPanel)
        refresh(players, username)
        // owner 2026-12-11 "world map looks much different from design": the design's hexes are 235 px wide on a 1280 px
        // wide window; ours are 150 map units (KingdomLayout)
        holder.zoom(designZoom)
        holder.centreOn(view!!.myPosition(), immediately = true)
        startUpdates()
        startFightUpdates()
    }

    /** Asks for my fights and every running fight now and then every [fightSeconds] while the screen is shown */
    private fun startFightUpdates() {
        fightUpdates?.cancel()
        fightUpdates = Concurrency.run("OnlineFightUpdates") {
            suspend fun look() {
                val client = OnlineEntry.client(online)
                val mine = client.myFights()
                val all = client.runningFights()
                val ties = client.ties()
                // my vassals who let the time pass: my app sends their units
                val myId = view?.myPlayer?.id
                if (myId != null && ties is OnlineResult.Ok && ties.value.supportAsking.any { it.state == "Waiting" })
                    OnlineVassalPlay(client, myId).sendLateSupport()
                launchOnGLThread {
                    if (shown && mine is OnlineResult.Ok && all is OnlineResult.Ok) showFights(mine.value, all.value)
                    if (shown && ties is OnlineResult.Ok) showTies(ties.value)
                }
            }
            look()
            pollWhile(fightSeconds * 1000L, shown = { shown }) { look() }
        }
    }

    private fun showFights(mine: List<FightInfo>, all: List<FightInfo>) {
        running = all
        view?.let { refresh(it.players) }
        val view = view ?: return
        val myId = view.myPlayer?.id ?: return
        val names = view.players.associate { it.id to it.username }
        fightsPanel.show(mine, myId, names)
        fightsPanel.setPosition(10f, 10f)
        for (fight in mine)
            if (fight.state == "Running" && fight.defenderId == myId && alerted.add(fight.id)) {
                val attacker = fight.players.firstOrNull { it.role == "Attacker" }?.let { names[it.id] } ?: "?"
                FightAlert(this, attacker) { openFight(fight) }.open()
            }
        // results of fights that ended since the last look, also while the app was closed
        val remembered = online.resultsUser to online.shownResults.toList()
        val results = FightResults.toShow(mine, online)
        if (remembered != online.resultsUser to online.shownResults.toList()) game.settings.save()
        for (fight in results) FightResultPopup(this, fight.result ?: "The fight is over.") {}.open()
    }

    private fun names() = view?.players.orEmpty().associate { it.id to it.username }

    /** New ties: a capital I took offers its choice once */
    private fun showTies(ties: Ties) {
        this.ties = ties
        for (choice in ties.choicesToMake) if (offeredChoices.add(choice.fightId)) offerChoice(choice)
        // my master asks for units: told once per fight
        for (request in ties.supportAsked.filter { it.state == "Waiting" }) if (alertedSupport.add(request.fightId)) {
            val text = VassalTexts.supportText(request, names(), System.currentTimeMillis())
            ConfirmPopup(this, text, "Send units", isConfirmPositive = true) { openVassals() }.open()
        }
        // what the takers of my capital chose, each told once
        val remembered = online.decidedUser to online.shownDecided.toList()
        val decided = Decisions.toShow(ties.decided, online)
        if (remembered != online.decidedUser to online.shownDecided.toList()) game.settings.save()
        for (decision in decided) FightResultPopup(this, VassalTexts.decidedText(decision, names())) {}.open()
    }

    /** Later closes the popup; the choice stays in the Vassals popup until made or late */
    private fun offerChoice(choice: Choice) =
        ChoicePopup(this, choice, names(), System.currentTimeMillis()) { choose(choice, it) }.open()

    private fun choose(choice: Choice, what: String) {
        val me = view?.myPlayer ?: return
        val waiting = waiting("Sending your choice...")
        Concurrency.run("Choose") {
            val client = OnlineEntry.client(online)
            val result = OnlineVassalPlay(client, me.id).choose(choice, what, me.nation)
            val players = client.players()
            launchOnGLThread {
                waiting.close()
                if (result is OnlineResult.Ok) showTies(result.value) else {
                    // offered again at the next look, while it is still open
                    offeredChoices.remove(choice.fightId)
                    say(result)
                }
                if (players is OnlineResult.Ok && shown) refresh(players.value.players)
            }
        }
    }

    /** A call that answers with my ties: shown, or its refusal told */
    private fun tiesCall(text: String, done: String? = null, then: (() -> Unit)? = null,
                         call: suspend (com.unciv.logic.online.OnlineClient) -> OnlineResult<Ties>) {
        val waiting = waiting(text)
        Concurrency.run("Ties") {
            val client = OnlineEntry.client(online)
            val result = call(client)
            val players = client.players()
            launchOnGLThread {
                waiting.close()
                if (result is OnlineResult.Ok) {
                    showTies(result.value)
                    if (done != null) ToastPopup(done, this@OnlineWorldScreen, 4000)
                    then?.invoke()
                } else say(result)
                if (players is OnlineResult.Ok && shown) refresh(players.value.players)
            }
        }
    }

    /** The Vassals popup, with the world's settings it needs (the tribute limit) read first */
    private fun openVassals() {
        val myId = view?.myPlayer?.id ?: return
        val waiting = waiting("Loading...")
        Concurrency.run("Vassals") {
            val settings = OnlineEntry.client(online).settings()
            launchOnGLThread {
                waiting.close()
                if (settings !is OnlineResult.Ok) return@launchOnGLThread say(settings)
                val myAttack = running.firstOrNull { fight -> fight.players.any { it.id == myId && it.role == "Attacker" && !it.left } }?.id
                VassalsPopup(this@OnlineWorldScreen, ties, names(), System.currentTimeMillis(),
                    VassalExtras(settings.value.maxTributePercent, myAttack), vassalActions(settings.value.supportArmies)).open()
            }
        }
    }

    private fun vassalActions(supportArmies: Int) = object : VassalActions {
        override fun revolt() = tiesCall("Revolting...") { it.revolt() }
        override fun answer(requestId: Long, approve: Boolean) = tiesCall("Sending your answer...") { it.answerRequest(requestId, approve) }
        override fun setController(landId: Long, on: Boolean) = tiesCall("Sending...") { it.setController(landId, on) }
        override fun openHeld(landId: Long) = openLand(landId)
        override fun lookAt(vassalId: Long) = this@OnlineWorldScreen.lookAt(vassalId)
        override fun choose(choice: Choice) = offerChoice(choice)
        override fun setTribute(vassalId: Long, percent: Int) = tiesCall("Setting the tribute...", then = { openVassals() }) { it.setTribute(vassalId, percent) }
        override fun askSupport(fightId: Long, vassalId: Long) =
            tiesCall("Asking for support...", "Asked [${names()[vassalId] ?: "?"}] for units") { it.askSupport(fightId, vassalId) }
        override fun giveTech(receiverId: Long) = offerTechs(receiverId)
        override fun sendSupport(request: SupportRequest) = chooseSupport(request, supportArmies)
    }

    /** The techs I can give [receiverId]: chosen, one is given for gems */
    private fun offerTechs(receiverId: Long) {
        val me = view?.myPlayer ?: return
        val receiver = names()[receiverId] ?: "?"
        val waiting = waiting("Looking at both lands...")
        Concurrency.run("Techs") {
            val client = OnlineEntry.client(online)
            val play = OnlineVassalPlay(client, me.id)
            val techs = play.givable(receiverId)
            val calendar = client.myCalendar()
            val settings = client.settings()
            launchOnGLThread {
                waiting.close()
                val problem = listOf(techs, calendar, settings).firstOrNull { it !is OnlineResult.Ok }
                if (problem != null) return@launchOnGLThread say(problem)
                val gems = (calendar as OnlineResult.Ok).value.gems
                GiveTechPopup(this@OnlineWorldScreen, receiver, (techs as OnlineResult.Ok).value, (settings as OnlineResult.Ok).value.techGemCost, gems) { tech ->
                    val giving = waiting("Giving [$tech]...")
                    Concurrency.run("GiveTech") {
                        val given = play.giveTech(receiverId, tech)
                        launchOnGLThread {
                            giving.close()
                            // translated here without icons: a toast would put the tech's font icon before its name
                            if (given is OnlineResult.Ok) ToastPopup("[$tech] given to [$receiver]".tr(hideIcons = true), this@OnlineWorldScreen, 4000)
                            else say(given)
                        }
                    }
                }.open()
            }
        }
    }

    /** Units of my land, at most [most], go to my master's fight */
    private fun chooseSupport(request: SupportRequest, most: Int) {
        val view = view ?: return
        val me = view.myPlayer ?: return
        val defender = view.players.firstOrNull { it.id == request.defenderId } ?: return
        Concurrency.run("Support") {
            val client = OnlineEntry.client(online)
            val land = client.land(me.id)
            val game = (land as? OnlineResult.Ok)?.let { OnlineLands.open(it.value) }
            launchOnGLThread {
                if (game == null) return@launchOnGLThread say(land)
                ChooseUnitsPopup(this@OnlineWorldScreen, game, me.id.toString(), most) { unitIds ->
                    val sending = waiting("Sending your units...")
                    Concurrency.run("SendSupport") {
                        val side = OnlineFightPlay(client, me.id).entrySide(defender, me)
                        val sent = OnlineVassalPlay(client, me.id).sendSupport(request, unitIds, side)
                        val ties = client.ties()
                        launchOnGLThread {
                            sending.close()
                            if (sent is OnlineResult.Ok) ToastPopup("Your units go to [${names()[request.masterId] ?: "?"}]'s fight", this@OnlineWorldScreen, 4000)
                            else say(sent)
                            if (ties is OnlineResult.Ok) showTies(ties.value)
                        }
                    }
                }.open()
            }
        }
    }

    /** Plays my own land; while it is under attack, the fight opens instead (the land waits until it ends) */
    private fun openMyLand() {
        val view = view ?: return
        val me = view.myPlayer ?: return
        ties.waitingFor?.let { return say(OnlineResult.Refused(423, VassalTexts.waitingText(it, names()))) }
        running.firstOrNull { it.defenderId == me.id }?.let { attack ->
            ToastPopup("Your land is under attack: it waits until the fight ends", this, 3000)
            return openFight(attack)
        }
        openLand(me.id)
    }

    /** Opens my own land or a taken land I hold ([landId]) */
    private fun openLand(landId: Long) {
        val view = view ?: return
        val me = view.myPlayer ?: return
        running.firstOrNull { it.defenderId == landId && landId != me.id }?.let {
            return say(OnlineResult.Refused(423, "That land is under attack: it waits until the fight ends"))
        }
        val waiting = waiting(if (landId == me.id) "Opening your land..." else "Opening the land...")
        Concurrency.run("OpenLand") {
            val result = LandMode.enter(OnlineEntry.client(online), me.id, view.players.associate { it.id to it.username }, landId)
            launchOnGLThread {
                waiting.close()
                if (result !is OnlineResult.Ok) say(result)
            }
        }
    }

    /** Shows my vassal's land ([landId]) to look at, changing nothing */
    private fun lookAt(landId: Long) {
        val view = view ?: return
        val me = view.myPlayer ?: return
        val waiting = waiting("Opening the land...")
        Concurrency.run("LookAtLand") {
            val result = LandMode.look(OnlineEntry.client(online), me.id, view.players.associate { it.id to it.username }, landId)
            launchOnGLThread {
                waiting.close()
                if (result !is OnlineResult.Ok) say(result)
            }
        }
    }

    private fun openFight(fight: FightInfo) {
        val view = view ?: return
        val me = view.myPlayer ?: return
        val waiting = waiting("Opening the fight...")
        Concurrency.run("OpenFight") {
            val play = OnlineFightPlay(OnlineEntry.client(online), me.id)
            val result = FightMode.enter(play, me.id, fight.id, view.players.associate { it.id.toString() to it.username })
            launchOnGLThread {
                waiting.close()
                if (result !is OnlineResult.Ok) say(result)
            }
        }
    }

    /** What I chose to do to [target]'s land, with units from my [land] */
    private fun act(action: FightAction, target: Player, land: GameInfo) {
        val view = view ?: return
        val me = view.myPlayer ?: return
        if (action == FightAction.AskToAttack)
            return tiesCall("Asking your master...", "Asked [${names()[me.masterId] ?: "?"}] to let you attack [${target.username}]") {
                it.askToAttack(target.id)
            }
        ChooseUnitsPopup(this, land, me.id.toString()) { unitIds ->
            val waiting = waiting(if (action == FightAction.Attack) "Starting the fight..." else "Joining the fight...")
            Concurrency.run("FightAction") {
                val play = OnlineFightPlay(OnlineEntry.client(online), me.id)
                val names = view.players.associate { it.id.toString() to it.username }
                val fight = running.firstOrNull { it.defenderId == target.id }
                // my army enters from my hex, or from a land I took next to the target
                val from = view.attackFrom(target) ?: me
                val result: OnlineResult<*> = when {
                    action == FightAction.Attack -> when (val started = play.attack(target, me, unitIds, from)) {
                        is OnlineResult.Ok -> FightMode.enter(play, me.id, started.value.id, names)
                        else -> started
                    }
                    fight == null -> OnlineResult.Refused(409, "The fight is over")
                    else -> play.join(fight, target, me, if (action == FightAction.Help) FightRole.Helper else FightRole.Attacker, unitIds, from)
                }
                launchOnGLThread {
                    waiting.close()
                    when {
                        result !is OnlineResult.Ok -> say(result)
                        action != FightAction.Attack -> {
                            ToastPopup("Your units join the fight at the next turn.", this@OnlineWorldScreen, 4000)
                            startFightUpdates()
                        }
                    }
                }
            }
        }.open()
    }

    private fun waiting(text: String) = WaitingPopup(this, text).apply { open(force = true) }

    private fun say(result: OnlineResult<*>) {
        val text = when (result) {
            is OnlineResult.Refused -> result.message
            is OnlineResult.NoConnection -> "Cannot reach the online server."
            is OnlineResult.Ok -> return
        }
        Popup(this).apply {
            addGoodSizedLabel(text).row()
            addOKButton {}
            open(force = true)
        }
    }

    /** Asks for the player list every [updateSeconds] while the screen is shown; a missed answer shows a note only */
    private fun startUpdates() {
        updates?.cancel()
        updates = Concurrency.run("OnlineWorldUpdates") {
            pollWhile(updateSeconds * 1000L, shown = { shown }) {
                val result = OnlineEntry.client(online).players()
                launchOnGLThread {
                    if (!shown) return@launchOnGLThread
                    when (result) {
                        is OnlineResult.Ok -> refresh(result.value.players)
                        else -> panel.setOffline(true)
                    }
                }
            }
        }
    }

    /** Another screen is shown over this one (a land, a fight): the terrain paintings are let go, and load again
     *  when this one is back (owner 2026-12-14, "reduce CPU or RAM on legacy phones") */
    override fun hide() = WorldTerrainLayer.releaseShared()

    override fun dispose() {
        disposed = true
        updates?.cancel()
        fightUpdates?.cancel()
        super.dispose()
    }

    /** Shows a new player list: badges, own and neighbour tints */
    fun refresh(players: List<Player>, username: String = view?.me ?: online.username) {
        val holder = holder ?: return
        val view = OnlineWorldView(players, username)
        this.view = view
        holder.show(view, vanilla, running.map { it.defenderId }.toSet())
        panel.show(view)
        panel.pack()
        panel.setPosition(stage.width - panel.width - 10f, stage.height - panel.height - 10f)
    }

    fun centreOn(position: HexCoord) = holder?.centreOn(position)

    private fun buttons() = Table().apply {
        defaults().pad(10f)
        add("Back".toTextButton(ButtonPurpose.Leave.style()).apply { onActivation { game.popScreen() } })
        add("My country".toTextButton().apply { onActivation { view?.let { centreOn(it.myPosition()) } } })
        add("My land".toTextButton().apply { onActivation { openMyLand() } })
        add("Vassals".toTextButton().apply { onActivation { openVassals() } })
        pack()
        setPosition(0f, this@OnlineWorldScreen.stage.height - height)
    }

    /** The hex whose [TapLabel] shows, if any */
    private var labelled: HexCoord? = null

    private fun tapped(hex: HexCoord) {
        val view = view ?: return
        val player = view.playerAt(hex)
        val named = player != null && player in view.named()
        if (TapLabel.onTap(hex, labelled, player, named) == TapLabel.Tap.Label) {
            // owner 2026-12-11: "when user click that area, shows nation and users"
            labelled = hex
            holder?.overlay?.showTapped(hex, TapLabel.actor(player, vanilla, holder?.isWater(hex) == true))
            return
        }
        labelled = null
        holder?.overlay?.showTapped(null, null)
        if (player == null) return
        val me = view.myPlayer
        if (me == null) return PlayerPopup(this, player, view).open()
        if (player == me) {
            // my line about my land's barbarians needs the counts my land last told
            Concurrency.run("MyStatus") {
                val note = (OnlineEntry.client(online).me() as? OnlineResult.Ok)?.value?.let { BarbarianText.mine(it) }
                launchOnGLThread {
                    if (shown) PlayerPopup(this@OnlineWorldScreen, player, view, onMyLand = { openMyLand() }, note = note,
                        onChangeCountry = { game.pushScreen { ChooseCountryScreen(changingFrom = player.nation) } }).open()
                }
            }
            return
        }
        // what I can do there depends on the units I have at home
        Concurrency.run("PlayerActions") {
            val land = OnlineEntry.client(online).land(me.id)
            val game = (land as? OnlineResult.Ok)?.let { OnlineLands.open(it.value) }
            launchOnGLThread {
                if (!shown) return@launchOnGLThread
                val atHome = game?.let { ChooseUnitsPopup.canFight(it, me.id.toString()).size } ?: 0
                val actions = FightChoices.actionsFor(player, me, view, running, atHome, System.currentTimeMillis(), ties.myRequests,
                    ties.waitingFor != null)
                // while my own land has barbarians, the popup says why there is nothing to do
                val note = if (me.clearing) BarbarianText.mine(Me(me.username, clearing = true)) else null
                // a land I took opens to play; my vassal's to look at
                val onLand: Pair<String, () -> Unit>? = when (LandAccess.of(player, me)) {
                    LandAccess.Open -> "Open the land" to { openLand(player.id) }
                    LandAccess.Look -> "Look at their land" to { lookAt(player.id) }
                    LandAccess.None -> null
                }
                PlayerPopup(this@OnlineWorldScreen, player, view, actions, onAction = { action -> act(action, player, game!!) }, note = note,
                    onLand = onLand).open()
            }
        }
    }

    companion object {
        /** The zoom the world map opens at with the painted land: its hexes as large as the design's */
        const val designZoom = 1.6f
        const val updateSeconds = 30
        /** How often the world looks for fights: an attack on my land should show soon */
        const val fightSeconds = 10
    }

    private class PlayerPopup(screen: BaseScreen, player: Player, view: OnlineWorldView,
                              actions: List<FightAction> = emptyList(), onAction: (FightAction) -> Unit = {},
                              onMyLand: (() -> Unit)? = null, note: String? = null,
                              onChangeCountry: (() -> Unit)? = null,
                              /** A button for another player's land I may open or look at: its text and what it does */
                              onLand: Pair<String, () -> Unit>? = null) : Popup(screen) {
        init {
            val nation = RulesetCache.getVanillaRuleset().nations[player.nation]
            if (nation != null) add(ImageGetter.getNationPortrait(nation, 60f)).padBottom(8f).row()
            val names = view.players.associate { it.id to it.username }
            add(VassalTexts.heldLabel(player, names).toLabel(fontSize = 26, hideIcons = true)).row()
            if (player.masterId != 0L) add("Vassal of [${names[player.masterId] ?: "?"}]".toLabel(Color.LIGHT_GRAY, 16)).row()
            if (player.heldBy != 0L) add("A taken land: the computer defends it".toLabel(Color.LIGHT_GRAY, 16)).row()
            add("Country: [${player.nation}]".toLabel()).row()
            nation?.cities?.firstOrNull()?.let { add("Capital: [$it]".toLabel()).row() }
            val distance = view.distanceTo(player)
            val where = when {
                player == view.myPlayer -> "This is you"
                distance == 1 -> "Next to you"
                else -> "[$distance] hexes away"
            }
            add(where.toLabel()).padTop(6f).row()
            if (player.immuneUntil > System.currentTimeMillis() && player != view.myPlayer)
                add("Protected: new countries cannot be attacked in their first days".toLabel(Color.LIGHT_GRAY, 14)).padTop(4f).row()
            if (player.clearing && player != view.myPlayer)
                add(BarbarianText.theirs.toLabel(Color.LIGHT_GRAY, 14).apply { wrap = true }).width(360f).padTop(4f).row()
            if (note != null) add(note.toLabel(fontSize = 16).apply { wrap = true; setAlignment(com.badlogic.gdx.utils.Align.center) }).width(360f).padTop(6f).row()
            if (onMyLand != null)
                add("Open my land".toTextButton().apply { onActivation { close(); onMyLand() } }).growX().padTop(6f).row()
            if (onLand != null)
                add(onLand.first.toTextButton().apply { onActivation { close(); onLand.second() } }).growX().padTop(6f).row()
            if (onChangeCountry != null)
                add("Change country".toTextButton().apply { onActivation { close(); onChangeCountry() } }).growX().padTop(6f).row()
            for (action in actions) {
                val text = when (action) {
                    FightAction.Attack -> "Attack"
                    FightAction.JoinAttack -> "Join the attack"
                    FightAction.Help -> "Help defend"
                    FightAction.AskToAttack -> "Ask to attack"
                }
                add(text.toTextButton().apply { onActivation { close(); onAction(action) } }).growX().padTop(6f).row()
            }
            addCloseButton()
        }
    }
}
