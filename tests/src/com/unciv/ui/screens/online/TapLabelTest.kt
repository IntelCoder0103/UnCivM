package com.unciv.ui.screens.online

import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.Player
import com.unciv.ui.screens.online.TapLabel.Tap
import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner 2026-12-11: "show the hex grid on the entire world (in opacity), and when user click that area, shows nation
 *  and users": a tapped hex says whose land it is, or that nobody lives there */
class TapLabelTest {
    @Test
    fun aPlayersHexShowsTheirNationAndName() {
        val player = Player("Rikate", "Korea", 3, 1, id = 7)
        assertEquals(listOf("Korea", "Rikate"), TapLabel.lines(player, nationName = "Korea", water = false))
    }

    @Test
    fun anEmptyHexSaysSo() {
        assertEquals(listOf("Open sea"), TapLabel.lines(null, nationName = null, water = true))
        assertEquals(listOf("No one lives here"), TapLabel.lines(null, nationName = null, water = false))
    }

    /** A named land opens at once; any other hex first says who lives there, and a second tap on a player opens them */
    @Test
    fun aTapLabelsFirstThenOpens() {
        val hex = HexCoord(3, 1)
        val player = Player("Rikate", "Korea", 3, 1, id = 7)
        assertEquals(Tap.Open, TapLabel.onTap(hex, labelled = null, player = player, named = true))
        assertEquals(Tap.Label, TapLabel.onTap(hex, labelled = null, player = player, named = false))
        assertEquals(Tap.Open, TapLabel.onTap(hex, labelled = hex, player = player, named = false))
        assertEquals(Tap.Label, TapLabel.onTap(hex, labelled = HexCoord(0, 0), player = player, named = false))
        assertEquals(Tap.Label, TapLabel.onTap(hex, labelled = hex, player = null, named = false))   // nobody to open
    }
}
