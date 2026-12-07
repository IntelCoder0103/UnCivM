package com.unciv.logic.online.vassal

import com.unciv.logic.civilization.Civilization
import com.unciv.logic.online.defaultEraYears
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.logic.online.time.TechGate
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class TechTransferTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private fun civ(id: String, vararg techs: String): Civilization {
        val civ = FightTestKit.land(id, seed = id.toLong()).getCivilization(id)
        for (tech in techs) civ.tech.addTechnology(tech, showNotification = false)
        return civ
    }

    /** Every tech up to and including [era] */
    private fun upTo(civ: Civilization, era: String, gate: TechGate) {
        val order = civ.gameInfo.ruleset.eras.keys.toList()
        val techs = civ.gameInfo.ruleset.technologies.values.filter { order.indexOf(gate.gateEra(it)) <= order.indexOf(era) }
        for (tech in techs.sortedBy { it.column!!.columnNumber }) civ.tech.addTechnology(tech.name, showNotification = false)
    }

    private fun tech(civ: Civilization, name: String) = civ.gameInfo.ruleset.technologies[name]!!

    private val noOverrides = TechGate(2020, defaultEraYears, emptyMap())

    @Test
    fun givableNeedsPrerequisites() {
        val giver = civ("1", "Pottery", "Writing")
        val receiver = civ("2")
        assertNull(TechTransfer.problem(tech(giver, "Pottery"), giver, receiver, noOverrides))
        assertEquals("They need [Pottery] first", TechTransfer.problem(tech(giver, "Writing"), giver, receiver, noOverrides))
        assertTrue("Pottery" in TechTransfer.givable(giver, receiver, noOverrides).map { it.name })
        assertFalse("Writing" in TechTransfer.givable(giver, receiver, noOverrides).map { it.name })
    }

    @Test
    fun onlyTechsTheGiverHasAndTheReceiverLacks() {
        val giver = civ("1", "Pottery")
        val receiver = civ("2", "Pottery")
        assertEquals("You do not have [Writing]", TechTransfer.problem(tech(giver, "Writing"), giver, receiver, noOverrides))
        assertEquals("They have [Pottery] already", TechTransfer.problem(tech(giver, "Pottery"), giver, receiver, noOverrides))
    }

    @Test
    fun givableStopsAtTheReceiversEra() {
        val giver = civ("1")
        upTo(giver, "Classical era", noOverrides)
        val receiver = civ("2", "The Wheel", "Archery")
        // Mathematics (Classical) needs The Wheel and Archery, which the receiver has, but they are in the Ancient era
        assertEquals("[Mathematics] is past their era", TechTransfer.problem(tech(giver, "Mathematics"), giver, receiver, noOverrides))
        assertTrue(TechTransfer.givable(giver, receiver, noOverrides).all { it.era() == "Ancient era" })
    }

    @Test
    fun lateTechsUseTheGateEra() {
        val gate = TechGate(2020, defaultEraYears, mapOf("Computers" to "Atomic era"))
        val giver = civ("1")
        upTo(giver, "Atomic era", gate)
        val receiver = civ("2")
        upTo(receiver, "Modern era", gate)
        assertEquals("[Computers] is past their era", TechTransfer.problem(tech(giver, "Computers"), giver, receiver, gate))
    }
}
