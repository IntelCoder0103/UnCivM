package com.unciv.ui.screens.worldscreen.topbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Owner 2026-12-10: "update style of time (4000 BC) (rather than top bar style)": the plate sits on the tile info
 *  box, so it takes that box's border, background and ink. Owner 2026-12-11 (minimap concept M1): it has its own
 *  studded plate, and skins without one fall back to the tile info box's */
class TurnDatePlateStyleTest {
    @Test
    fun plateWearsTheTileInfoBoxNotTheTopBar() {
        assertEquals("WorldScreen/TileInfoTable", TurnDateTable.FALLBACK)
        assertEquals("WorldScreen/TileInfoTableBorder", TurnDateTable.BORDER)
        assertFalse(TurnDateTable.BACKGROUND.startsWith("WorldScreen/TopBar"))
        assertFalse(TurnDateTable.FALLBACK.startsWith("WorldScreen/TopBar"))
    }
}
