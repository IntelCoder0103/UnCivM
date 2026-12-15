package com.unciv.logic.online.fight

import com.unciv.logic.map.HexCoord
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class FightStateTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private fun state(attackers: List<String>, helpers: List<String>) = FightState().apply {
        defenderId = "d"
        attackerIds.addAll(attackers)
        helperIds.addAll(helpers)
    }

    @Test
    fun defaultsMatchDesign() {
        val settings = FightSettings()
        assertEquals(10, settings.rounds)
        assertEquals(120, settings.turnSeconds)
        assertEquals(3, settings.wakeDistance)
        assertEquals(6, settings.entryDistance)
    }

    @Test
    fun turnOrderAttackersDefenderHelpers() {
        val state = state(listOf("a2", "a1"), listOf("h1"))
        assertEquals(listOf("a2", "a1", "d", "h1"), state.turnOrder())
        state.leftIds += "a2"
        assertEquals(listOf("a1", "d", "h1"), state.turnOrder())
    }

    @Test
    fun sideOfCountsSwitchAtOnce() {
        val state = state(listOf("a1"), listOf("h1"))
        state.pendingSwitchIds += "a1"
        assertEquals(FightRole.Helper, state.sideOf("a1"))
        assertEquals(listOf("a1", "d", "h1"), state.turnOrder())
        assertEquals(null, state.sideOf("d"))
        state.leftIds += "h1"
        assertEquals(null, state.sideOf("h1"))
    }

    @Test
    fun saveRoundTrip() {
        val state = state(listOf("a1"), listOf("h1")).apply {
            round = 3
            turnIndex = 1
            version = 5
            settings = FightSettings(rounds = 4)
            absentIds += "a1"
            absentSince["a1"] = 1_765_000_123_457L
            pendingSwitchIds += "h1"
            pendingJoins["a9"] = FightRole.Attacker
            capitalLocation = HexCoord(2, -3)
            goldAtEntry["a1"] = 40
            goldAtLastCheck["a1"] = 45
            game = StarterLand.create("Rome", "d", 1L)
        }
        val loaded = FightState.fromSaveString(state.toSaveString())
        assertEquals("d", loaded.defenderId)
        assertEquals(listOf("a1"), loaded.attackerIds.toList())
        assertEquals(listOf("h1"), loaded.helperIds.toList())
        assertEquals(3, loaded.round)
        assertEquals(1, loaded.turnIndex)
        assertEquals(5, loaded.version)
        assertEquals(4, loaded.settings.rounds)
        assertEquals(120, loaded.settings.turnSeconds)
        assertEquals(setOf("a1"), loaded.absentIds.toSet())
        assertEquals(1_765_000_123_457L, loaded.absentSince["a1"])
        assertEquals(setOf("h1"), loaded.pendingSwitchIds.toSet())
        assertEquals(mapOf("a9" to FightRole.Attacker), loaded.pendingJoins.toMap())
        assertEquals(HexCoord(2, -3), loaded.capitalLocation)
        assertEquals(mapOf("a1" to 40), loaded.goldAtEntry.toMap())
        assertEquals(mapOf("a1" to 45), loaded.goldAtLastCheck.toMap())
        assertEquals(null, loaded.result)
        assertEquals(state.game.civilizations.map { it.civID }, loaded.game.civilizations.map { it.civID })
        assertEquals("d", loaded.currentPlayerId())
    }

    @Test
    fun resultSurvivesSave() {
        val state = state(listOf("a1"), listOf()).apply {
            game = StarterLand.create("Rome", "d", 1L)
            result = FightResult(outcome = FightOutcome.AttackersWon, capturerId = "a1", capitalTaken = true).apply {
                townHealth["city1"] = 100
                players["a1"] = PlayerFightResult(goldGained = 12).apply { lostUnitNames += "Warrior" }
                pillaged += PillageMark(HexCoord(1, 1), improvementIsPillaged = true, roadIsPillaged = false)
            }
        }
        val result = FightState.fromSaveString(state.toSaveString()).result!!
        assertEquals(FightOutcome.AttackersWon, result.outcome)
        assertEquals("a1", result.capturerId)
        assertEquals(true, result.capitalTaken)
        assertEquals(100, result.townHealth["city1"])
        assertEquals(12, result.players["a1"]!!.goldGained)
        assertEquals(listOf("Warrior"), result.players["a1"]!!.lostUnitNames.toList())
        assertEquals(HexCoord(1, 1), result.pillaged.single().position)
        assertEquals(true, result.pillaged.single().improvementIsPillaged)
    }
}
