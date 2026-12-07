package com.unciv.ui.screens.online.land

import com.unciv.logic.online.EraOpening
import com.unciv.logic.online.MyCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalendarTextTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun waitTexts() {
        assertEquals("in 188 days", CalendarText.waitText(0, 188 * day + 5 * hour))
        assertEquals("in 1 day", CalendarText.waitText(0, day))
        assertEquals("in 5 hours", CalendarText.waitText(0, 5 * hour + 10 * minute))
        assertEquals("in 1 hour", CalendarText.waitText(0, hour))
        assertEquals("in 12 minutes", CalendarText.waitText(0, 11 * minute + 1))
        assertEquals("in 1 minute", CalendarText.waitText(0, 1))
        assertEquals("now", CalendarText.waitText(10, 10))
        assertEquals("now", CalendarText.waitText(10, 5))
        assertEquals("never", CalendarText.waitText(0, Long.MAX_VALUE))
    }

    private fun calendar(year: Int) = MyCalendar(year, 2020, 0, 0, 0,
        listOf(EraOpening("Ancient era", -4000, 0), EraOpening("Classical era", -2500, 9), EraOpening("Medieval era", 250, 99)),
        emptyMap(), 100, 2, 24, 0)

    @Test
    fun nextEraSkipsOpenOnes() {
        assertEquals("Classical era", CalendarText.nextEra(calendar(-4000))!!.era)
        assertEquals("Medieval era", CalendarText.nextEra(calendar(-2500))!!.era)
        assertNull(CalendarText.nextEra(calendar(250)))
    }
}
