package com.unciv.ui.screens.online

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.logic.files.MapSaver
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.TileMap
import com.unciv.logic.map.tile.Tile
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
        refresh(players, username)
        holder.setCenterPosition(view!!.myPosition())
        startUpdates()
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
        super.dispose()
    }

    /** Shows a new player list: badges, own and neighbour tints */
    fun refresh(players: List<Player>, username: String = view?.me ?: online.username) {
        val holder = holder ?: return
        val view = OnlineWorldView(holder.tileMap, players, username)
        this.view = view
        overlay?.show(view, vanilla)
        panel.show(view)
        panel.pack()
        panel.setPosition(stage.width - panel.width - 10f, stage.height - panel.height - 10f)
    }

    fun centreOn(position: HexCoord) = holder?.setCenterPosition(position)

    private fun buttons() = Table().apply {
        defaults().pad(10f)
        add("Back".toTextButton().apply { onActivation { game.popScreen() } })
        add("My country".toTextButton().apply { onActivation { view?.let { centreOn(it.myPosition()) } } })
        pack()
        setPosition(0f, this@OnlineWorldScreen.stage.height - height)
    }

    private fun tapped(tile: Tile) {
        val view = view ?: return
        val player = view.playerAt(tile.position) ?: return
        PlayerPopup(this, player, view).open()
    }

    companion object {
        const val updateSeconds = 30
    }

    private class PlayerPopup(screen: BaseScreen, player: Player, view: OnlineWorldView) : Popup(screen) {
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
            addCloseButton()
        }
    }
}
