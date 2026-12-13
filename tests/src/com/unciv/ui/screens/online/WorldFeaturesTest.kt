package com.unciv.ui.screens.online

import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.WorldTerrain
import com.unciv.logic.online.WorldTerrain.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-11 "it looks very repeating.. can we use better more dynamic background like you generated for
 *  mock-up before?": Codex's peaks, forests, hills and dunes scattered over the land by what grows there */
class WorldFeaturesTest {
    private fun only(vararg kinds: Pair<Kind, Float>) = FloatArray(Kind.entries.size).also { s -> kinds.forEach { s[it.first.ordinal] = it.second } }
    private val rolls = (0 until 100).map { it / 100f }

    private fun picks(shares: FloatArray) = rolls.flatMap { roll -> rolls.map { WorldFeatures.pick(shares, roll, it) } }

    @Test
    fun theSeaAndBeachesStayClear() {
        for (kind in listOf(Kind.DeepSea, Kind.Shallows, Kind.Beach))
            assertTrue(kind.name, picks(only(kind to 1f)).all { it == null })
    }

    @Test
    fun forestsAreNearlyAllTrees() {
        val picked = picks(only(Kind.Forest to 1f))
        assertTrue(picked.count { it != null } > picked.size * 0.8)
        assertEquals(setOf("Woods", "Pines", "Grove"), picked.filterNotNull().toSet())
    }

    @Test
    fun snowyLandHasSnowyPinesAndPeaks() {
        assertEquals(setOf("SnowPines"), picks(only(Kind.Snow to 1f)).filterNotNull().toSet())
        assertEquals(setOf("SnowPeaks"), picks(only(Kind.Mountains to 0.6f, Kind.Snow to 0.4f)).filterNotNull().toSet())
        assertEquals(setOf("Peaks", "Crags"), picks(only(Kind.Mountains to 1f)).filterNotNull().toSet())
    }

    @Test
    fun desertHasDunesMesasAndOases() {
        assertEquals(setOf("Dunes", "Mesa", "Oasis"), picks(only(Kind.Desert to 1f)).filterNotNull().toSet())
    }

    @Test
    fun grasslandIsMostlyOpen() {
        val picked = picks(only(Kind.Grass to 1f))
        assertTrue(picked.count { it != null } < picked.size / 2)
        assertEquals(setOf("Hills", "Grove", "Rocks"), picked.filterNotNull().toSet())
    }

    @Test
    fun eachHexKeepsItsFeatureAndHexesDiffer() {
        val world = WorldTerrain((0 until 40).map { HexCoord(it % 7, it / 7) })
        val hexes = (-15..15).flatMap { x -> (-15..15).map { HexCoord(x, it) } }
        val first = hexes.map { WorldFeatures.at(world, it) }
        assertEquals(first, hexes.map { WorldFeatures.at(world, it) })
        assertTrue("kinds ${first.filterNotNull().toSet()}", first.filterNotNull().toSet().size >= 4)
        val land = hexes.count { !world.isWater(it) }
        // like the mock-up: most of the land has something on it
        assertTrue("count ${first.count { it != null }} of $land", first.count { it != null } > land * 0.4)
        val rolls = hexes.map { WorldFeatures.roll(it.x, it.y, 1) }
        assertTrue(rolls.all { it >= 0f && it < 1f })
        assertTrue("low ${rolls.count { it < 0.5f }}", rolls.count { it < 0.5f } in hexes.size * 2 / 5..hexes.size * 3 / 5)
    }

    @Test
    fun everyFeatureIsOnTheSkinSheet() {
        // tools/ui-skin/skinart/world_features.py NAMES
        assertEquals(listOf("Peaks", "SnowPeaks", "Crags", "Grove", "Woods", "Pines", "SnowPines", "Hills", "Dunes", "Mesa",
            "Oasis", "Rocks").toSet(), WorldFeatures.names.toSet())
    }

    @Test
    fun theSeaOfTheWorldHasNoFeatures() {
        val world = WorldTerrain(listOf(HexCoord(0, 0)))
        assertNull(WorldFeatures.at(world, HexCoord(40, 0)))
    }
}
