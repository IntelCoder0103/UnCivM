package com.unciv.app.server.online

import kotlin.math.ceil

/**
 * Each player's calendar as plain arithmetic. A calendar is a year (fractional: it moves on a little every moment) reached
 * at a time; from then on it moves by the admin's calendar rows, a server day at a time, and while an accelerator runs
 * each moment counts [WorldSettings.acceleratorSpeed] times. It stops at the last row's end.
 */
object OnlineCalendar {
    fun start(settings: WorldSettings) = settings.calendar.first().fromYear
    fun end(settings: WorldSettings) = settings.calendar.last().toYear

    private fun dayMillis(settings: WorldSettings) = settings.dayMinutes * 60_000.0

    /** The year at [to] of a calendar that was at [year] at [from]; time before [acceleratorUntil] counts faster */
    fun advance(year: Double, from: Long, to: Long, acceleratorUntil: Long, settings: WorldSettings): Double {
        if (to <= from) return year
        val fast = (minOf(to, acceleratorUntil) - from).coerceAtLeast(0L)
        val days = (to - from + fast.toDouble() * (settings.acceleratorSpeed - 1)) / dayMillis(settings)
        return addDays(year, days, settings)
    }

    private fun addDays(year: Double, days: Double, settings: WorldSettings): Double {
        // a calendar never goes back: one past the end (the admin shortened the calendar) stays where it is
        if (year >= end(settings)) return year
        var reached = maxOf(year, start(settings).toDouble())
        var left = days
        for (row in settings.calendar) {
            if (reached >= row.toYear) continue
            val needed = (row.toYear - reached) / row.yearsPerDay
            if (left < needed) return reached + left * row.yearsPerDay
            left -= needed
            reached = row.toYear.toDouble()
        }
        return minOf(reached, end(settings).toDouble())
    }

    /** Server days a calendar at [year] needs to reach [target] */
    private fun daysTo(year: Double, target: Int, settings: WorldSettings): Double {
        var reached = maxOf(year, start(settings).toDouble())
        var days = 0.0
        for (row in settings.calendar) {
            if (reached >= row.toYear) continue
            val stop = minOf(target.toDouble(), row.toYear.toDouble())
            days += (stop - reached) / row.yearsPerDay
            reached = stop
            if (reached >= target) break
        }
        return days
    }

    /**
     * When (epoch ms) a calendar at [year] [now] reaches [target], if no more time items are used: [now] if it is there
     * already, [Long.MAX_VALUE] if the calendar ends before it
     */
    fun whenReaches(target: Int, year: Double, now: Long, acceleratorUntil: Long, settings: WorldSettings): Long {
        if (year >= target) return now
        if (target > end(settings)) return Long.MAX_VALUE
        val calendarMillis = daysTo(year, target, settings) * dayMillis(settings)
        val fastMillis = (acceleratorUntil - now).coerceAtLeast(0L).toDouble()
        val speed = settings.acceleratorSpeed
        val real = if (calendarMillis <= fastMillis * speed) calendarMillis / speed
            else fastMillis + (calendarMillis - fastMillis * speed)
        return now + ceil(real).toLong()
    }
}
