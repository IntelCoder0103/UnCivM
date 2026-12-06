package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.OnlineWorldView
import com.unciv.models.ruleset.Ruleset
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen

/** My neighbours (up to 6) with a "Go to" each, and the note shown while the server does not answer */
class NeighbourPanel(private val ruleset: Ruleset, private val goTo: (HexCoord) -> Unit) : Table() {
    private val rows = Table()
    private val offline = "Offline, retrying".toLabel(Color.ORANGE, 16)

    init {
        background = BaseScreen.skinStrings.getUiBackground("OnlineScreen/NeighbourPanel", tintColor = Color(0.05f, 0.08f, 0.2f, 0.92f))
        pad(10f)
        add("Neighbours".toLabel(fontSize = 22)).left().padBottom(6f).row()
        add(rows).growX().row()
        add(offline).left().padTop(6f)
        offline.isVisible = false
    }

    fun show(view: OnlineWorldView) {
        rows.clear()
        val neighbours = view.neighbours()
        if (neighbours.isEmpty()) rows.add("Nobody next to you yet".toLabel(Color.LIGHT_GRAY, 16)).left()
        for (player in neighbours) {
            ruleset.nations[player.nation]?.let { rows.add(ImageGetter.getNationPortrait(it, 30f)).padRight(8f) } ?: rows.add()
            rows.add(Table().apply {
                add(player.username.toLabel(fontSize = 18, hideIcons = true)).left().row()
                add(player.nation.toLabel(Color.LIGHT_GRAY, 14, hideIcons = true)).left()
            }).left().growX()
            rows.add("Go to".toTextButton().apply { onActivation { goTo(HexCoord(player.x, player.y)) } }).padLeft(8f).padTop(3f).padBottom(3f).row()
        }
        setOffline(false)
    }

    fun setOffline(isOffline: Boolean) {
        offline.isVisible = isOffline
    }
}
