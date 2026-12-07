package com.unciv.logic.online.time

import com.unciv.logic.GameInfo
import com.unciv.logic.online.MyCalendar
import com.unciv.logic.online.EraOpening
import com.unciv.logic.online.WorldSettings
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.models.metadata.BaseRuleset
import com.unciv.models.ruleset.RulesetCache
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class TechGateTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val settings = WorldSettings()
    private val vanilla get() = RulesetCache[BaseRuleset.Civ_V_Vanilla.fullName]!!

    private fun gate(year: Int) = TechGate(year, settings.eraYears, settings.techEras)
    private fun tech(name: String) = vanilla.technologies[name]!!

    /** A starter land whose civ has every prerequisite of [tech] */
    private fun landReadyFor(tech: String): GameInfo {
        val land = FightTestKit.land("1")
        val civ = land.getCivilization("1")
        for (needed in civ.tech.getRequiredTechsToDestination(land.ruleset.technologies[tech]!!).dropLast(1))
            civ.tech.addTechnology(needed.name, false)
        return land
    }

    @Test
    fun lateTechsUseTheirGateEra() {
        assertEquals("Modern era", tech("Radar").era())
        assertTrue(gate(1918).isOpen(tech("Plastics")))
        assertFalse(gate(1918).isOpen(tech("Radar")))
        assertTrue(gate(1950).isOpen(tech("Radar")))
        assertEquals(1950, gate(1918).opensIn(tech("Radar")))
        assertEquals("Atomic era", gate(1918).gateEra(tech("Radar")))
        assertTrue(gate(-4000).isOpen(tech("Pottery")))
        assertFalse(gate(-2501).isOpen(tech("Philosophy")))
        assertTrue(gate(-2500).isOpen(tech("Philosophy")))
    }

    @Test
    fun anEraWithoutAYearIsOpen() {
        val noYears = TechGate(-4000, emptyMap(), emptyMap())
        assertTrue(noYears.isOpen(tech("Future Tech")))
        assertNull(noYears.opensIn(tech("Future Tech")))
    }

    @Test
    fun aGatedTechCannotBeResearched() {
        val land = landReadyFor("Plastics")
        val civ = land.getCivilization("1")
        assertTrue(civ.tech.canBeResearched("Plastics"))
        land.techGate = gate(1917)
        assertFalse(civ.tech.canBeResearched("Plastics"))
        assertEquals(emptyList<Any>(), civ.tech.getRequiredTechsToDestination(land.ruleset.technologies["Plastics"]!!))
        land.techGate = gate(1918)
        assertTrue(civ.tech.canBeResearched("Plastics"))
    }

    @Test
    fun theGateSurvivesTheNextTurnCopy() {
        val land = FightTestKit.land("1")
        land.techGate = gate(-4000)
        assertSame(land.techGate, land.clone().techGate)
    }

    @Test
    fun nothingToPickWhenTheRestIsGated() {
        val land = FightTestKit.land("1")
        val civ = land.getCivilization("1")
        for (tech in land.ruleset.technologies.values.filter { it.era() == "Ancient era" }) civ.tech.addTechnology(tech.name, false)
        civ.tech.techsToResearch.clear()
        assertTrue(civ.cities.isNotEmpty())
        assertTrue(civ.shouldOpenTechPicker())
        land.techGate = gate(-4000)
        assertFalse(civ.shouldOpenTechPicker())
    }

    @Test
    fun defaultGateErasAreRealVanillaNames() {
        val eras = vanilla.eras.keys
        for ((tech, era) in settings.techEras) {
            assertTrue(tech, tech in vanilla.technologies)
            assertTrue(era, era in eras)
        }
        assertEquals(eras.toList(), settings.eraYears.keys.toList())
    }

    @Test
    fun noTechOpensBeforeATechItNeeds() {
        val gate = gate(-4000)
        fun yearOf(name: String): Int = gate.opensIn(tech(name))!!
        for (each in vanilla.technologies.values) for (needed in each.prerequisites)
            assertTrue("${each.name} before $needed", yearOf(each.name) >= yearOf(needed))
    }

    @Test
    fun playerGateEraIsTheLatest() {
        val land = FightTestKit.land("1")
        val civ = land.getCivilization("1")
        assertEquals("Ancient era", gate(-4000).playerGateEra(civ))
        civ.tech.addTechnology("Philosophy", false)
        civ.tech.addTechnology("Radar", false)
        assertEquals("Atomic era", gate(-4000).playerGateEra(civ))
    }

    @Test
    fun aGateIsMadeFromTheCalendar() {
        val calendar = MyCalendar(-2500, 2020, 0, 0, 0, settings.eraYears.map { EraOpening(it.key, it.value, 0) },
            settings.techEras, 100, 2, 24, 0)
        val gate = TechGate.of(calendar)
        assertEquals(-2500, gate.year)
        assertEquals(settings.eraYears, gate.eraYears)
        assertEquals(settings.techEras, gate.techEras)
    }

    @Test
    fun aQueuedGatedTechIsDropped() {
        val land = FightTestKit.land("1")
        val civ = land.getCivilization("1")
        civ.tech.techsToResearch.clear()
        civ.tech.techsToResearch.addAll(listOf("Pottery", "Writing", "Philosophy"))
        gate(-4000).install(land)
        assertSame(land.techGate, land.techGate)
        assertEquals(-4000, land.techGate!!.year)
        assertEquals(listOf("Pottery", "Writing"), civ.tech.techsToResearch.toList())
    }

    @Test
    fun scienceSavedWhileGatedIsKept() {
        val land = FightTestKit.land("1")
        val civ = land.getCivilization("1")
        gate(-4000).install(land)
        civ.tech.techsToResearch.clear()
        civ.tech.addScience(5000)
        civ.tech.techsToResearch.add("Pottery")
        civ.tech.updateResearchProgress()
        assertTrue(civ.tech.isResearched("Pottery"))
        assertEquals(5000 - civ.tech.costOfTech("Pottery"), civ.tech.getOverflowScience())
    }
}
