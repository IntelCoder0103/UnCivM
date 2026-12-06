package com.unciv.logic.online.fight

import com.unciv.logic.GameInfo
import com.unciv.logic.civilization.AlertType
import com.unciv.logic.civilization.PopupAlert
import com.unciv.logic.online.fight.FightTestKit.fight
import com.unciv.logic.online.fight.FightTestKit.land
import com.unciv.logic.online.fight.FightTestKit.takeTown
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
class FightEndTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    /** Capture gold grows with the turns a town has been held; a starter land is on turn 0, where it is 0 */
    private fun heldFiftyTurns(state: FightState) = state.apply { game.turns = 50 }

    private fun capital(state: FightState) = state.game.tileMap[state.capitalLocation].getCity()!!

    /** A defender land with a second town 4 to 6 tiles from the capital */
    private fun landWithTwoTowns(): GameInfo {
        val land = land("d")
        val civ = land.getCivilization("d")
        val capital = civ.getCapital()!!.getCenterTile()
        val tile = land.tileMap.values.first { it.isLand && !it.isImpassible() && it.getContinent() == capital.getContinent()
            && it.aerialDistanceTo(capital) in 4..6 && it.getOwner() == null && it.getUnits().none() }
        civ.addCity(tile.position)
        return land
    }

    @Test
    fun humanCaptureEndsFightAndPaysGold() {
        val state = heldFiftyTurns(fight(attackers = listOf("a1")))
        takeTown(state, capital(state))
        val result = FightEnd.checkAfterOrder(state)!!
        assertEquals(FightOutcome.AttackersWon, result.outcome)
        assertEquals("a1", result.capturerId)
        assertTrue(result.capitalTaken)
        assertTrue(result.players["a1"]!!.goldGained > 0)
        assertEquals(result, state.result)
    }

    @Test
    fun humanCaptureWithPopupPath() {
        // with a world screen, taking a town only opens the choice popup and the town stays with its owner for now
        val state = heldFiftyTurns(fight(attackers = listOf("a1")))
        val city = capital(state)
        city.getCenterTile().militaryUnit?.destroy()
        state.game.getCivilization("a1").popupAlerts += PopupAlert(AlertType.CityConquered, city.id)
        val result = FightEnd.checkAfterOrder(state)!!
        assertEquals(FightOutcome.AttackersWon, result.outcome)
        assertEquals("a1", result.capturerId)
        assertTrue(result.capitalTaken)
        assertTrue(result.players["a1"]!!.goldGained > 0)
        assertTrue(state.game.getCivilization("a1").popupAlerts.none { it.type == AlertType.CityConquered })
    }

    @Test
    fun defenderUnitsOutsideCitySurvive() {
        val state = heldFiftyTurns(fight(attackers = listOf("a1")))
        val city = capital(state)
        val archer = state.game.getCivilization("d").units.getCivUnits().first { it.name == "Archer" }
        archer.removeFromTile()
        archer.putInTile(state.game.tileMap.values.first {
            it.aerialDistanceTo(city.getCenterTile()) == 2 && it.isLand && !it.isImpassible() && it.getUnits().none() })
        val outside = state.game.getCivilization("d").units.getCivUnits()
            .filter { it.getTile() != city.getCenterTile() }.map { it.id }.toSet()
        takeTown(state, city)
        val result = FightEnd.checkAfterOrder(state)!!
        val defender = result.players["d"]!!
        val index = defender.survivors.indexOfFirst { it.id == archer.id }
        assertTrue(index >= 0)
        assertEquals(archer.health, defender.survivors[index].health)
        assertEquals(outside, defender.survivors.map { it.id }.toSet()) // the units in the town fell with it
        assertTrue(defender.positions[index].let { it != city.location && state.game.tileMap[it].aerialDistanceTo(city.getCenterTile()) == 2 })
        assertEquals(100, result.townHealth[city.id]) // half of a starter town's 200
    }

    @Test
    fun townWithoutDefenderUnitsStillBombards() {
        val state = fight(attackers = listOf("a1"))
        val defender = state.game.getCivilization("d")
        for (unit in defender.units.getCivUnits().toList()) unit.destroy()
        val warrior = state.game.getCivilization("a1").units.getCivUnits().first { it.name == "Warrior" }
        val next = capital(state).getCenterTile().neighbors.first { it.isLand && !it.isImpassible() && it.getUnits().none() }
        warrior.removeFromTile()
        warrior.putInTile(next)
        FightTurns.beginTurn(state); FightTurns.endTurn(state) // a1's turn passes
        FightStandIn.playTurn(state)
        assertFalse(defender.isDefeated())
        assertTrue(warrior.health < 100)
    }

    @Test
    fun helperKeepsOpenBordersWhenDefenderHasNoUnits() {
        val state = heldFiftyTurns(fight(attackers = listOf("a1"), helpers = listOf("h1"), defenderLand = landWithTwoTowns()))
        val capitalCity = capital(state)
        val helperUnit = state.game.getCivilization("h1").units.getCivUnits().first()
        helperUnit.removeFromTile()
        helperUnit.putInTile(capitalCity.getTiles().first { !it.isCityCenter() && it.isLand && !it.isImpassible() && it.getUnits().none() })
        val position = helperUnit.getTile().position
        for (unit in state.game.getCivilization("d").units.getCivUnits().toList()) unit.destroy()
        takeTown(state, state.game.getCivilization("d").cities.first { !it.isCapital() })
        assertNull(FightEnd.checkAfterOrder(state))
        val loaded = FightState.fromSaveString(state.toSaveString())
        FightTurns.endTurn(loaded) // a1's turn ends
        FightTurns.beginTurn(loaded); FightTurns.endTurn(loaded) // the defender's turn
        assertEquals("h1", loaded.currentPlayerId())
        FightTurns.beginTurn(loaded)
        assertEquals(position, loaded.game.getCivilization("h1").units.getCivUnits().first { it.id == helperUnit.id }.getTile().position)
    }

    @Test
    fun allAttackersLostDefenceWins() {
        val state = fight(attackers = listOf("a1", "a2"))
        for (id in listOf("a1", "a2"))
            for (unit in state.game.getCivilization(id).units.getCivUnits().toList()) unit.destroy()
        assertEquals(FightOutcome.DefenceWon, FightEnd.checkAfterOrder(state)!!.outcome)
    }

    @Test
    fun fightGoesOnWhileAnAttackerHasUnits() {
        val state = fight(attackers = listOf("a1", "a2"))
        for (unit in state.game.getCivilization("a1").units.getCivUnits().toList()) unit.destroy()
        assertNull(FightEnd.checkAfterOrder(state))
    }

    @Test
    fun roundLimitDefenceWins() {
        val state = fight(attackers = listOf("a1"))
        state.settings.rounds = 2
        repeat(3) { FightTurns.beginTurn(state); FightTurns.endTurn(state) }
        assertNull(state.result)
        FightTurns.beginTurn(state); FightTurns.endTurn(state)
        assertEquals(FightOutcome.DefenceWon, state.result!!.outcome)
        assertEquals(false, state.result!!.capitalTaken)
    }

    @Test
    fun nonCapitalTakenFightGoesOn() {
        val state = heldFiftyTurns(fight(attackers = listOf("a1"), defenderLand = landWithTwoTowns()))
        val town = state.game.getCivilization("d").cities.first { !it.isCapital() }
        val attacker = state.game.getCivilization("a1")
        val goldBefore = attacker.gold
        takeTown(state, town)
        assertEquals("precondition: the town was taken", "a1", town.civ.civID)
        assertNull(FightEnd.checkAfterOrder(state))
        assertEquals(goldBefore, attacker.gold)
        // the fight ends later: the town goes back at half health
        state.settings.rounds = 1
        FightTurns.endTurn(state); FightTurns.beginTurn(state); FightTurns.endTurn(state)
        assertEquals(100, state.result!!.townHealth[town.id]) // half of 200
    }

    @Test
    fun defenderRetakingATownKeepsNoCaptureGold() {
        val state = heldFiftyTurns(fight(attackers = listOf("a1"), defenderLand = landWithTwoTowns()))
        val town = state.game.getCivilization("d").cities.first { !it.isCapital() }
        takeTown(state, town)
        assertNull(FightEnd.checkAfterOrder(state))
        FightTurns.endTurn(state) // a1's turn ends
        state.game.turns += 50 // so taking it back pays capture gold
        val defender = state.game.getCivilization("d")
        val goldBefore = defender.gold
        takeTown(state, town, "d")
        assertEquals("precondition: the town was taken back", "d", town.civ.civID)
        assertTrue("precondition: retaking paid gold", defender.gold > goldBefore)
        assertNull(FightEnd.checkAfterOrder(state))
        assertEquals(goldBefore, defender.gold)
    }

    @Test
    fun helperTakingATownKeepsNoCaptureGold() {
        val state = heldFiftyTurns(fight(attackers = listOf("a1"), helpers = listOf("h1"), defenderLand = landWithTwoTowns()))
        val town = state.game.getCivilization("d").cities.first { !it.isCapital() }
        takeTown(state, town)
        assertNull(FightEnd.checkAfterOrder(state))
        FightTurns.endTurn(state) // a1's turn ends
        FightTurns.beginTurn(state); FightTurns.endTurn(state) // the defender's turn
        state.game.turns += 50
        val helper = state.game.getCivilization("h1")
        val goldBefore = helper.gold
        takeTown(state, town, "h1")
        assertEquals("precondition: the helper took the town", "h1", town.civ.civID)
        assertTrue("precondition: taking it paid gold", helper.gold > goldBefore)
        assertNull(FightEnd.checkAfterOrder(state))
        assertEquals(goldBefore, helper.gold)
    }

    @Test
    fun capitalTakenEndsFightEvenWithOtherTowns() {
        val state = heldFiftyTurns(fight(attackers = listOf("a1", "a2"), defenderLand = landWithTwoTowns()))
        FightTurns.beginTurn(state); FightTurns.endTurn(state) // a1's turn passes; a2 takes the capital
        takeTown(state, capital(state), "a2")
        val result = FightEnd.checkAfterOrder(state)!!
        assertEquals(FightOutcome.AttackersWon, result.outcome)
        assertEquals("a2", result.capturerId)
        assertTrue(state.game.getCivilization("d").cities.isNotEmpty())
    }

    @Test
    fun leaveSendsUnitsHome() {
        val state = fight(attackers = listOf("a1", "a2"), helpers = listOf("h1"))
        assertTrue(runCatching { FightEnd.leave(state, "a2") }.exceptionOrNull() is IllegalStateException)
        FightTurns.beginTurn(state)
        FightEnd.leave(state, "a1")
        assertTrue(state.game.getCivilization("a1").units.getCivUnits().none())
        assertTrue(state.game.tileMap.values.none { tile -> tile.getUnits().any { it.owner == "a1" } })
        assertEquals("a2", state.currentPlayerId())
        FightTurns.beginTurn(state); FightTurns.endTurn(state) // a2
        assertTrue(runCatching { FightEnd.leave(state, "d") }.exceptionOrNull() is IllegalStateException)
        FightTurns.beginTurn(state); FightTurns.endTurn(state) // d
        FightTurns.beginTurn(state)
        FightEnd.leave(state, "h1")
        assertEquals("a2", state.currentPlayerId())
        // end the fight to read the result
        for (unit in state.game.getCivilization("a2").units.getCivUnits().toList()) unit.destroy()
        val result = FightEnd.checkAfterOrder(state)!!
        assertEquals(3, result.players["a1"]!!.survivors.size)
        assertEquals(3, result.players["h1"]!!.survivors.size)
    }

    @Test
    fun leavingIsKeptInTheSave() {
        val state = fight(attackers = listOf("a1", "a2"))
        FightTurns.beginTurn(state)
        FightEnd.leave(state, "a1")
        val loaded = FightState.fromSaveString(state.toSaveString())
        assertEquals(3, loaded.leftResults["a1"]!!.survivors.size)
        assertEquals("a2", loaded.currentPlayerId())
    }

    @Test
    fun lostUnitsRecorded() {
        val state = fight(attackers = listOf("a1"))
        state.game.getCivilization("a1").units.getCivUnits().first { it.name == "Warrior" }.destroy()
        state.settings.rounds = 1
        repeat(2) { FightTurns.beginTurn(state); FightTurns.endTurn(state) }
        val a1 = state.result!!.players["a1"]!!
        assertEquals(listOf("Warrior"), a1.lostUnitNames.toList())
        assertEquals(2, a1.survivors.size)
    }
}
