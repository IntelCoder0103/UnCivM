package com.unciv.logic.online

import com.unciv.logic.GameInfo
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.logic.online.fight.StarterLand
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class NationChangeTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    /** [game] as the next opening of its save sees it */
    private fun reloaded(game: GameInfo) = UncivFiles.gameInfoFromString(OnlineLands.save(game))

    private fun land(nation: String) = StarterLand.create(nation, "p1", 3L).also { StarterLand.foundCapital(it, "p1") }

    private fun unitNames(game: GameInfo, id: String = "p1") = game.getCivilization(id).units.getCivUnits().map { it.name }.toList()

    @Test
    fun theCivBecomesTheNewNation() {
        val game = land("Greece")
        NationChange.convert(game, game.getCivilization("p1"), "Egypt")
        val civ = reloaded(game).getCivilization("p1")
        assertEquals("Egypt", civ.civName)
        assertEquals("Egypt", civ.nation.name)
    }

    @Test
    fun aSpecialUnitBecomesThePlainOneAndKeepsWhatItEarned() {
        val game = land("Greece")
        val civ = game.getCivilization("p1")
        val hoplite = civ.units.placeUnitNearTile(civ.getCapital()!!.location, "Hoplite")!!
        hoplite.health = 60
        hoplite.promotions.XP = 12
        hoplite.promotions.addPromotion("Shock I", isFree = true)
        val id = hoplite.id
        NationChange.convert(game, civ, "Egypt")
        val unit = reloaded(game).getCivilization("p1").units.getCivUnits().first { it.id == id }
        assertEquals("Spearman", unit.name)
        assertEquals(60, unit.health)
        assertEquals(12, unit.promotions.XP)
        assertTrue("Shock I" in unit.promotions.promotions)
    }

    @Test
    fun aSpecialUnitWithoutANewVersionBecomesPlainAndPlainUnitsStayPlain() {
        val game = land("Egypt")
        val civ = game.getCivilization("p1")
        civ.units.placeUnitNearTile(civ.getCapital()!!.location, "War Chariot")!!
        NationChange.convert(game, civ, "Greece")
        val greek = reloaded(game)
        assertTrue("Chariot Archer" in unitNames(greek))
        NationChange.convert(greek, greek.getCivilization("p1"), "Egypt")
        val names = unitNames(reloaded(greek))
        assertTrue("Chariot Archer" in names)
        assertTrue("War Chariot" !in names)
    }

    @Test
    fun specialBuildingsTurnIntoTheNewNationsInBuiltQueueAndProgress() {
        val game = land("Egypt")
        val city = game.getCivilization("p1").getCapital()!!
        city.cityConstructions.builtBuildings.add("Burial Tomb")
        city.cityConstructions.editQueue { clear(); add("War Chariot"); add("Monument") }
        city.cityConstructions.inProgressConstructions["War Chariot"] = 20
        NationChange.convert(game, game.getCivilization("p1"), "Songhai")
        val constructions = reloaded(game).getCivilization("p1").getCapital()!!.cityConstructions
        assertTrue("Mudbrick Hall" in constructions.builtBuildings)
        assertTrue("Burial Tomb" !in constructions.builtBuildings)
        assertEquals(listOf("Chariot Archer", "Monument"), constructions.constructionQueue)
        assertEquals(20, constructions.inProgressConstructions["Chariot Archer"])
        assertNull(constructions.inProgressConstructions["War Chariot"])
    }

    @Test
    fun plainBuildingsBecomeTheNewNationsVersionToo() {
        val game = land("Greece")
        val city = game.getCivilization("p1").getCapital()!!
        city.cityConstructions.builtBuildings.add("Library")
        city.cityConstructions.editQueue { clear(); add("Library") }
        NationChange.convert(game, game.getCivilization("p1"), "China")
        val constructions = reloaded(game).getCivilization("p1").getCapital()!!.cityConstructions
        assertTrue("Paper Maker" in constructions.builtBuildings)
        assertTrue("Library" !in constructions.builtBuildings)
        assertEquals(listOf("Paper Maker"), constructions.constructionQueue)
    }

    @Test
    fun twoProgressesBecomingOneKeepTheLarger() {
        val game = land("Egypt")
        val progress = game.getCivilization("p1").getCapital()!!.cityConstructions.inProgressConstructions
        progress["War Chariot"] = 20
        progress["Chariot Archer"] = 5
        NationChange.convert(game, game.getCivilization("p1"), "Greece")
        assertEquals(20, reloaded(game).getCivilization("p1").getCapital()!!.cityConstructions.inProgressConstructions["Chariot Archer"])
    }

    @Test
    fun aDeliveryArrivingAfterTheChangeFitsTheNewNation() {
        // the land is Egypt already; a Hoplite from a fight it fought as Greece comes home
        val home = StarterLand.create("Egypt", "1", 3L).also { StarterLand.foundCapital(it, "1") }
        val greek = StarterLand.create("Greece", "2", 4L).also { StarterLand.foundCapital(it, "2") }
        val greekCiv = greek.getCivilization("2")
        val hoplite = greekCiv.units.placeUnitNearTile(greekCiv.getCapital()!!.location, "Hoplite")!!
        val result = com.unciv.logic.online.fight.PlayerFightResult().apply { survivors.add(hoplite.clone()) }
        val land = Land(1L, OnlineLands.save(home), 1, nation = "Egypt", deliveries = listOf(Delivery(5L, 9L, OnlineLands.writeResult(result))))
        val names = unitNames(OnlineLands.open(land), "1")
        assertTrue(names.toString(), "Spearman" in names && "Hoplite" !in names)
    }

    @Test
    fun anUnreadableLandWantsNoConversion() {
        assertEquals(false, OnlineLands.changedNation(Land(1L, "not a save", 1, nation = "Egypt")))
    }

    @Test
    fun specialImprovementsOfTheOldNationAreRemoved() {
        val game = land("Inca")
        val tile = game.getCivilization("p1").getCapital()!!.getCenterTile().neighbors.first { it.isLand }
        tile.setImprovement("Terrace farm")
        NationChange.convert(game, game.getCivilization("p1"), "Greece")
        assertNull(reloaded(game).tileMap[tile.position].improvement)
    }

    @Test
    fun openConvertsALandOfAnotherNationOnly() {
        val save = OnlineLands.save(StarterLand.create("Greece", "1", 3L))
        fun opened(nation: String?) = OnlineLands.open(Land(1L, save, 1, nation = nation)).getCivilization("1").civName
        assertEquals("Egypt", opened("Egypt"))
        assertEquals("Greece", opened("Greece"))
        assertEquals("Greece", opened(null))
    }
}
