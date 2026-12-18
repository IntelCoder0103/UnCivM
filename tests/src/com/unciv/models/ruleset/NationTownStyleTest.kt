package com.unciv.models.ruleset

import com.unciv.json.json
import com.unciv.models.ruleset.nation.Nation
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Owner 2026-12-16: "can we have different cities per nation?" - picked one town look per region, 9 regions; every
 *  nation and city-state names its region as its style, so the tileset finds `City center-<style>-<era>` */
@RunWith(GdxTestRunner::class)
class NationTownStyleTest {
    private val styles = setOf("Northern Europe", "Mediterranean", "Middle East", "East Asia", "South Asia", "Africa",
        "Americas", "Steppe and Woodland", "Pacific")

    private fun nations(ruleset: String): List<Nation> {
        @Suppress("UNCHECKED_CAST")
        val all = json().fromJson(Array<Nation>::class.java, File("jsons/$ruleset/Nations.json").readText())
        return all.filter { it.name != "Spectator" && it.name != "Barbarians" }
    }

    @Test
    fun everyNationAndCityStateHasARegion() {
        for (ruleset in listOf("Civ V - Vanilla", "Civ V - Gods & Kings"))
            for (nation in nations(ruleset))
                assertTrue("$ruleset ${nation.name}: '${nation.style}'", nation.style in styles)
    }

    @Test
    fun theOwnersExamplesAreWhereTheyBelong() {
        val byName = nations("Civ V - Gods & Kings").associate { it.name to it.style }
        assertEquals("East Asia", byName["Japan"])
        assertEquals("Americas", byName["Aztecs"])
        assertEquals("Northern Europe", byName["England"])
        assertEquals("Middle East", byName["Arabia"])
        assertEquals("Mediterranean", byName["Genoa"])
        assertEquals("Africa", byName["Zanzibar"])
    }

    @Test
    fun bothRulesetsAgree() {
        val vanilla = nations("Civ V - Vanilla").associate { it.name to it.style }
        val gk = nations("Civ V - Gods & Kings").associate { it.name to it.style }
        for ((name, style) in vanilla) assertEquals(name, gk[name], style)
    }

    @Test
    fun aStyleNeverHoldsTheImageNameSeparator() {
        for (style in styles) assertTrue(style, !style.contains('-'))
    }
}
