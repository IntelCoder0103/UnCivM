package com.unciv.ui.screens.worldscreen.topbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-11 changed the map screen's corner to concept M1 "cast bronze": the turn and year sit on their own
 *  studded plate; skins without one keep the tile info box's look */
class TurnDatePlateTest {
    @Test
    fun theDateHasItsOwnPlate() {
        assertEquals("WorldScreen/TurnDatePlate", TurnDateTable.BACKGROUND)
        assertEquals("WorldScreen/TileInfoTable", TurnDateTable.FALLBACK)
    }

    /** Then "keep M3, and just change bottom for M1": the date shares the tile info's M3 plate again */
    @Test
    fun theModernSkinSharesTheTileInfoPlate() {
        val skin = File("../Images.Skin/Skins/Modern")  // tests run in android/assets
        assertFalse(File(skin, "${TurnDateTable.BACKGROUND}.9.png").exists())
        assertTrue(File(skin, "${TurnDateTable.FALLBACK}.9.png").exists())
    }
}
