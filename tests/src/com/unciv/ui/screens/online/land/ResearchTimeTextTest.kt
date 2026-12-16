package com.unciv.ui.screens.online.land

import com.unciv.ui.components.fonts.Fonts
import org.junit.Assert.assertEquals
import org.junit.Test

/** Research in real time: the time a tech takes, where offline shows turns */
class ResearchTimeTextTest {
    private val minute = 60_000L
    private val hour = 60 * minute

    @Test
    fun timesReadShort() {
        assertEquals("1 min", ResearchTimeText.of(0))
        assertEquals("45 min", ResearchTimeText.of(45 * minute))
        assertEquals("6 h 40 min", ResearchTimeText.of(6 * hour + 40 * minute))
        assertEquals("6 h", ResearchTimeText.of(6 * hour))
        assertEquals("2 d 3 h", ResearchTimeText.of(51 * hour))
        assertEquals("2 d", ResearchTimeText.of(48 * hour))
    }

    @Test
    fun noScienceNeverFinishes() {
        assertEquals(Fonts.infinity.toString(), ResearchTimeText.of(null))
    }
}
