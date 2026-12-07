package com.unciv.logic.online.fight

import com.unciv.logic.GameInfo
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.online.fight.FightTestKit.land
import com.unciv.logic.online.fight.FightTestKit.takeTown
import com.unciv.logic.online.fight.FightTestKit.unitIds
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class FightResultApplierTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    /** The real lands of a fight: the defender's and a1's, with a1's units moved out of its land into the fight */
    private class Fight(val state: FightState, val defenderLand: GameInfo, val attackerLand: GameInfo) {
        fun apply() = FightResultApplier.apply(state.result!!, defenderLand, mapOf("a1" to attackerLand))
    }

    private fun startFight(defenderLand: GameInfo = land("d"), sendUnits: (GameInfo) -> List<Int> = { unitIds(it, "a1") }): Fight {
        val attackerLand = land("a1", seed = 2L)
        val state = FightSetup.start(defenderLand, "d", FightSettings())
        val joined = FightSetup.join(state, attackerLand, "a1", sendUnits(attackerLand), 2, FightRole.Attacker)
        FightSetup.removeSentUnits(attackerLand, "a1", joined.entered)
        state.game.turns = 50
        return Fight(state, defenderLand, attackerLand)
    }

    /** Ends the fight at the round limit after the current turn */
    private fun endAtRoundLimit(state: FightState) {
        state.settings.rounds = state.round
        while (state.result == null) { FightTurns.beginTurn(state); FightTurns.endTurn(state) }
    }

    private fun capital(state: FightState) = state.game.tileMap[state.capitalLocation].getCity()!!

    @Test
    fun capitalTakenDefenderKeepsTown() {
        val fight = startFight()
        val before = fight.defenderLand.getCivilization("d").getCapital()!!
        val population = before.population.population
        val buildings = before.cityConstructions.getBuiltBuildings().map { it.name }.toSet()
        takeTown(fight.state, capital(fight.state))
        assertTrue(FightEnd.checkAfterOrder(fight.state)!!.capitalTaken)
        fight.apply()
        val after = fight.defenderLand.getCivilization("d").getCapital()!!
        assertEquals("d", after.civ.civID)
        assertEquals(population, after.population.population)
        assertEquals(buildings, after.cityConstructions.getBuiltBuildings().map { it.name }.toSet())
        assertEquals(100, after.health) // half of a starter town's 200
    }

    @Test
    fun otherTownReturnedAtHalfHealth() {
        val land = land("d")
        val civ = land.getCivilization("d")
        val capitalTile = civ.getCapital()!!.getCenterTile()
        val tile = land.tileMap.values.first { it.isLand && !it.isImpassible() && it.getContinent() == capitalTile.getContinent()
            && it.aerialDistanceTo(capitalTile) in 4..6 && it.getOwner() == null && it.getUnits().none() }
        val townId = civ.addCity(tile.position).id
        val fight = startFight(land)
        takeTown(fight.state, fight.state.game.getCities().first { it.id == townId })
        FightTurns.endTurn(fight.state)
        endAtRoundLimit(fight.state)
        fight.apply()
        val town = land.getCities().first { it.id == townId }
        assertEquals("d", town.civ.civID)
        assertEquals(100, town.health)
    }

    @Test
    fun applyKeepsAttackerLandChangesMadeDuringFight() {
        val fight = startFight()
        val civ = fight.attackerLand.getCivilization("a1")
        val goldAtStart = civ.gold
        val newUnit = civ.units.placeUnitNearTile(civ.getCapital()!!.location, "Warrior")!!
        civ.addGold(50)
        takeTown(fight.state, capital(fight.state))
        val result = FightEnd.checkAfterOrder(fight.state)!!
        fight.apply()
        assertTrue(civ.units.getCivUnits().any { it.id == newUnit.id })
        assertEquals(goldAtStart + 50 + result.players["a1"]!!.goldGained, civ.gold)
    }

    @Test
    fun survivorsComeHomeWithState() {
        val fight = startFight { land -> unitIds(land, "a1").take(2) }
        val veteran = fight.state.game.getCivilization("a1").units.getCivUnits().first()
        veteran.health = 40
        veteran.promotions.XP = 10
        veteran.instanceName = "Old Guard"
        endAtRoundLimit(fight.state)
        val healthAtEnd = veteran.health // units heal at the end of their turns, as offline
        assertTrue(healthAtEnd < 100)
        fight.apply()
        val civ = fight.attackerLand.getCivilization("a1")
        val home = civ.units.getCivUnits().first { it.instanceName == "Old Guard" }
        assertEquals(healthAtEnd, home.health)
        assertEquals(10, home.promotions.XP)
        assertEquals(1 + 2, civ.units.getCivUnits().count()) // one stayed home, two came back
    }

    @Test
    fun lostUnitsGoneForGood() {
        val fight = startFight()
        val lost = fight.state.game.getCivilization("d").units.getCivUnits().first { it.name == "Warrior" }
        lost.destroy()
        endAtRoundLimit(fight.state)
        fight.apply()
        val defender = fight.defenderLand.getCivilization("d")
        assertTrue(defender.units.getCivUnits().none { it.id == lost.id })
        assertEquals(2, defender.units.getCivUnits().count())
    }

    @Test
    fun defenderSurvivorsStandWhereTheyStoodInTheFight() {
        val fight = startFight()
        val archer = fight.state.game.getCivilization("d").units.getCivUnits().first { it.name == "Archer" }
        val tile = fight.state.game.tileMap.values.first { it.getOwner()?.civID == "d" && it.isLand && !it.isImpassible()
            && !it.isCityCenter() && it.getUnits().none() }
        archer.removeFromTile()
        archer.putInTile(tile)
        archer.health = 55
        endAtRoundLimit(fight.state)
        val healthAtEnd = archer.health
        assertTrue(healthAtEnd < 100)
        fight.apply()
        val home = fight.defenderLand.getCivilization("d").units.getCivUnits().first { it.id == archer.id }
        assertEquals(tile.position, home.getTile().position)
        assertEquals(healthAtEnd, home.health)
    }

    @Test
    fun defenderUnitMadeInTheFightGetsItsOwnId() {
        val fight = startFight()
        val warrior = fight.state.game.ruleset.units["Warrior"]!!
        val capitalLocation = fight.state.capitalLocation
        val fromFight = fight.state.game.getCivilization("d").units.placeUnitNearTile(capitalLocation, warrior)!!
        // the home land goes on making units during the fight, until it gives out the same ID
        val homeUnits = fight.defenderLand.getCivilization("d").units
        var madeAtHome = homeUnits.placeUnitNearTile(capitalLocation, warrior)!!
        while (madeAtHome.id < fromFight.id) { madeAtHome.destroy(); madeAtHome = homeUnits.placeUnitNearTile(capitalLocation, warrior)!! }
        assertEquals("precondition: both lands gave out the same ID", madeAtHome.id, fromFight.id)
        endAtRoundLimit(fight.state)
        fight.apply()
        val ids = fight.defenderLand.getCivilization("d").units.getCivUnits().map { it.id }.toList()
        assertEquals(ids.toSet().size, ids.size)
        assertEquals(5, ids.size) // 3 from the start, 1 made at home, 1 made in the fight
        assertTrue(fight.defenderLand.getCivilization("d").units.getCivUnits().any { it === madeAtHome })
    }

    @Test
    fun defenderUnitsKeepTheirOrders() {
        val land = land("d")
        val archer = land.getCivilization("d").units.getCivUnits().first { it.name == "Archer" }
        archer.fortify()
        val fight = startFight(land)
        endAtRoundLimit(fight.state)
        fight.apply()
        val home = fight.defenderLand.getCivilization("d").units.getCivUnits().first { it.id == archer.id }
        assertTrue(home.isFortified())
    }

    @Test
    fun defenderGoldChangeApplied() {
        val fight = startFight()
        val before = fight.defenderLand.getCivilization("d").gold
        fight.state.game.getCivilization("d").addGold(-20)
        endAtRoundLimit(fight.state)
        fight.apply()
        assertEquals(before - 20, fight.defenderLand.getCivilization("d").gold)
    }

    @Test
    fun aDeliveredTechIsLearned() {
        val land = land("v")
        val civ = land.getCivilization("v")
        FightResultApplier.deliver(civ, PlayerFightResult(techs = arrayListOf("Pottery", "Animal Husbandry", "No such tech")))
        assertTrue(civ.tech.isResearched("Pottery"))
        assertTrue(civ.tech.isResearched("Animal Husbandry"))
        // one notice for the gift (the engine may add its own, such as a resource revealed)
        assertEquals(1, civ.notifications.count { it.text.startsWith("Given to you") })
    }

    @Test
    fun goldAdded() {
        val fight = startFight()
        val civ = fight.attackerLand.getCivilization("a1")
        val before = civ.gold
        takeTown(fight.state, capital(fight.state))
        val gained = FightEnd.checkAfterOrder(fight.state)!!.players["a1"]!!.goldGained
        assertTrue(gained > 0)
        fight.apply()
        assertEquals(before + gained, civ.gold)
    }

    @Test
    fun pillageKept() {
        val fight = startFight()
        val copyTile = fight.state.game.tileMap.values.first { it.getOwner()?.civID == "d" && !it.isCityCenter() && it.isLand }
        copyTile.improvement = "Farm"
        copyTile.improvementIsPillaged = true
        fight.defenderLand.tileMap[copyTile.position].improvement = "Farm"
        endAtRoundLimit(fight.state)
        fight.apply()
        assertTrue(fight.defenderLand.tileMap[copyTile.position].improvementIsPillaged)
        assertFalse(fight.defenderLand.tileMap[copyTile.position].roadIsPillaged)
    }

    @Test
    fun landsStillLoad() {
        val fight = startFight()
        takeTown(fight.state, capital(fight.state))
        FightEnd.checkAfterOrder(fight.state)
        fight.apply()
        for ((id, land) in listOf("d" to fight.defenderLand, "a1" to fight.attackerLand)) {
            val loaded = UncivFiles.gameInfoFromString(UncivFiles.gameInfoToString(land, forceZip = true))
            assertEquals(land.getCivilization(id).units.getCivUnits().count(), loaded.getCivilization(id).units.getCivUnits().count())
            assertEquals(land.getCivilization(id).gold, loaded.getCivilization(id).gold)
        }
    }

    @Test
    fun resultAppliedAfterTheFightWasSaved() {
        // the result travels in the fight's save before it is applied
        val fight = startFight { land -> unitIds(land, "a1").take(2) }
        endAtRoundLimit(fight.state)
        val loaded = FightState.fromSaveString(fight.state.toSaveString())
        FightResultApplier.apply(loaded.result!!, fight.defenderLand, mapOf("a1" to fight.attackerLand))
        assertEquals(3, fight.attackerLand.getCivilization("a1").units.getCivUnits().count())
        assertEquals(3, fight.defenderLand.getCivilization("d").units.getCivUnits().count())
    }
}
