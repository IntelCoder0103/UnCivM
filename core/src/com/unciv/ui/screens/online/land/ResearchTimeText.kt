package com.unciv.ui.screens.online.land

import com.unciv.UncivGame
import com.unciv.logic.civilization.Civilization
import com.unciv.ui.components.fonts.Fonts

/** Research in real time: how long a tech takes in an online land, shown where offline shows its turns */
object ResearchTimeText {
    private const val minute = 60_000L
    private const val hour = 60 * minute
    private const val day = 24 * hour

    /** "45 min", "6 h 40 min", "2 d 3 h" (at least "1 min"); never ([millis] null): the infinity sign */
    fun of(millis: Long?): String {
        if (millis == null) return Fonts.infinity.toString()
        val minutes = ((millis + minute - 1) / minute).coerceAtLeast(1)
        return when {
            minutes < 60 -> "$minutes min"
            minutes < 24 * 60 -> "${minutes / 60} h" + (minutes % 60).let { if (it == 0L) "" else " $it min" }
            else -> "${minutes / (24 * 60)} d" + (minutes / 60 % 24).let { if (it == 0L) "" else " $it h" }
        }
    }

    /** The time [techName] takes [civ] as of [now] (server ms); null offline, where turns count */
    fun forTech(civ: Civilization, techName: String, now: Long): String? {
        val pace = civ.gameInfo.researchPace ?: return null
        return of(pace.millisToFinish(civ, now, techName))
    }

    /** [forTech] at the server's time of the online land shown now; null offline or while the land is not loaded */
    fun forTech(civ: Civilization, techName: String): String? {
        val now = UncivGame.Current.worldScreen?.land?.land?.serverTime?.now() ?: return null
        return forTech(civ, techName, now)
    }
}
