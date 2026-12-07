package com.unciv.logic.online.time

import com.unciv.logic.GameInfo
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.online.MyCalendar
import com.unciv.models.ruleset.tech.Technology
import yairm210.purity.annotations.Readonly

/**
 * The era gate of an online land: a tech can be researched (or gained any other way that checks research) only once the
 * player's calendar [year] reached the start year of its gate era. A tech's gate era is its ruleset era, unless
 * [techEras] names another (Vanilla's late techs get Gods & Kings' eras); an era without a year in [eraYears] is open.
 */
class TechGate(val year: Int, val eraYears: Map<String, Int>, val techEras: Map<String, String>,
               /** When each era opens (epoch ms, server time), if known */
               val opensAt: Map<String, Long> = emptyMap(),
               /** The server's time when the gate was made */
               val now: Long = 0) {
    @Readonly fun gateEra(tech: Technology): String = techEras[tech.name] ?: tech.era()

    /** The year [tech] opens, or null when its era has no year (open) */
    @Readonly fun opensIn(tech: Technology): Int? = eraYears[gateEra(tech)]

    @Readonly fun isOpen(tech: Technology): Boolean = (opensIn(tech) ?: Int.MIN_VALUE) <= year

    /** The latest gate era among the techs [civ] has; the first era when it has none */
    @Readonly
    fun playerGateEra(civ: Civilization): String? {
        val order = civ.gameInfo.ruleset.eras.keys.toList()
        return civ.tech.researchedTechnologies.map { gateEra(it) }.maxByOrNull { order.indexOf(it) } ?: order.firstOrNull()
    }

    /**
     * Puts this gate on [game], and takes the techs it closes out of each civ's research queue (queued earlier, or
     * the admin moved an era later). Call it where [game] is not being played meanwhile.
     */
    fun install(game: GameInfo) {
        game.techGate = this
        for (civ in game.civilizations)
            civ.tech.techsToResearch.removeAll { name -> game.ruleset.technologies[name]?.let { !isOpen(it) } == true }
    }

    companion object {
        fun of(calendar: MyCalendar) = TechGate(calendar.year, calendar.eras.associate { it.era to it.year }, calendar.techEras,
            calendar.eras.associate { it.era to it.opensAt }, calendar.now)
    }
}
