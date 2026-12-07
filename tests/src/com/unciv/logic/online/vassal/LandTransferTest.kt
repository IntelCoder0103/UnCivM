package com.unciv.logic.online.vassal

import com.unciv.logic.GameInfo
import com.unciv.logic.online.fight.FightResultApplier
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.logic.online.fight.PlayerFightResult
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class LandTransferTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    /** Ana's land ("1"): her town with 3 people, a Monument and half health; Writing; 80 gold; a Worker besides her army */
    private fun anasLand(): GameInfo {
        val land = FightTestKit.land("1")
        val civ = land.getCivilization("1")
        val town = civ.cities.first()
        town.population.setPopulation(3)
        town.cityConstructions.addBuilding("Monument")
        town.health = town.health / 2
        civ.tech.addTechnology("Pottery", false)
        civ.tech.addTechnology("Writing", false)
        civ.addGold(80 - civ.gold)
        civ.units.placeUnitNearTile(town.location, "Worker")
        return land
    }

    @Test
    fun takenLandHoldsTheTownsAsTheyWere() {
        val land = anasLand()
        val health = land.getCivilization("1").cities.first().health
        val taken = LandTransfer.takenLand(land, "1", "99", "Greece")
        assertNull(taken.civilizations.firstOrNull { it.civID == "1" })
        val civ = taken.getCivilization("99")
        assertEquals("Greece", civ.civName)
        val town = civ.cities.single()
        assertEquals(3, town.population.population)
        assertTrue(town.cityConstructions.isBuilt("Monument"))
        assertEquals(health, town.health)
        assertNotNull(civ.getCapital())
        assertTrue(civ.tech.isResearched("Writing"))
        assertEquals(80, civ.gold)
        assertEquals("99", taken.currentPlayer)
    }

    @Test
    fun takenLandKeepsWorkersAndDropsArmies() {
        val taken = LandTransfer.takenLand(anasLand(), "1", "99", "Greece")
        val units = taken.getCivilization("99").units.getCivUnits().toList()
        assertEquals(listOf("Worker"), units.map { it.name })
        assertTrue(taken.tileMap.values.flatMap { it.getUnits() }.all { it.civ.civID == "99" })
    }

    @Test
    fun aTakenLandWithNoUnitsIsNotDefeated() {
        val land = FightTestKit.land("1")
        for (unit in land.getCivilization("1").units.getCivUnits().filter { !it.isMilitary() }.toList()) unit.destroy()
        val taken = LandTransfer.takenLand(land, "1", "99", "Greece")
        val civ = taken.getCivilization("99")
        assertEquals(0, civ.units.getCivUnits().count())
        assertFalse(civ.isDefeated())
    }

    @Test
    fun takenLandPlaysATurn() {
        val taken = LandTransfer.takenLand(anasLand(), "1", "99", "Greece")
        taken.nextTurn()
        val civ = taken.getCivilization("99")
        assertFalse(civ.isDefeated())
        assertEquals(1, taken.turns)
    }

    /** Ana with a second town, a wounded Warrior, a promoted Archer and a Great General */
    private fun anaWithTwoTowns(): GameInfo {
        val land = anasLand()
        val civ = land.getCivilization("1")
        val home = civ.cities.first().location
        val far = land.tileMap.values.filter { it.isLand && !it.isImpassible() && it.aerialDistanceTo(land.tileMap[home]) == 4 && it.getUnits().none() }.first()
        civ.addCity(far.position)
        civ.units.getCivUnits().first { it.name == "Warrior" }.health = 50
        civ.units.getCivUnits().first { it.name == "Archer" }.promotions.addPromotion("Accuracy I", isFree = true)
        civ.units.placeUnitNearTile(home, "Great General")
        return land
    }

    @Test
    fun restartPackageCountsTownsAndArmies() {
        val pack = LandTransfer.restartPackage(anaWithTwoTowns(), "1")
        assertEquals(2, pack.settlers)
        assertEquals(listOf("Archer", "Great General", "Warrior", "Warrior"), pack.units.map { it.name }.sorted())
        assertTrue("Writing" in pack.techs)
    }

    @Test
    fun restartLandHasNoTownButSettlersAndUnits() {
        val pack = LandTransfer.restartPackage(anaWithTwoTowns(), "1")
        val land = LandTransfer.restartLand("Rome", "1", 77L, pack)
        val civ = land.getCivilization("1")
        assertEquals(0, civ.cities.size)
        val units = civ.units.getCivUnits().toList()
        assertEquals(2, units.count { it.name == "Settler" })
        assertEquals(listOf("Archer", "Great General", "Warrior", "Warrior"), units.filter { it.name != "Settler" }.map { it.name }.sorted())
        assertTrue(units.any { it.name == "Warrior" && it.health == 50 })
        assertTrue(units.first { it.name == "Archer" }.promotions.promotions.contains("Accuracy I"))
        assertTrue(civ.tech.isResearched("Writing"))
        assertFalse(civ.isDefeated())
        land.nextTurn()
        assertFalse(land.getCivilization("1").isDefeated())
    }

    @Test
    fun aRestartLandTakesSurvivorsComingHome() {
        val land = LandTransfer.restartLand("Rome", "1", 77L, LandTransfer.restartPackage(anaWithTwoTowns(), "1"))
        val civ = land.getCivilization("1")
        val before = civ.units.getCivUnits().count()
        val survivor = FightTestKit.land("8", seed = 2L).getCivilization("8").units.getCivUnits().first { it.name == "Warrior" }
        FightResultApplier.deliver(civ, PlayerFightResult().apply { survivors.add(survivor.clone()) })
        assertEquals(before + 1, civ.units.getCivUnits().count())
    }
}
