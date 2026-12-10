package com.unciv.logic.online.fight

import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.map.MapSize
import com.unciv.models.metadata.BaseRuleset
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class StarterLandTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    @Test
    fun createGivesASettlerAndThreeUnitsButNoCity() {
        val land = StarterLand.create("Rome", "p1", 1L)
        val majors = land.civilizations.filter { it.isMajorCiv }
        assertEquals(1, majors.size)
        val civ = majors.first()
        assertEquals("p1", civ.civID)
        assertEquals("Rome", civ.nation.name)
        assertEquals(0, civ.cities.size)
        val units = civ.units.getCivUnits().toList()
        assertEquals(listOf("Archer", "Settler", "Warrior", "Warrior"), units.map { it.name }.sorted())
        assertTrue(units.all { it.owner == "p1" })
        assertTrue(civ.popupAlerts.isEmpty())
    }

    @Test
    fun foundCapitalBuildsTheCityWhereTheSettlerStood() {
        val land = StarterLand.create("Rome", "p1", 1L)
        val settlerAt = land.getCivilization("p1").units.getCivUnits().first { it.name == "Settler" }.getTile().position
        StarterLand.foundCapital(land, "p1")
        val civ = land.getCivilization("p1")
        assertEquals(settlerAt, civ.getCapital()!!.location)
        assertEquals(listOf("Archer", "Warrior", "Warrior"), civ.units.getCivUnits().map { it.name }.sorted().toList())
    }

    @Test
    fun landSurvivesSaveAndLoad() {
        val land = StarterLand.create("Rome", "p1", 1L)
        val loaded = UncivFiles.gameInfoFromString(UncivFiles.gameInfoToString(land, forceZip = true))
        val before = land.getCivilization("p1")
        val after = loaded.getCivilization("p1")
        assertEquals(before.units.getCivUnits().map { it.name }.sorted().toList(), after.units.getCivUnits().map { it.name }.sorted().toList())
        assertEquals(before.gold, after.gold)
    }

    @Test
    fun usesVanillaSmallMap() {
        val land = StarterLand.create("Rome", "p1", 1L)
        assertEquals(BaseRuleset.Civ_V_Vanilla.fullName, land.gameParameters.baseRuleset)
        assertEquals(MapSize.Small.name, land.tileMap.mapParameters.mapSize.name)
        assertTrue(land.civilizations.none { it.isCityState })
        assertFalse(land.isReligionEnabled())
    }

    @Test
    fun sameSeedSameMap() {
        val one = StarterLand.create("Rome", "p1", 7L)
        val two = StarterLand.create("Rome", "p1", 7L)
        assertEquals(one.tileMap.values.map { it.position to it.allTerrains.map { t -> t.name }.toList() },
            two.tileMap.values.map { it.position to it.allTerrains.map { t -> t.name }.toList() })
    }

    @Test
    fun nationNameIsNoLongerUsedAsAnId() {
        // the civ ID is renamed from the nation name to the player's ID: no ID field may keep the nation name
        val land = StarterLand.create("Rome", "p1", 1L)
        val tree = JsonReader().parse(UncivFiles.gameInfoToString(land, forceZip = false))
        val found = HashSet<String>()
        fun walk(v: JsonValue) {
            if (v.name == "Rome") found += "key under ${v.parent?.name}"
            if (v.isString && v.asString() == "Rome") found += "${v.parent?.name}.${v.name}"
            var child = v.child
            while (child != null) { walk(child); child = child.next }
        }
        walk(tree)
        val allowed = setOf("civName", "name", "chosenCiv") // nation names, the city's name, the nation picked in the game settings
        assertEquals(emptyList<String>(), found.filter { it.substringAfterLast('.') !in allowed })
    }
}
