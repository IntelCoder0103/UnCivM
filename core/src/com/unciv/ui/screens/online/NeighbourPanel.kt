package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.OnlineWorldView
import com.unciv.models.ruleset.Ruleset
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.extensions.toTextButton
import com.unciv.ui.components.input.onActivation
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen

/** My neighbours (up to 6) with a "Go to" each, and the note shown while the server does not answer. With the skin's
 *  pieces it is the design's pane (owner 2026-12-11 "improve neightbors pane like design"): dark brown in a gold rim,
 *  a cream title, each neighbour's emblem and name, small gold-rimmed "Go to" buttons, thin gold lines between */
class NeighbourPanel(private val ruleset: Ruleset, private val goTo: (HexCoord) -> Unit) : Table() {
    private val rows = Table()
    private val offline = "Offline, retrying".toLabel(Color.ORANGE, 16)
    private val designed = ImageGetter.ninePatchImageExists(BaseScreen.skinStrings.skinLocation + panelSlot) &&
        ImageGetter.ninePatchImageExists(BaseScreen.skinStrings.skinLocation + goToSlot)

    init {
        if (designed) {
            background = BaseScreen.skinStrings.getUiBackground(panelSlot)
            add("Neighbours".toLabel(titleColour, 28)).padBottom(8f).row()
        } else {
            background = BaseScreen.skinStrings.getUiBackground(panelSlot, tintColor = Color(0.05f, 0.08f, 0.2f, 0.92f))
            pad(10f)
            add("Neighbours".toLabel(fontSize = 22)).left().padBottom(6f).row()
        }
        add(rows).growX().row()
        add(offline).left().padTop(6f)
        offline.isVisible = false
    }

    fun show(view: OnlineWorldView) {
        rows.clear()
        val neighbours = view.neighbours()
        if (neighbours.isEmpty()) rows.add("Nobody next to you yet".toLabel(Color.LIGHT_GRAY, 16)).left()
        for ((i, player) in neighbours.withIndex()) {
            if (designed && i > 0)
                rows.add(ImageGetter.getWhiteDot().apply { color = lineColour }).colspan(3).growX().height(1f).padTop(5f).padBottom(5f).row()
            ruleset.nations[player.nation]?.let { rows.add(ImageGetter.getNationPortrait(it, if (designed) 34f else 30f)).padRight(10f) } ?: rows.add()
            if (designed) rows.add(player.username.toLabel(nameColour, 22, hideIcons = true)).left().growX()
            else rows.add(Table().apply {
                add(player.username.toLabel(fontSize = 18, hideIcons = true)).left().row()
                add(player.nation.toLabel(Color.LIGHT_GRAY, 14, hideIcons = true)).left()
            }).left().growX()
            val button = if (designed) goToButton() else "Go to".toTextButton()
            button.onActivation { goTo(HexCoord(player.x, player.y)) }
            rows.add(button).padLeft(12f).padTop(3f).padBottom(3f).row()
        }
        setOffline(false)
    }

    fun setOffline(isOffline: Boolean) {
        offline.isVisible = isOffline
    }

    private fun goToButton(): TextButton {
        val style = TextButton.TextButtonStyle(BaseScreen.skin[TextButton.TextButtonStyle::class.java]).apply {
            up = BaseScreen.skinStrings.getUiBackground(goToSlot)
            down = BaseScreen.skinStrings.getUiBackground(goToPressedSlot)
            over = down
            fontColor = nameColour
            downFontColor = nameColour
            overFontColor = nameColour
        }
        return TextButton("Go to", style).apply { label.setFontScale(16f / Fonts.ORIGINAL_FONT_SIZE) }
    }

    companion object {
        const val panelSlot = "OnlineScreen/NeighbourPanel"
        const val goToSlot = "OnlineScreen/GoTo"
        const val goToPressedSlot = "OnlineScreen/GoToPressed"
        /** The mock-up's cream title and names, its faint gold lines */
        private val titleColour = Color(0.98f, 0.9f, 0.7f, 1f)
        private val nameColour = Color(0.96f, 0.9f, 0.78f, 1f)
        private val lineColour = Color(0.85f, 0.65f, 0.3f, 0.35f)
    }
}
