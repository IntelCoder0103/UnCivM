package com.unciv.logic.online.fight

import com.unciv.logic.online.fight.FightTestKit.fight
import com.unciv.logic.online.fight.FightTestKit.land
import com.unciv.logic.online.fight.FightTestKit.unitIds
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.unciv.logic.civilization.NotificationCategory
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class FightSetupTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private fun start() = FightSetup.start(land("d"), "d", FightSettings())

    @Test
    fun attackerEntersFromItsSide() {
        val state = start()
        val home = land("a1", seed = 2L)
        val result = FightSetup.join(state, home, "a1", unitIds(home, "a1"), 2, FightRole.Attacker)
        assertEquals(unitIds(home, "a1").sorted(), result.entered.sorted())
        val target = FightSetup.entryTarget(state, 2)
        val units = state.game.getCivilization("a1").units.getCivUnits().toList()
        assertEquals(3, units.size)
        assertTrue(units.all { it.getTile().aerialDistanceTo(target) <= 3 })
        assertTrue(state.game.getCivilization("a1").isAtWarWith(state.game.getCivilization("d")))
    }

    /** [land]'s defender gets more towns on the capital's island, each at least 8 tiles from the capital and each other */
    private fun withTowns(land: com.unciv.logic.GameInfo, count: Int): List<com.unciv.logic.map.HexCoord> {
        val civ = land.getCivilization("d")
        val capital = civ.getCapital()!!.getCenterTile()
        val placed = mutableListOf(capital)
        for (tile in land.tileMap.values.sortedBy { it.position.x * 1000 + it.position.y }) {
            if (placed.size > count) break
            if (tile.isLand && !tile.isImpassible() && tile.getContinent() == capital.getContinent() && tile.getOwner() == null
                && placed.all { it.aerialDistanceTo(tile) >= 8 }) {
                civ.addCity(tile.position)
                placed += tile
            }
        }
        assertEquals("precondition: room for the towns", count + 1, placed.size)
        return placed.drop(1).map { it.position }
    }

    @Test
    fun attackersArriveSixTilesFromARandomTownNotTheCapital() {
        val land = land("d")
        val towns = withTowns(land, 2)
        val picked = (1..20).map { FightSetup.start(land, "d", FightSettings(), kotlin.random.Random(it)).entryTown }.toSet()
        // never the capital, and every other town can come up
        assertEquals(towns.toSet(), picked)
        val state = FightSetup.start(land, "d", FightSettings(), kotlin.random.Random(1))
        val town = state.game.tileMap[state.entryTown!!]
        for (side in listOf(2, 4, 6, 8, 10, 12)) {
            val distance = FightSetup.entryTarget(state, side).aerialDistanceTo(town)
            assertTrue("side $side: $distance tiles", distance in 4..6)
        }
    }

    @Test
    fun aLandWithOnlyItsCapitalIsEnteredNearTheCapital() {
        val state = start()
        assertEquals(state.capitalLocation, state.entryTown)
        assertTrue(FightSetup.entryTarget(state, 2).aerialDistanceTo(state.game.tileMap[state.capitalLocation]) <= 6)
    }

    @Test
    fun theEntryDistanceIsTheFightsSetting() {
        val land = land("d")
        withTowns(land, 1)
        val state = FightSetup.start(land, "d", FightSettings(entryDistance = 3), kotlin.random.Random(1))
        val town = state.game.tileMap[state.entryTown!!]
        assertTrue((2..12 step 2).all { FightSetup.entryTarget(state, it).aerialDistanceTo(town) <= 3 })
    }

    @Test
    fun aLaterAttackerArrivesNearTheSameTown() {
        val land = land("d")
        withTowns(land, 2)
        val state = FightSetup.start(land, "d", FightSettings(), kotlin.random.Random(1))
        FightSetup.join(state, land("a1", seed = 2L), "a1", unitIds(land("a1", seed = 2L), "a1"), 2, FightRole.Attacker)
        val loaded = FightState.fromSaveString(state.toSaveString())
        assertEquals(state.entryTown, loaded.entryTown)
        val home = land("a2", seed = 3L)
        FightSetup.join(loaded, home, "a2", unitIds(home, "a2"), 8, FightRole.Attacker)
        val town = loaded.game.tileMap[loaded.entryTown!!]
        assertTrue(loaded.game.getCivilization("a2").units.getCivUnits().all { it.getTile().aerialDistanceTo(town) <= 6 + 3 })
    }

    @Test
    fun aFightStartedBeforeTownEntriesStillUsesTheFarEdge() {
        val state = start()
        val far = FightSetup.entryTarget(state, 2)
        state.entryTown = null
        val old = FightSetup.entryTarget(state, 2)
        assertTrue(old.aerialDistanceTo(state.game.tileMap[state.capitalLocation]) >= far.aerialDistanceTo(state.game.tileMap[state.capitalLocation]))
    }

    @Test
    fun joinBringsNoHomeNotifications() {
        val state = start()
        val home = land("a1", seed = 2L)
        home.getCivilization("a1").addNotification("Gained +48 Gold from the ruins", NotificationCategory.General)
        FightSetup.join(state, home, "a1", unitIds(home, "a1"), 2, FightRole.Attacker)
        assertEquals(0, state.game.getCivilization("a1").notifications.size)
    }

    @Test
    fun ruinsClearedInTheCopy() {
        val land = land("d")
        val ruins = land.ruleset.tileImprovements.values.first { it.isAncientRuinsEquivalent() }.name
        val tile = land.tileMap.values.first { it.isLand && !it.isImpassible() && it.getOwner() == null && it.getUnits().none() }
        tile.setImprovement(ruins)
        assertEquals("precondition: a ruin in the land", ruins, tile.improvement)
        val state = FightSetup.start(land, "d", FightSettings())
        assertEquals(null, state.game.tileMap[tile.position].improvement)
        assertEquals(ruins, tile.improvement)
    }

    @Test
    fun naturalWonderPaysNothingInAFight() {
        val land = land("d")
        val defender = land.getCivilization("d")
        val tile = land.tileMap.values.first { it.isLand && !it.isImpassible() && it.getOwner() == null && it.getUnits().none()
            && it.neighbors.none { n -> n.isVisible(defender) } && !it.isVisible(defender) }
        // a wonder the defender never saw: the first civ to see it gets 500 gold
        tile.removeTerrainFeatures()
        tile.naturalWonder = "El Dorado"
        tile.setTerrainTransients()
        val state = FightSetup.start(land, "d", FightSettings())
        assertTrue("precondition: unseen by the defender", "El Dorado" !in state.game.getCivilization("d").naturalWonders)
        val home = land("a1", seed = 2L)
        val goldAtHome = home.getCivilization("a1").gold
        FightSetup.join(state, home, "a1", unitIds(home, "a1"), 2, FightRole.Attacker)
        val civ = state.game.getCivilization("a1")
        val warrior = civ.units.getCivUnits().first()
        warrior.removeFromTile()
        warrior.putInTile(state.game.tileMap[tile.position].neighbors.first { it.isLand && !it.isImpassible() && it.getUnits().none() })
        civ.cache.updateViewableTiles()
        assertTrue("precondition: the wonder is in sight", state.game.tileMap[tile.position].isVisible(civ))
        assertEquals(goldAtHome, civ.gold)
    }

    @Test
    fun horsemanKeepsItsHomeHorses() {
        val home = land("a1", seed = 2L)
        val civ = home.getCivilization("a1")
        val capital = civ.getCapital()!!
        val pasture = capital.getTiles().first { !it.isCityCenter() && it.isLand && !it.isImpassible() && it.tileResource == null }
        pasture.baseTerrain = "Grassland"
        pasture.removeTerrainFeatures()
        pasture.setTileResource("Horses")
        pasture.resourceAmount = 2
        pasture.setImprovement("Pasture")
        civ.tech.addTechnology("Animal Husbandry", false)
        val horseman = civ.units.placeUnitNearTile(capital.location, home.ruleset.units["Horseman"]!!)!!
        civ.cache.updateCivResources()
        assertEquals("precondition: 2 Horses at home, 1 used", 1, civ.getCivResourcesByName()["Horses"])
        val state = start()
        FightSetup.join(state, home, "a1", listOf(horseman.id), 2, FightRole.Attacker)
        assertEquals(1, state.game.getCivilization("a1").getCivResourcesByName()["Horses"])
        val loaded = FightState.fromSaveString(state.toSaveString())
        assertEquals(1, loaded.game.getCivilization("a1").getCivResourcesByName()["Horses"])
    }

    @Test
    fun sameNationTwoPlayers() {
        val state = fight(attackers = listOf("a1", "a2"))
        val ids = state.game.civilizations.filter { it.isMajorCiv }.map { it.civID }
        assertEquals(listOf("a1", "a2", "d"), ids.sorted())
        assertTrue(state.game.civilizations.filter { it.isMajorCiv }.all { it.nation.name == "Rome" })
        val a1 = state.game.getCivilization("a1")
        assertFalse(a1.isAtWarWith(state.game.getCivilization("a2")))
        for (id in listOf("a1", "a2"))
            assertTrue(state.game.getCivilization(id).units.getCivUnits().all { it.owner == id && it.civ.civID == id })
    }

    @Test
    fun unitStateCarriesOver() {
        val state = start()
        val home = land("a1", seed = 2L)
        val warrior = home.getCivilization("a1").units.getCivUnits().first { it.name == "Warrior" }
        warrior.health = 63
        warrior.promotions.XP = 17
        warrior.promotions.addPromotion("Shock I", isFree = true)
        warrior.instanceName = "Old Guard"
        FightSetup.join(state, home, "a1", listOf(warrior.id), 2, FightRole.Attacker)
        val arrived = state.game.getCivilization("a1").units.getCivUnits().single()
        assertEquals(63, arrived.health)
        assertEquals(17, arrived.promotions.XP)
        assertTrue(arrived.promotions.promotions.contains("Shock I"))
        assertEquals("Old Guard", arrived.instanceName)
    }

    @Test
    fun civiliansStayHome() {
        val state = start()
        val home = land("a1", seed = 2L)
        val civ = home.getCivilization("a1")
        val worker = civ.units.placeUnitNearTile(civ.cities.first().location, "Worker")!!
        val result = FightSetup.join(state, home, "a1", listOf(worker.id), 2, FightRole.Attacker)
        assertEquals(listOf(worker.id), result.stayedHome)
        assertTrue(result.entered.isEmpty())
    }

    @Test
    fun noRoomStaysHome() {
        val state = start()
        val target = FightSetup.entryTarget(state, 2)
        // every tile a unit could stand on near the entry point is taken by a defender unit
        val defender = state.game.getCivilization("d")
        for (tile in state.game.tileMap.values.filter { it.aerialDistanceTo(target) <= 3 }) {
            if (tile.isLand && !tile.isImpassible() && !tile.isCityCenter() && tile.militaryUnit == null) {
                val unit = defender.units.placeUnitNearTile(tile.position, "Warrior")!!
                assertEquals(tile, unit.getTile())
            }
        }
        val home = land("a1", seed = 2L)
        val result = FightSetup.join(state, home, "a1", unitIds(home, "a1"), 2, FightRole.Attacker)
        assertTrue(result.entered.isEmpty())
        assertEquals(unitIds(home, "a1").sorted(), result.stayedHome.sorted())
    }

    @Test
    fun seventhPlayerRefused() {
        val state = fight(attackers = listOf("a1", "a2", "a3", "a4"), helpers = listOf("h1", "h2"))
        val home = land("a7", seed = 9L)
        val refused = runCatching { FightSetup.join(state, home, "a7", unitIds(home, "a7"), 2, FightRole.Attacker) }
        assertTrue(refused.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun samePlayerCannotJoinTwice() {
        val state = fight(attackers = listOf("a1"))
        val home = land("a1", seed = 2L)
        val refused = runCatching { FightSetup.join(state, home, "a1", emptyList(), 4, FightRole.Helper) }
        assertTrue(refused.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun attackerWithoutCityNotDefeated() {
        val state = fight(attackers = listOf("a1"), helpers = listOf("h1"))
        assertFalse(state.game.getCivilization("a1").isDefeated())
        assertFalse(state.game.getCivilization("h1").isDefeated())
    }

    @Test
    fun helperEntersAndPassesDefenderLand() {
        val state = fight(attackers = emptyList(), helpers = listOf("h1"))
        val game = state.game
        val defender = game.getCivilization("d")
        val warrior = game.getCivilization("h1").units.getCivUnits().first()
        val (owned, next) = defenderTileWithFreeNeighbour(state)
        warrior.removeFromTile()
        warrior.putInTile(next)
        warrior.currentMovement = 2f
        assertTrue(warrior.movement.canMoveTo(owned))
        assertFalse(game.getCivilization("h1").isAtWarWith(defender))
    }

    @Test
    fun helperOnDefenderLandStaysAfterSaveAndLoad() {
        // open borders are not saved; the engine rebuilds them from agreements and moves units out when they close
        val state = fight(attackers = emptyList(), helpers = listOf("h1"))
        val warrior = state.game.getCivilization("h1").units.getCivUnits().first()
        val (owned, _) = defenderTileWithFreeNeighbour(state)
        warrior.removeFromTile()
        warrior.putInTile(owned)
        val loaded = FightState.fromSaveString(state.toSaveString())
        val again = loaded.game.getCivilization("h1").units.getCivUnits().first { it.id == warrior.id }
        assertEquals(owned.position, again.getTile().position)
        assertTrue(loaded.game.getCivilization("h1").getDiplomacyManager("d")!!.hasOpenBorders)
    }

    @Test
    fun helperAtWarWithAttackers() {
        val state = fight(attackers = listOf("a1"), helpers = listOf("h1"))
        val game = state.game
        assertTrue(game.getCivilization("h1").isAtWarWith(game.getCivilization("a1")))
        assertFalse(game.getCivilization("h1").isAtWarWith(game.getCivilization("d")))
        assertTrue(game.getCivilization("a1").isAtWarWith(game.getCivilization("d")))
    }

    @Test
    fun capitalStoredAtStart() {
        val land = land("d")
        val state = FightSetup.start(land, "d", FightSettings())
        assertEquals(land.getCivilization("d").getCapital()!!.location, state.capitalLocation)
        assertEquals(land.turns, state.game.turns)
        assertEquals(land.getCivilization("d").gold, state.goldAtEntry["d"])
    }

    @Test
    fun removeSentUnitsLeavesOthers() {
        val state = start()
        val home = land("a1", seed = 2L)
        val all = unitIds(home, "a1")
        val result = FightSetup.join(state, home, "a1", all.take(2), 2, FightRole.Attacker)
        FightSetup.removeSentUnits(home, "a1", result.entered)
        assertEquals(all.drop(2), unitIds(home, "a1"))
    }

    @Test
    fun joiningAfterTheFirstTurnWaitsForTheNextRound() {
        val state = start()
        state.version = 1
        val home = land("a1", seed = 2L)
        FightSetup.join(state, home, "a1", unitIds(home, "a1"), 2, FightRole.Attacker)
        assertEquals(FightRole.Attacker, state.pendingJoins["a1"])
        assertTrue(state.attackerIds.isEmpty())
        assertTrue(state.game.getCivilization("a1").isAtWarWith(state.game.getCivilization("d")))
    }

    private fun defenderTileWithFreeNeighbour(state: FightState) =
        state.game.tileMap.values.asSequence()
            .filter { it.getOwner()?.civID == "d" && !it.isCityCenter() && it.isLand && !it.isImpassible() && it.getUnits().none() }
            .mapNotNull { owned ->
                owned.neighbors.firstOrNull { it.isLand && !it.isImpassible() && it.getUnits().none() && !it.isCityCenter() }
                    ?.let { owned to it }
            }.first()
}
