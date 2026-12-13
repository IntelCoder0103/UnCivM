package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.Player
import com.unciv.models.ruleset.Ruleset
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen

/**
 * What a tapped hex says (owner 2026-12-11: "show the hex grid on the entire world (in opacity), and when user click
 * that area, shows nation and users"): the nation and player living there, or that nobody does. The map names only my
 * land, my neighbours and my vassals, so this is how every other land is found.
 */
object TapLabel {
    fun lines(player: Player?, nationName: String?, water: Boolean): List<String> = when {
        player != null -> listOf(nationName ?: player.nation, player.username)
        water -> listOf("Open sea")
        else -> listOf("No one lives here")
    }

    enum class Tap { Label, Open }

    /** What a tap on [hex] does: a [named] land (mine, a neighbour's, a vassal's) opens at once; any other hex first
     *  shows its label, and a second tap on a labelled player's hex ([labelled]) opens them */
    fun onTap(hex: HexCoord, labelled: HexCoord?, player: Player?, named: Boolean): Tap = when {
        player != null && named -> Tap.Open
        player != null && hex == labelled -> Tap.Open
        else -> Tap.Label
    }

    /** The label itself: a dark plate with the nation's emblem, the nation small above the player's name */
    fun actor(player: Player?, ruleset: Ruleset, water: Boolean): Table {
        val nation = player?.let { ruleset.nations[it.nation] }
        val lines = lines(player, nation?.name, water)
        return Table().apply {
            background = BaseScreen.skinStrings.getUiBackground("OnlineScreen/TapLabel",
                BaseScreen.skinStrings.roundedEdgeRectangleMidShape, plateColour)
            pad(6f, 10f, 6f, 12f)
            if (nation != null) add(ImageGetter.getNationPortrait(nation, emblemSize)).padRight(8f)
            val text = Table()
            if (lines.size == 2) {
                text.add(lines[0].toLabel(nationColour, 14, hideIcons = true)).left().row()
                text.add(lines[1].toLabel(nameColour, 18, hideIcons = true)).left()
            } else text.add(lines[0].toLabel(nameColour, 16, hideIcons = true))
            add(text)
            pack()
        }
    }

    private const val emblemSize = 32f
    private val plateColour = Color(0.12f, 0.08f, 0.05f, 0.9f)
    private val nationColour = Color(0.93f, 0.8f, 0.55f, 1f)   // 9:1 on the plate
    private val nameColour = Color(0.98f, 0.94f, 0.86f, 1f)
}
