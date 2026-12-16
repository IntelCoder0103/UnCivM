package com.unciv.logic.online.time

import com.unciv.logic.civilization.Civilization
import com.unciv.logic.online.WorldSettings
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.models.stats.Stats
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Online research in real time (design 2026-12-15): one research turn of science per [WorldSettings.researchMinutes] */
@RunWith(GdxTestRunner::class)
class ResearchPaceTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val settings = WorldSettings()
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour
    private val from = 1_800_000_000_000L
    private val margin = 1440 * minute
    /** Ancient open, Classical and later closed */
    private val gate = TechGate(-4000, settings.eraYears, settings.techEras)
    /** No era ever opens again: no deadline, so no catch-up */
    private val noDeadline = settings.eraYears.keys.associateWith { if (it == "Ancient era") 0L else Long.MAX_VALUE }

    /** Only the Classical era opens, at [classical] */
    private fun classicalAt(classical: Long) = noDeadline + ("Classical era" to classical)

    private fun pace(minutes: Map<String, Int> = settings.researchMinutes, until: Long = 0, opensAt: Map<String, Long> = noDeadline) =
        ResearchPace(minutes, 2, until, opensAt, margin, 30 * day, gate)

    /** A starter land researching [queue] (every open tech when empty) at [science] a turn */
    private fun civ(science: Float, vararg queue: String): Civilization {
        val land = FightTestKit.land("1")
        gate.install(land)
        val civ = land.getCivilization("1")
        civ.tech.techsToResearch.clear()
        civ.tech.techsToResearch.addAll(if (queue.isEmpty()) openTechs(civ) else queue.toList())
        civ.stats.statsForNextTurn = Stats(science = science)
        return civ
    }

    private fun openTechs(civ: Civilization) = civ.gameInfo.ruleset.technologies.values
        .filter { gate.isOpen(it) && !civ.tech.isResearched(it.name) && !it.isContinuallyResearchable() }
        .sortedBy { it.column!!.columnNumber }.map { it.name }

    private fun remainingOpenScience(civ: Civilization) =
        openTechs(civ).sumOf { civ.tech.costOfTech(it) - civ.tech.researchOfTech(it) }

    @Test
    fun anHourIsOneTurnOfScience() {
        val civ = civ(10f, "Pottery")
        assertEquals(10, pace().count(civ, from, from + hour))
        assertEquals(10, civ.tech.researchOfTech("Pottery"))
    }

    @Test
    fun thePaceFollowsTheTechsEra() {
        val civ = civ(10f, "Pottery")
        assertEquals(5, pace(minutes = settings.researchMinutes + ("Ancient era" to 120)).count(civ, from, from + hour))
    }

    @Test
    fun theAcceleratorDoublesOnlyItsWindow() {
        val civ = civ(10f, "Pottery")
        assertEquals(15, pace(until = from + 30 * minute).count(civ, from, from + hour))
    }

    /** Review: a land counted after the accelerator was used must not get the time before its use sped up */
    @Test
    fun theAcceleratorDoesNotSpeedUpTimeBeforeItWasUsed() {
        val civ = civ(10f, "Pottery")
        val pace = ResearchPace(settings.researchMinutes, 2, from + 90 * minute, noDeadline, margin, 30 * day, gate,
            acceleratorFrom = from + 30 * minute)
        // 30 minutes at the own pace (5), then 30 minutes at twice it (10)
        assertEquals(15, pace.count(civ, from, from + hour))
    }

    /** Review: with nothing chosen to research, science waits as overflow only up to five turns of it (vanilla's cap) */
    @Test
    fun anEmptyQueueKeepsAtMostFiveTurnsOfScience() {
        val civ = civ(10f, "Pottery")
        civ.tech.techsToResearch.clear()
        pace().count(civ, from, from + 30 * day)
        assertEquals(50, civ.tech.getOverflowScience())
    }

    @Test
    fun catchUpCarriesAWeakLand() {
        val civ = civ(0f)
        val remaining = remainingOpenScience(civ)
        // the deadline is 9 h away, and catch-up aims an hour past it: a tenth of the open science an hour
        val added = pace(opensAt = classicalAt(from + margin + 9 * hour)).count(civ, from, from + hour)
        assertEquals(remaining / 10.0, added.toDouble(), 1.0)
    }

    @Test
    fun aStrongLandOutrunsTheDeadline() {
        val civ = civ(600f)
        assertTrue(remainingOpenScience(civ) / 10 < 600)
        assertEquals(10, pace(opensAt = classicalAt(from + margin + 9 * hour)).count(civ, from, from + minute))
    }

    @Test
    fun aLongAbsenceFinishesSeveralTechsButNoGatedOne() {
        val civ = civ(50f)
        val open = openTechs(civ)
        assertTrue(open.size > 3)
        pace(opensAt = classicalAt(from + 20 * day)).count(civ, from, from + 30 * day)
        for (tech in open) assertTrue(tech, civ.tech.isResearched(tech))
        assertTrue(civ.tech.researchedTechnologies.all { gate.isOpen(it) })
        assertTrue(civ.tech.getOverflowScience() > 0)
    }

    @Test
    fun aClockOfZeroStartsCountingNow() {
        val civ = civ(10f, "Pottery")
        assertEquals(0, pace().count(civ, 0, from))
        assertEquals(0, pace().count(civ, from + hour, from))
        assertEquals(0, civ.tech.researchOfTech("Pottery"))
    }

    /** Counted every minute, as the app does, open techs past their deadline are all done within the hour */
    @Test
    fun aPassedDeadlineFinishesWithinAnHour() {
        val civ = civ(0f)
        val open = openTechs(civ)
        val pace = pace(opensAt = classicalAt(from + margin - 10 * minute))
        for (tick in 0 until 30) pace.count(civ, from + tick * minute, from + (tick + 1) * minute)
        assertFalse(open.all { civ.tech.isResearched(it) })
        for (tick in 30 until 60) pace.count(civ, from + tick * minute, from + (tick + 1) * minute)
        for (tech in open) assertTrue(tech, civ.tech.isResearched(tech))
    }

    @Test
    fun millisToFinishUsesTheSameRate() {
        val civ = civ(10f, "Pottery")
        civ.tech.techsInProgress["Pottery"] = civ.tech.costOfTech("Pottery") - 25
        assertEquals(9_000_000L, pace().millisToFinish(civ, from))
        civ.tech.techsToResearch.clear()
        assertEquals(null, pace().millisToFinish(civ, from))
    }

    /** The tech screen shows each tech's time as if it were researched now */
    @Test
    fun millisToFinishAnotherTechAsIfItWereCurrent() {
        val civ = civ(10f, "Pottery")
        val cost = civ.tech.costOfTech("Mining")
        assertEquals(cost * hour / 10, pace().millisToFinish(civ, from, "Mining"))
    }

    /** Found on the emulator 2026-12-15: the server says an open era opens "now", a time that moves on with every answer;
     *  it is no deadline (Pottery finished in seconds) */
    @Test
    fun anOpenErasMovingOpeningIsNoDeadline() {
        val civ = civ(0f, "Pottery")
        val opensNow = noDeadline + ("Ancient era" to from + 5_000)
        assertEquals(0, pace(opensAt = opensNow).count(civ, from, from + minute))
    }

    /** Every era open: the last era's days run from when the land first counted with every era open, saved with it */
    @Test
    fun theLastEraRunsFromWhenItWasFirstSeen() {
        val civ = civ(0f)
        val allOpen = TechGate(2100, settings.eraYears, settings.techEras)
        val everyEraNow = settings.eraYears.keys.associateWith { from }
        val lastEra = ResearchPace(settings.researchMinutes, 2, 0, everyEraNow, margin, 30 * day, allOpen)
        allOpen.install(civ.gameInfo)
        civ.tech.techsToResearch.clear()
        civ.tech.techsToResearch.add("Pottery")
        lastEra.count(civ, from, from + minute)
        assertEquals(from, civ.gameInfo.researchLastEraSince)
        // later answers say every era opens later still: the days still run from the first count
        val later = ResearchPace(settings.researchMinutes, 2, 0, settings.eraYears.keys.associateWith { from + 10 * day }, margin, 30 * day, allOpen)
        later.count(civ, from + 10 * day, from + 10 * day + minute)
        assertEquals(from, civ.gameInfo.researchLastEraSince)
    }
}
