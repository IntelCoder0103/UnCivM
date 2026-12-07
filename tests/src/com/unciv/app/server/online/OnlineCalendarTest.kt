package com.unciv.app.server.online

import org.junit.Assert.assertEquals
import org.junit.Test

class OnlineCalendarTest {
    private val day = 86_400_000L
    private val s = WorldSettings()

    private fun at(days: Double, settings: WorldSettings = s, acceleratorUntil: Long = 0) =
        OnlineCalendar.advance(-4000.0, 0, (days * day).toLong(), acceleratorUntil, settings)

    @Test
    fun startsAt4000BC() = assertEquals(-4000.0, at(0.0), 1e-9)

    @Test
    fun theOwnersTableReaches2020OnDay1040() {
        assertEquals(-2500.0, at(100.0), 1e-6)
        assertEquals(250.0, at(375.0), 1e-6)
        assertEquals(2020.0, at(1040.0), 1e-6)
        assertEquals(2020.0, at(2000.0), 1e-6)
    }

    @Test
    fun aDayIsTheAdminsLength() {
        val short = s.copy(dayMinutes = 10)
        assertEquals(-3985.0, OnlineCalendar.advance(-4000.0, 0, 10 * 60_000L, 0, short), 1e-6)
    }

    @Test
    fun theAcceleratorRunsTwiceAsFast() {
        assertEquals(-3970.0, at(1.0, acceleratorUntil = day), 1e-6)
        assertEquals(-3955.0, at(2.0, acceleratorUntil = day), 1e-6)
    }

    @Test
    fun anAcceleratorThatEndedEarlierCountsNothing() {
        assertEquals(-3985.0, OnlineCalendar.advance(-4000.0, 5 * day, 6 * day, day, s), 1e-6)
    }

    @Test
    fun whenReachesIsTheInverse() {
        assertEquals(100 * day, OnlineCalendar.whenReaches(-2500, -4000.0, 0, 0, s))
        assertEquals(375 * day, OnlineCalendar.whenReaches(250, -4000.0, 0, 0, s))
        assertEquals(Long.MAX_VALUE, OnlineCalendar.whenReaches(2100, -4000.0, 0, 0, s))
        assertEquals(7L, OnlineCalendar.whenReaches(-3000, -2500.0, 7, 0, s))
        // half a day at double speed covers a whole day's years
        assertEquals(day / 2, OnlineCalendar.whenReaches(-3985, -4000.0, 0, day, s))
    }

    @Test
    fun startAndEndAreTheFirstAndLastRows() {
        assertEquals(-4000, OnlineCalendar.start(s))
        assertEquals(2020, OnlineCalendar.end(s))
    }

    @Test
    fun aShorterCalendarNeverTakesAYearBack() {
        val to1900 = s.copy(calendar = s.calendar.dropLast(1) + CalendarRow(1750, 1900, 1))
        assertEquals(2000.0, OnlineCalendar.advance(2000.0, 0, day, 0, to1900), 1e-9)
        assertEquals(1900.0, OnlineCalendar.advance(1899.0, 0, 5 * day, 0, to1900), 1e-9)
    }
}
