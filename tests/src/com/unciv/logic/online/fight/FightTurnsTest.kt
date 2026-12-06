package com.unciv.logic.online.fight

import com.unciv.logic.online.fight.FightTestKit.fight
import com.unciv.logic.online.fight.FightTestKit.land
import com.unciv.logic.online.fight.FightTestKit.unitIds
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class FightTurnsTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    /** Plays [turns] turns with no orders and returns who played each */
    private fun play(state: FightState, turns: Int): List<String> = (1..turns).map {
        val id = state.currentPlayerId()
        FightTurns.beginTurn(state)
        FightTurns.endTurn(state)
        id
    }

    @Test
    fun playerWithNoUnitsLeftIsSkipped() {
        val state = fight(attackers = listOf("a1", "a2"), helpers = listOf("h1"))
        for (id in listOf("a2", "h1")) for (unit in state.game.getCivilization(id).units.getCivUnits().toList()) unit.destroy()
        assertEquals(listOf("a1", "d", "a1", "d"), play(state, 4))
    }

    @Test
    fun orderIsAttackersDefenderHelpers() {
        val state = fight(attackers = listOf("a1", "a2"), helpers = listOf("h1"))
        assertEquals(listOf("a1", "a2", "d", "h1"), play(state, 4))
        assertEquals(2, state.round)
        assertEquals(4, state.version)
    }

    @Test
    fun switchMovesGroupAtNextRound() {
        val state = fight(attackers = listOf("a1", "a2"), helpers = listOf("h1"))
        state.pendingSwitchIds += "a2"
        assertEquals(listOf("a1", "a2", "d", "h1"), play(state, 4))
        assertEquals(listOf("a1", "d", "h1", "a2"), play(state, 4))
        assertEquals(FightRole.Helper, state.sideOf("a2"))
        assertEquals(emptySet<String>(), state.pendingSwitchIds.toSet())
    }

    @Test
    fun unitsRefreshAtOwnTurnStart() {
        val state = fight(attackers = listOf("a1"))
        val unit = state.game.getCivilization("a1").units.getCivUnits().first()
        unit.currentMovement = 0f
        unit.attacksThisTurn = 1
        FightTurns.beginTurn(state)
        assertEquals(unit.getMaxMovement().toFloat(), unit.currentMovement)
        assertEquals(0, unit.attacksThisTurn)
    }

    @Test
    fun cityHealsTwentyOnDefenderEnd() {
        val state = fight(attackers = listOf("a1"))
        val city = state.game.getCivilization("d").cities.first()
        play(state, 1) // a1
        city.health = 100
        play(state, 1) // d
        assertEquals(120, city.health)
        play(state, 1) // a1
        city.health = 190
        play(state, 1) // d
        assertEquals(200, city.health)
    }

    @Test
    fun attackersCityHealthUnchangedOnTheirTurn() {
        val state = fight(attackers = listOf("a1"))
        val city = state.game.getCivilization("d").cities.first()
        city.health = 100
        play(state, 1) // a1
        assertEquals(100, city.health)
    }

    @Test
    fun economyPaused() {
        val state = fight(attackers = listOf("a1"), helpers = listOf("h1"))
        fun snapshot() = state.game.civilizations.filter { it.isMajorCiv }.map { civ ->
            listOf(civ.civID, civ.gold, civ.tech.techsResearched.size, civ.tech.techsInProgress.toMap(), civ.tech.currentTechnologyName(),
                civ.policies.storedCulture,
                civ.cities.map { listOf(it.population.population, it.population.foodStored,
                    it.cityConstructions.inProgressConstructions.toMap(), it.cityConstructions.constructionQueue.toList()) })
        }
        val before = snapshot()
        play(state, 30) // 10 rounds of 3 turns
        assertEquals(11, state.round)
        assertEquals(before, snapshot())
    }

    @Test
    fun turnCounterRises() {
        val state = fight(attackers = listOf("a1"))
        val start = state.game.turns
        play(state, 2)
        assertEquals(start + 1, state.game.turns)
        play(state, 6)
        assertEquals(start + 4, state.game.turns)
    }

    @Test
    fun pendingJoinsAtNextRound() {
        val state = fight(attackers = listOf("a1"))
        play(state, 1) // a1
        val home = land("a2", seed = 5L)
        FightSetup.join(state, home, "a2", unitIds(home, "a2"), 6, FightRole.Attacker)
        assertEquals(listOf("d"), play(state, 1))
        assertEquals(listOf("a1", "a2", "d"), play(state, 3))
        assertEquals(emptyMap<String, FightRole>(), state.pendingJoins.toMap())
    }

    @Test
    fun currentPlayerIsSetOnTheGame() {
        val state = fight(attackers = listOf("a1"))
        play(state, 1)
        FightTurns.beginTurn(state)
        assertEquals("d", state.game.currentPlayer)
        assertEquals("d", state.game.currentPlayerCiv.civID)
    }
}
