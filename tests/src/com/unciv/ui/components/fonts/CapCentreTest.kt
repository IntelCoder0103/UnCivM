package com.unciv.ui.components.fonts

import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner 2026-12-14, Overview tabs: "fix vertical align of label" - a label beside an icon moves so its capitals,
 *  not its whole line box, sit at the centre */
class CapCentreTest {
    @Test
    fun capitalsAlreadyCentredNeedNoMove() {
        // a 100 px line box whose "H" covers rows 30..69: centred
        assertEquals(0f, Fonts.capCentreShift(capTop = 30, capBottom = 70, height = 100), 0.0001f)
    }

    @Test
    fun capitalsHighInTheBoxMoveTheLabelDown() {
        // the skin's font: capitals from row 16 to the baseline at row 80 of 100, centre at 48: move down 2 %
        assertEquals(0.02f, Fonts.capCentreShift(capTop = 16, capBottom = 80, height = 100), 0.0001f)
    }

    @Test
    fun capitalsLowInTheBoxMoveTheLabelUp() {
        assertEquals(-0.1f, Fonts.capCentreShift(capTop = 40, capBottom = 80, height = 100), 0.0001f)
    }

    @Test
    fun aGlyphWithNoInkNeedsNoMove() {
        assertEquals(0f, Fonts.capCentreShift(capTop = -1, capBottom = -1, height = 100), 0.0001f)
    }
}
