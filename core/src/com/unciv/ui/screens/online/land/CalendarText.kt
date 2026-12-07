package com.unciv.ui.screens.online.land

import com.unciv.logic.online.EraOpening
import com.unciv.logic.online.MyCalendar

/** Texts of the online calendar */
object CalendarText {
    private const val minute = 60_000L
    private const val hour = 60 * minute
    private const val day = 24 * hour

    /** How long from [fromMs] until [toMs]: "in 188 days", "in 5 hours", "in 12 minutes", "now" or "never" */
    fun waitText(fromMs: Long, toMs: Long): String {
        if (toMs == Long.MAX_VALUE) return "never"
        val wait = toMs - fromMs
        fun count(n: Long, unit: String) = "in $n $unit" + if (n == 1L) "" else "s"
        return when {
            wait <= 0 -> "now"
            wait >= day -> count(wait / day, "day")
            wait >= hour -> count(wait / hour, "hour")
            else -> count((wait + minute - 1) / minute, "minute")
        }
    }

    /** The next era to open on [calendar], or null when every era is open */
    fun nextEra(calendar: MyCalendar): EraOpening? = calendar.eras.firstOrNull { it.year > calendar.year }
}
