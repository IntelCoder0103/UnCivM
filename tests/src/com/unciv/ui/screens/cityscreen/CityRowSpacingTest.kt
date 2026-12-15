package com.unciv.ui.screens.cityscreen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-10 (city build list): "add paddings, looks too tight". Bevelled row plates stand apart with a gap;
 *  skins without such art keep today's 1 px separator and 5 px padding */
class CityRowSpacingTest {
    @Test
    fun framedRowsStandApart() {
        assertTrue(CityConstructionsTable.rowGap(framed = true) >= 4f)
    }

    @Test
    fun otherSkinsKeepTodaysSpacing() {
        assertEquals(0f, CityConstructionsTable.rowGap(framed = false))
        assertEquals(5f, CityConstructionsTable.rowPadding(framed = false))
    }

    /** Owner 2026-12-14: "add some gaps to each button" (Units, Buildings, ...) and the rows under them are a sub
     *  section, so narrower than their group's button */
    @Test
    fun framedGroupButtonsStandApartAndTheirRowsAreIndented() {
        assertTrue(CityConstructionsTable.categoryGap(framed = true) >= 8f)
        assertTrue(CityConstructionsTable.childIndent(framed = true) >= 14f)
    }

    @Test
    fun otherSkinsKeepTodaysGroupLayout() {
        assertEquals(0f, CityConstructionsTable.categoryGap(framed = false))
        assertEquals(0f, CityConstructionsTable.childIndent(framed = false))
    }

    @Test
    fun framedRowsTakeTheArtsPadding() {
        assertEquals(null, CityConstructionsTable.rowPadding(framed = true))
    }
}
