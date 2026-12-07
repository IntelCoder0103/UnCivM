package com.unciv.ui.screens.online

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.graphics.Color
import com.unciv.logic.GameInfo
import com.unciv.logic.files.MapSaver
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
import com.unciv.logic.map.TileMap
import com.unciv.logic.map.tile.Tile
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
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.screens.mapeditorscreen.EditorMapHolder
import com.unciv.utils.Concurrency
import com.unciv.utils.launchOnGLThread
import kotlinx.coroutines.Job
import com.unciv.logic.online.pollWhile

/** The shared online world: every player's hex, mine and my neighbours marked. Look only; no attacks in v1. */
class OnlineWorldScreen : BaseScreen() {
    private val online = game.settings.online
    private val vanilla = RulesetCache.getVanillaRuleset()
    private val loading = "Loading the world...".toLabel(fontSize = 24)
    private var holder: EditorMapHolder? = null
    private var overlay: OnlineWorldOverlay? = null
    private val panel = NeighbourPanel(vanilla) { centreOn(it) }
    private var updates: Job? = null
    private var fightUpdates: Job? = null
    /** Every running fight in the world, for the marks and for what I can do to a land */
    private var running = emptyList<FightInfo>()
    /** Attacks on my land already announced */
    private val alerted = HashSet<Long>()
    private val fightsPanel = MyFightsPanel { openFight(it) }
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
            val mapText = client.worldMap()
            if (mapText !is OnlineResult.Ok) { launchOnGLThread { if (shown) problem(mapText) }; return@run }
            val players = client.players()
            if (players !is OnlineResult.Ok) { launchOnGLThread { if (shown) problem(players) }; return@run }
            val map = MapSaver.mapFromSavedString(mapText.value).apply { setTransients(vanilla, false) }
            launchOnGLThread { if (shown) show(map, me.value.username, players.value.players) }
        }
    }

    private fun problem(result: OnlineResult<*>) {
        when (result) {
            is OnlineResult.NoConnection -> NoConnectionPopup(this, onBack = { game.popScreen() }) { load() }.open(force = true)
            is OnlineResult.Refused -> Popup(this).apply {
                addGoodSizedLabel(result.message).row()
                addButton("Back") { game.popScreen() }
                open(force = true)
            }
            is OnlineResult.Ok -> Unit
        }
    }

    private fun show(map: TileMap, username: String, players: List<Player>) {
        ImageGetter.setNewRuleset(vanilla, ignoreIfModsAreEqual = true)
        loading.remove()
        val holder = EditorMapHolder(this, map, interactive = true) { tile -> tapped(tile) }
        this.holder = holder
        stage.addActor(holder)
        val overlay = OnlineWorldOverlay(holder)
        this.overlay = overlay
        stage.addActor(overlay)
        stage.addActor(buttons())
        stage.addActor(panel)
        fightsPanel.isVisible = false
        stage.addActor(fightsPanel)
        refresh(players, username)
        holder.setCenterPosition(view!!.myPosition())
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
                launchOnGLThread {
                    if (shown && mine is OnlineResult.Ok && all is OnlineResult.Ok) showFights(mine.value, all.value)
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

    /** Plays my own land; while it is under attack, the fight opens instead (the land waits until it ends) */
    private fun openMyLand() {
        val view = view ?: return
        val me = view.myPlayer ?: return
        running.firstOrNull { it.defenderId == me.id }?.let { attack ->
            ToastPopup("Your land is under attack: it waits until the fight ends", this, 3000)
            return openFight(attack)
        }
        val waiting = waiting("Opening your land...")
        Concurrency.run("OpenLand") {
            val result = LandMode.enter(OnlineEntry.client(online), me.id, view.players.associate { it.id to it.username })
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
        ChooseUnitsPopup(this, land, me.id.toString()) { unitIds ->
            val waiting = waiting(if (action == FightAction.Attack) "Starting the fight..." else "Joining the fight...")
            Concurrency.run("FightAction") {
                val play = OnlineFightPlay(OnlineEntry.client(online), me.id)
                val names = view.players.associate { it.id.toString() to it.username }
                val fight = running.firstOrNull { it.defenderId == target.id }
                val result: OnlineResult<*> = when {
                    action == FightAction.Attack -> when (val started = play.attack(target, me, unitIds)) {
                        is OnlineResult.Ok -> FightMode.enter(play, me.id, started.value.id, names)
                        else -> started
                    }
                    fight == null -> OnlineResult.Refused(409, "The fight is over")
                    else -> play.join(fight, target, me, if (action == FightAction.Help) FightRole.Helper else FightRole.Attacker, unitIds)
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

    private fun waiting(text: String) = Popup(this).apply {
        addGoodSizedLabel(text)
        open(force = true)
    }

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

    override fun dispose() {
        disposed = true
        updates?.cancel()
        fightUpdates?.cancel()
        super.dispose()
    }

    /** Shows a new player list: badges, own and neighbour tints */
    fun refresh(players: List<Player>, username: String = view?.me ?: online.username) {
        val holder = holder ?: return
        val view = OnlineWorldView(holder.tileMap, players, username)
        this.view = view
        overlay?.show(view, vanilla, running.map { it.defenderId }.toSet())
        panel.show(view)
        panel.pack()
        panel.setPosition(stage.width - panel.width - 10f, stage.height - panel.height - 10f)
    }

    fun centreOn(position: HexCoord) = holder?.setCenterPosition(position)

    private fun buttons() = Table().apply {
        defaults().pad(10f)
        add("Back".toTextButton().apply { onActivation { game.popScreen() } })
        add("My country".toTextButton().apply { onActivation { view?.let { centreOn(it.myPosition()) } } })
        add("My land".toTextButton().apply { onActivation { openMyLand() } })
        pack()
        setPosition(0f, this@OnlineWorldScreen.stage.height - height)
    }

    private fun tapped(tile: Tile) {
        val view = view ?: return
        val player = view.playerAt(tile.position) ?: return
        val me = view.myPlayer
        if (me == null) return PlayerPopup(this, player, view).open()
        if (player == me) return PlayerPopup(this, player, view, onMyLand = { openMyLand() }).open()
        // what I can do there depends on the units I have at home
        Concurrency.run("PlayerActions") {
            val land = OnlineEntry.client(online).land(me.id)
            val game = (land as? OnlineResult.Ok)?.let { OnlineLands.open(it.value) }
            launchOnGLThread {
                if (!shown) return@launchOnGLThread
                val atHome = game?.let { ChooseUnitsPopup.canFight(it, me.id.toString()).size } ?: 0
                val actions = FightChoices.actionsFor(player, me, view, running, atHome, System.currentTimeMillis())
                PlayerPopup(this@OnlineWorldScreen, player, view, actions, onAction = { action -> act(action, player, game!!) }).open()
            }
        }
    }

    companion object {
        const val updateSeconds = 30
        /** How often the world looks for fights: an attack on my land should show soon */
        const val fightSeconds = 10
    }

    private class PlayerPopup(screen: BaseScreen, player: Player, view: OnlineWorldView,
                              actions: List<FightAction> = emptyList(), onAction: (FightAction) -> Unit = {},
                              onMyLand: (() -> Unit)? = null) : Popup(screen) {
        init {
            val nation = RulesetCache.getVanillaRuleset().nations[player.nation]
            if (nation != null) add(ImageGetter.getNationPortrait(nation, 60f)).padBottom(8f).row()
            add(player.username.toLabel(fontSize = 26, hideIcons = true)).row()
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
            if (onMyLand != null)
                add("Open my land".toTextButton().apply { onActivation { close(); onMyLand() } }).growX().padTop(6f).row()
            for (action in actions) {
                val text = when (action) {
                    FightAction.Attack -> "Attack"
                    FightAction.JoinAttack -> "Join the attack"
                    FightAction.Help -> "Help defend"
                }
                add(text.toTextButton().apply { onActivation { close(); onAction(action) } }).growX().padTop(6f).row()
            }
            addCloseButton()
        }
    }
}
