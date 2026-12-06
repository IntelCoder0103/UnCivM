package com.unciv.logic.online.fight

import com.unciv.logic.online.fight.FightTestKit.fight
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class FightSidesTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private fun skipTurn(state: FightState) { FightTurns.beginTurn(state); FightTurns.endTurn(state) }

    @Test
    fun switcherUnitsStayInPlace() {
        val state = fight(attackers = listOf("a1", "a2"))
        val game = state.game
        val owned = game.tileMap.values.filter { it.getOwner()?.civID == "d" && it.isLand && !it.isImpassible()
            && !it.isCityCenter() && it.getUnits().none() }.toList()
        val a2Units = game.getCivilization("a2").units.getCivUnits().toList()
        for ((unit, tile) in a2Units.zip(owned)) { unit.removeFromTile(); unit.putInTile(tile) }
        val before = a2Units.map { it.id to it.getTile().position }
        skipTurn(state) // a1
        FightTurns.beginTurn(state)
        FightSides.switchSide(state, "a2")
        assertEquals(before, a2Units.map { it.id to it.getTile().position })
        assertTrue(a2Units.all { !it.isDestroyed })
        // and after the save the units are still there (open borders come back from the agreement)
        val loaded = FightState.fromSaveString(state.toSaveString())
        assertEquals(before, loaded.game.getCivilization("a2").units.getCivUnits().map { it.id to it.getTile().position }.toList())
    }

    @Test
    fun switcherNowAtWarWithFormerSide() {
        val state = fight(attackers = listOf("a1", "a2"))
        skipTurn(state)
        FightTurns.beginTurn(state)
        FightSides.switchSide(state, "a2")
        val game = state.game
        val a2 = game.getCivilization("a2")
        assertTrue(a2.isAtWarWith(game.getCivilization("a1")))
        assertFalse(a2.isAtWarWith(game.getCivilization("d")))
        assertTrue(a2.getDiplomacyManager("d")!!.hasOpenBorders)
        assertFalse(game.getCivilization("a1").getDiplomacyManager("a2")!!.hasOpenBorders)
        assertEquals("d", state.currentPlayerId()) // switching ends the turn
    }

    @Test
    fun lastAttackerSwitchingEndsWithDefenceWin() {
        val state = fight(attackers = listOf("a1"))
        FightTurns.beginTurn(state)
        FightSides.switchSide(state, "a1")
        assertEquals(FightOutcome.DefenceWon, state.result!!.outcome)
    }

    @Test
    fun ownerCannotSwitch() {
        val state = fight(attackers = listOf("a1"))
        skipTurn(state)
        FightTurns.beginTurn(state)
        assertTrue(runCatching { FightSides.switchSide(state, "d") }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun onlyOnOwnTurn() {
        val state = fight(attackers = listOf("a1", "a2"))
        FightTurns.beginTurn(state)
        assertTrue(runCatching { FightSides.switchSide(state, "a2") }.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun switchBackWorks() {
        val state = fight(attackers = listOf("a1"), helpers = listOf("h1"))
        skipTurn(state) // a1
        skipTurn(state) // d
        FightTurns.beginTurn(state)
        FightSides.switchSide(state, "h1")
        val game = state.game
        assertTrue(game.getCivilization("h1").isAtWarWith(game.getCivilization("d")))
        assertFalse(game.getCivilization("h1").isAtWarWith(game.getCivilization("a1")))
        assertEquals(listOf("a1", "h1", "d"), state.turnOrder())
    }
}
