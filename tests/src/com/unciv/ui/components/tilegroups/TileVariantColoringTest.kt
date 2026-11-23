package com.unciv.ui.components.tilegroups

import com.unciv.models.tilesets.TileSetConfig
import com.unciv.ui.components.tilegroups.layers.TileLayerTerrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileVariantColoringTest {
    private val neighbourOffsets = listOf(1 to 1, 0 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to 0)

    @Test
    fun neighboursAlwaysGetADifferentBrightnessClass() {
        for (x in -6..6) for (y in -6..6) {
            val own = TileLayerTerrain.pickVariantIndex(6, x, y, seed = 42, coloring = true) % 3
            for ((dx, dy) in neighbourOffsets) {
                val other = TileLayerTerrain.pickVariantIndex(6, x + dx, y + dy, seed = 42, coloring = true) % 3
                assertNotEquals("($x,$y) vs (${x + dx},${y + dy})", own, other)
            }
        }
    }

    @Test
    fun coloringStillVariesTexturesWithinAClass() {
        val picks = (0..40).map { TileLayerTerrain.pickVariantIndex(6, 3 * it, 0, seed = it * 31, coloring = true) }
        assertTrue(picks.all { it % 3 == 0 })
        assertTrue(picks.toSet().size == 2) // both textures of class 0 are used
    }

    @Test
    fun coloringIsIgnoredWhenVariantCountIsNotAMultipleOfThree() {
        for (seed in 0..30) {
            val index = TileLayerTerrain.pickVariantIndex(4, 1, 2, seed, coloring = true)
            assertTrue(index in 0..3)
        }
    }

    @Test
    fun withoutColoringThePickMatchesTheOldSeededRandom() {
        val seed = 1234
        assertEquals((0 until 4).toList().random(kotlin.random.Random(seed)),
            TileLayerTerrain.pickVariantIndex(4, 5, 7, seed, coloring = false))
    }

    @Test
    fun configOptionIsCopiedAndMerged() {
        val config = TileSetConfig().apply { variantColoring = true }
        assertTrue(config.clone().variantColoring)
        assertTrue(TileSetConfig().apply { updateConfig(config) }.variantColoring)
    }
}
