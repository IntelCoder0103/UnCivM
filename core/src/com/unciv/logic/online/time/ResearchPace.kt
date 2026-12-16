package com.unciv.logic.online.time

import com.unciv.logic.civilization.Civilization
import com.unciv.logic.online.MyCalendar
import com.unciv.models.ruleset.tech.Technology
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Online research in real time (design 2026-12-15): a land researches one turn's science every [minutesPerTurn] of its
 * current tech's gate era (60 when missing), [acceleratorSpeed] times faster until [acceleratorUntil]. A land too slow to
 * research every open tech before the next era opens is carried by catch-up: the science left in the open techs, spread
 * evenly until an hour past the deadline (the next era's opening, or [lastEraMillis] after the land first counted with
 * every era open, less [marginMillis]). The faster of the two counts. With nothing chosen to research, science waits as
 * overflow up to five turns of it.
 */
class ResearchPace(val minutesPerTurn: Map<String, Int>, val acceleratorSpeed: Int, val acceleratorUntil: Long,
                   /** epoch ms each gate era opens; Long.MAX_VALUE never */ val opensAt: Map<String, Long>,
                   val marginMillis: Long, val lastEraMillis: Long, val gate: TechGate,
                   /** when the running accelerator started: earlier time is never sped up */ val acceleratorFrom: Long = 0) {

    /**
     * Counts [civ]'s research from [from] to [to] (server ms) and returns the science added (the fraction left is kept in
     * GameInfo.researchCarry). A [from] of 0 or later than [to] counts nothing.
     */
    fun count(civ: Civilization, from: Long, to: Long): Int {
        if (from <= 0 || from >= to) return 0
        val game = civ.gameInfo
        // every era open: the last era's days start at the first count that sees it, and stay with the land
        if (nextEra(civ) == null && game.researchLastEraSince <= 0) game.researchLastEraSince = from
        var at = from
        var added = 0
        var pieces = 0
        while (at < to && pieces++ < maxPieces) {
            civ.tech.spendOverflow()
            val accelerated = isAccelerated(at)
            val rate = rate(civ, at, accelerated)
            var end = when {
                accelerated -> min(to, acceleratorUntil)
                at < acceleratorFrom && acceleratorFrom < acceleratorUntil -> min(to, acceleratorFrom)
                else -> to
            }
            val current = civ.tech.currentTechnologyName()
            if (current != null && rate > 0) {
                val need = civ.tech.costOfTech(current) - civ.tech.researchOfTech(current) - game.researchCarry
                end = min(end, at + max(1L, wholeMillis(need / rate)))
            }
            val points = rate * (end - at) + game.researchCarry
            var whole = floor(points)
            game.researchCarry = points - whole
            if (current == null) {
                // nothing chosen: it waits as overflow, but only up to five turns of science (vanilla's overflow cap)
                val room = max(0, max(0f, civ.stats.statsForNextTurn.science).toInt() * 5 - civ.tech.getOverflowScience())
                if (whole >= room) { whole = room.toDouble(); game.researchCarry = 0.0 }
            }
            if (whole >= 1) {
                civ.tech.addScience(whole.toInt())
                added += whole.toInt()
            }
            at = end
        }
        return added
    }

    /**
     * Milliseconds until [techName] (the current tech when not given) is done at [now], as if it were researched from
     * now on; null when there is no such tech, or science is 0 and no deadline applies
     */
    fun millisToFinish(civ: Civilization, now: Long, techName: String? = civ.tech.currentTechnologyName()): Long? {
        val name = techName ?: return null
        val tech = civ.gameInfo.ruleset.technologies[name] ?: return null
        var need = civ.tech.costOfTech(name) - civ.tech.researchOfTech(name).toDouble()
        // what is held in hand goes to the current research
        if (name == civ.tech.currentTechnologyName()) need -= civ.tech.getOverflowScience() + civ.gameInfo.researchCarry
        if (need <= 0) return 0
        var at = now
        if (isAccelerated(at)) {
            val fast = rate(civ, at, true, tech)
            if (fast > 0) {
                if (fast * (acceleratorUntil - at) >= need) return wholeMillis(need / fast)
                need -= fast * (acceleratorUntil - at)
                at = acceleratorUntil
            }
        }
        val rate = rate(civ, at, false, tech)
        if (rate <= 0) return null
        return at - now + wholeMillis(need / rate)
    }

    /**
     * Science per millisecond at [at] while researching [tech] (the current one by default): the land's own pace for the
     * tech's era, or catch-up when that is faster; with no tech, the own pace for my era (it goes to overflow)
     */
    private fun rate(civ: Civilization, at: Long, accelerated: Boolean, tech: Technology? = civ.tech.currentTechnology()): Double {
        val era = tech?.let { gate.gateEra(it) } ?: gate.playerGateEra(civ)
        val minutes = (minutesPerTurn[era] ?: defaultMinutes).coerceAtLeast(1)
        var own = max(0f, civ.stats.statsForNextTurn.science) / (minutes * 60_000.0)
        if (accelerated) own *= acceleratorSpeed
        if (tech == null) return own
        return max(own, catchUp(civ, at))
    }

    private fun isAccelerated(at: Long) = at >= acceleratorFrom && at < acceleratorUntil

    private fun catchUp(civ: Civilization, at: Long): Double {
        val remaining = openScience(civ)
        if (remaining <= 0) return 0.0
        return remaining / max(deadline(civ, at) + hour - at, minDivisor)
    }

    /**
     * When every open tech should be done, as of [at]: the opening of the next era the calendar has not reached, or with
     * every era open, the last era's days from when this land first counted so ([GameInfo.researchLastEraSince]); less
     * the margin. By the calendar's year, not by time: the server says an open era opens "now", which moves on.
     * In Double, as an era the calendar never reaches opens at Long.MAX_VALUE.
     */
    private fun deadline(civ: Civilization, at: Long): Double {
        val next = nextEra(civ)
        if (next != null) return (opensAt[next] ?: Long.MAX_VALUE).toDouble() - marginMillis
        val since = civ.gameInfo.researchLastEraSince.takeIf { it > 0 } ?: at
        return since.toDouble() + lastEraMillis - marginMillis
    }

    /** The first era (in ruleset order) the calendar has not reached; null when every era is open */
    private fun nextEra(civ: Civilization): String? =
        civ.gameInfo.ruleset.eras.keys.firstOrNull { era -> gate.eraYears[era]?.let { it > gate.year } == true }

    /** The science still needed for every tech [civ] can research now, less what it already holds */
    private fun openScience(civ: Civilization): Double {
        val tech = civ.tech
        val needed = civ.gameInfo.ruleset.technologies.values
            .filter { !tech.isResearched(it.name) && !it.isContinuallyResearchable() && gate.isOpen(it) && !tech.isUnresearchable(it) }
            .sumOf { max(0, tech.costOfTech(it.name) - tech.researchOfTech(it.name)) }
        return needed - tech.getOverflowScience() - civ.gameInfo.researchCarry
    }

    /** Whole milliseconds for [exact], not rounding a float's last bit up into one more */
    private fun wholeMillis(exact: Double): Long = ceil(exact - 1e-6).toLong()

    companion object {
        private const val defaultMinutes = 60
        private const val hour = 3_600_000L
        /** Past an hour after the deadline, catch-up finishes within about a minute */
        private const val minDivisor = 60_000.0
        /** A guard: each piece ends at a tech, the accelerator's end or [count]'s end */
        private const val maxPieces = 10_000

        fun of(calendar: MyCalendar) = ResearchPace(calendar.researchMinutes, calendar.researchAcceleratorSpeed,
            calendar.researchAcceleratorUntil, calendar.eras.associate { it.era to it.opensAt },
            calendar.catchUpMarginMinutes * 60_000L, calendar.lastEraDays * 86_400_000L, TechGate.of(calendar),
            calendar.researchAcceleratorFrom)
    }
}
