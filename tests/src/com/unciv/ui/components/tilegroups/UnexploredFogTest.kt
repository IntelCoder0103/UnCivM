package com.unciv.ui.components.tilegroups

import com.unciv.models.tilesets.TileSetConfig
import com.unciv.ui.components.tilegroups.layers.TileLayerOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-09 (phone): "can you make boundaries blurry/smooth? like fog? it's too straight". A tileset can give
 *  several unexplored-tile images (soft fog clouds) drawn larger than the hex, so their soft rims overlap each other
 *  and reach over the explored tiles at the boundary */
class UnexploredFogTest {
    private val neighbourOffsets = listOf(1 to 1, 0 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to 0)

    @Test
    fun cloudsTurnInSixthsAndStayInRange() {
        for (x in -5..5) for (y in -5..5) {
            val (index, rotation) = TileLayerOverlay.unexploredVariant(6, x, y)
            assertTrue(index in 0..5)
            assertEquals(0f, rotation % 60f, 0.001f)
        }
    }

    @Test
    fun neighboursNeverShowTheSameCloudTheSameWay() {
        for (x in -6..6) for (y in -6..6) {
            val own = TileLayerOverlay.unexploredVariant(6, x, y)
            for ((dx, dy) in neighbourOffsets)
                assertTrue("($x,$y)+($dx,$dy)", own != TileLayerOverlay.unexploredVariant(6, x + dx, y + dy))
        }
    }

    @Test
    fun oneImageStillWorks() {
        assertEquals(0, TileLayerOverlay.unexploredVariant(1, 3, -2).first)
    }

    @Test
    fun theScaleIsTheTilesetsChoice() {
        assertEquals(1f, TileSetConfig().unexploredScale, 0f)
        val modern = TileSetConfig().apply { unexploredScale = 1.6f }
        assertEquals(1.6f, modern.clone().unexploredScale, 0f)
        assertEquals(1.6f, TileSetConfig().apply { updateConfig(modern) }.unexploredScale, 0f)
    }
}
