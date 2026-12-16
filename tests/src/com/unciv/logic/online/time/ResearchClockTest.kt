package com.unciv.logic.online.time

import com.unciv.logic.GameInfo
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.online.OnlineLands
import com.unciv.logic.online.WorldSettings
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.models.stats.Stats
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A land counts research by the server's time, not by its turns (research in real time, 2026-12-15) */
@RunWith(GdxTestRunner::class)
class ResearchClockTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val settings = WorldSettings()
    private val hour = 3_600_000L
    private val t0 = 1_800_000_000_000L
    private val gate = TechGate(-4000, settings.eraYears, settings.techEras)
    private val noDeadline = settings.eraYears.keys.associateWith { if (it == "Ancient era") 0L else Long.MAX_VALUE }
    private val pace = ResearchPace(settings.researchMinutes, 2, 0, noDeadline, 1440 * 60_000L, 30 * 24 * hour, gate)

    /** A starter land researching Pottery at 10 science a turn, with [paced] research */
    private fun land(paced: Boolean = true): GameInfo {
        val land = FightTestKit.land("1")
        gate.install(land)
        if (paced) land.researchPace = pace
        val civ = land.getCivilization("1")
        civ.tech.techsToResearch.clear()
        civ.tech.techsToResearch.add("Pottery")
        civ.stats.statsForNextTurn = Stats(science = 10f)
        return land
    }

    private fun pottery(land: GameInfo) = land.getCivilization("1").tech.researchOfTech("Pottery")

    @Test
    fun endTurnAddsNoScienceInAnOnlineLand() {
        val paced = land()
        paced.getCivilization("1").tech.endTurn(20)
        assertEquals(0, pottery(paced))
        val turns = land(paced = false)
        turns.getCivilization("1").tech.endTurn(20)
        assertEquals(20, pottery(turns))
    }

    @Test
    fun countToMovesTheClock() {
        val land = land()
        land.researchClock = t0
        ResearchClock.countTo(land, t0 + hour)
        assertEquals(10, pottery(land))
        assertEquals(t0 + hour, land.researchClock)
    }

    @Test
    fun aSecondCountOfTheSameSpanAddsNothing() {
        val land = land()
        land.researchClock = t0
        ResearchClock.countTo(land, t0 + hour)
        ResearchClock.countTo(land, t0 + hour)
        ResearchClock.countTo(land, t0)
        assertEquals(10, pottery(land))
        assertEquals(t0 + hour, land.researchClock)
    }

    @Test
    fun aClockOfZeroStartsNow() {
        val land = land()
        ResearchClock.countTo(land, t0)
        assertEquals(0, pottery(land))
        assertEquals(t0, land.researchClock)
    }

    @Test
    fun withoutAPaceNothingIsCounted() {
        val land = land(paced = false)
        land.researchClock = t0
        ResearchClock.countTo(land, t0 + hour)
        assertEquals(0, pottery(land))
        assertEquals(t0, land.researchClock)
    }

    /** The phone's own clock never counts: server time moves with the time the phone has been running */
    @Test
    fun phoneClockChangeDoesNotCount() {
        assertEquals(61_000L, ServerTime(1_000, nanoAtReceipt = 0).now(nanoNow = 60_000_000_000L))
    }

    @Test
    fun theClockTravelsWithTheSave() {
        val land = land()
        land.researchClock = t0
        land.researchCarry = 0.25
        val loaded = UncivFiles.gameInfoFromString(OnlineLands.save(land))
        assertEquals(t0, loaded.researchClock)
        assertEquals(0.25, loaded.researchCarry, 0.0)
        val copy = land.clone()
        assertEquals(t0, copy.researchClock)
        assertEquals(pace, copy.researchPace)
    }
}
