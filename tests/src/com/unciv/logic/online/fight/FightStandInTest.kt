package com.unciv.logic.online.fight

import com.unciv.UncivGame
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.map.mapunit.UpgradeAvailability
import com.unciv.logic.map.tile.Tile
import com.unciv.logic.online.fight.FightTestKit.fight
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class FightStandInTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    /** Plays a1's turn with no orders, so the defender is next */
    private fun skipAttackerTurn(state: FightState) {
        FightTurns.beginTurn(state)
        FightTurns.endTurn(state)
    }

    private fun freeLandTileAt(state: FightState, from: Tile, distance: Int): Tile =
        state.game.tileMap.values.first {
            it.aerialDistanceTo(from) == distance && it.isLand && !it.isImpassible() && it.getUnits().none() && !it.isCityCenter()
        }

    private fun moveTo(unit: MapUnit, tile: Tile) {
        unit.removeFromTile()
        unit.putInTile(tile)
    }

    @Test
    fun defenderHoldsWhenNoEnemyNear() {
        val state = fight(attackers = listOf("a1"))
        val defender = state.game.getCivilization("d")
        val attackers = state.game.getCivilization("a1").units.getCivUnits().toList()
        assertTrue("precondition: attackers arrive far away", defender.units.getCivUnits().all { d ->
            attackers.all { it.getTile().aerialDistanceTo(d.getTile()) > 3 } })
        skipAttackerTurn(state)
        val before = defender.units.getCivUnits().map { it.id to it.getTile().position }.toList()
        FightStandIn.playTurn(state)
        assertEquals(before, defender.units.getCivUnits().map { it.id to it.getTile().position }.toList())
    }

    @Test
    fun defenderWakesWhenEnemyNear() {
        val state = fight(attackers = listOf("a1"))
        val defenderUnit = state.game.getCivilization("d").units.getCivUnits().first { it.name == "Archer" }
        val warrior = state.game.getCivilization("a1").units.getCivUnits().first { it.name == "Warrior" }
        moveTo(warrior, freeLandTileAt(state, defenderUnit.getTile(), 2))
        skipAttackerTurn(state)
        FightStandIn.playTurn(state)
        assertTrue(warrior.health < 100)
    }

    @Test
    fun civiliansStayPutWhenEnemyNear() {
        val state = fight(attackers = listOf("a1"))
        val defender = state.game.getCivilization("d")
        val capital = defender.getCapital()!!.getCenterTile()
        val settler = defender.units.placeUnitNearTile(freeLandTileAt(state, capital, 2).position, state.game.ruleset.units["Settler"]!!)!!
        val warrior = state.game.getCivilization("a1").units.getCivUnits().first { it.name == "Warrior" }
        moveTo(warrior, freeLandTileAt(state, settler.getTile(), 3))
        val position = settler.getTile().position
        skipAttackerTurn(state)
        FightStandIn.playTurn(state)
        assertEquals(1, defender.cities.size)
        assertTrue(!settler.isDestroyed)
        assertEquals(position, settler.getTile().position)
    }

    @Test
    fun standInPlaysTheSameAfterALoad() {
        // the server and phones load the fight between turns: a turn must not depend on whether it was loaded
        val state = fight(attackers = listOf("a1", "a2"))
        val loaded = FightState.fromSaveString(state.toSaveString())
        fun positions(s: FightState) = s.game.civilizations.flatMap { civ -> civ.units.getCivUnits().map { it.id to it.getTile().position }.toList() }.sortedBy { it.first }
        repeat(6) {
            FightStandIn.playTurn(state)
            FightStandIn.playTurn(loaded)
            assertEquals(positions(state), positions(loaded))
        }
    }

    @Test
    fun standInLeavesEconomy() {
        // the trap from the spikes: a full computer turn spent 460 gold; a human's unit automation upgrades units
        val state = fight(attackers = listOf("a1"))
        val defender = state.game.getCivilization("d")
        defender.addGold(500)
        defender.tech.addTechnology("Machinery") // Archer -> Crossbowman upgrade becomes possible (no resource needed)
        UncivGame.Current.settings.automatedUnitsCanUpgrade = true // a device setting: one phone would upgrade, another not
        val city = defender.cities.first()
        val defenderArcher = defender.units.getCivUnits().first { it.name == "Archer" }
        // only the Archer defends, so the enemy is still there when the Archer's turn comes
        for (unit in defender.units.getCivUnits().filter { it.name == "Warrior" }.toList()) unit.destroy()
        assertTrue("precondition: the upgrade is possible", defenderArcher.upgrade.getUpgradesOfKind(isSpecial = false)
            .any { it.upgradedUnit.name == "Crossbowman" && it.availability == UpgradeAvailability.Available })
        val warrior = state.game.getCivilization("a1").units.getCivUnits().first { it.name == "Warrior" }
        moveTo(warrior, freeLandTileAt(state, defenderArcher.getTile(), 2))
        fun economy() = listOf(defender.gold, defender.tech.techsResearched.size, defender.tech.currentTechnologyName(),
            city.cityConstructions.constructionQueue.toList(), city.cityConstructions.inProgressConstructions.toMap(),
            defender.policies.storedCulture, defender.units.getCivUnits().map { it.name }.sorted().toList())
        val before = economy()
        repeat(3) {
            skipAttackerTurn(state)
            FightStandIn.playTurn(state)
        }
        assertEquals(before.dropLast(1), economy().dropLast(1))
        assertTrue("no unit was upgraded", defender.units.getCivUnits().none { it.name == "Crossbowman" })
        assertEquals(PlayerType.Human, defender.playerType)
    }

    @Test
    fun absentPlayersArePlayedAtOnce() {
        val state = fight(attackers = listOf("a1", "a2"))
        FightStandIn.markAbsent(state, "a1")
        FightStandIn.markAbsent(state, "a2")
        val version = state.version
        FightStandIn.advance(state)
        assertEquals("d", state.currentPlayerId())
        assertEquals(version + 2, state.version)
    }

    @Test
    fun presentPlayerIsNotPlayed() {
        val state = fight(attackers = listOf("a1", "a2"))
        FightStandIn.markAbsent(state, "a2")
        val version = state.version
        FightStandIn.advance(state)
        assertEquals("a1", state.currentPlayerId())
        assertEquals(version, state.version)
        FightStandIn.markPresent(state, "a2")
        assertTrue(state.absentIds.isEmpty())
    }

    @Test
    fun absentAttackerHeadsForTheCapital() {
        val state = fight(attackers = listOf("a1"))
        val capital = state.game.tileMap[state.capitalLocation]
        val units = state.game.getCivilization("a1").units.getCivUnits().toList()
        val before = units.sumOf { it.getTile().aerialDistanceTo(capital) }
        FightStandIn.playTurn(state)
        assertTrue(units.sumOf { it.getTile().aerialDistanceTo(capital) } < before)
    }
}
