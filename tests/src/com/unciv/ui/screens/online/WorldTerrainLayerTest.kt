package com.unciv.ui.screens.online

import com.badlogic.gdx.math.Rectangle
import com.unciv.logic.online.WorldTerrain.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The natural terrain is painted kind over kind, each pass's opacity worked out so the end result is each kind's share */
class WorldTerrainLayerTest {
    /** Paints the passes as a screen would: each colour over the result so far at its opacity */
    private fun paint(colours: FloatArray, alphas: FloatArray): Float {
        var result = 0f
        for (i in colours.indices) result = result * (1 - alphas[i]) + colours[i] * alphas[i]
        return result
    }

    @Test
    fun paintingThePassesInOrderGivesEachKindItsShare() {
        val colours = floatArrayOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f, 0.2f, 0.4f, 0.6f)
        val shares = listOf(
            floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            floatArrayOf(0f, 0f, 0f, 0.25f, 0.75f, 0f, 0f, 0f),
            floatArrayOf(0.1f, 0.2f, 0.3f, 0.1f, 0.1f, 0.1f, 0.05f, 0.05f),
            floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f))
        val alphas = FloatArray(8)
        for (share in shares) {
            WorldTerrainLayer.passAlphas(share, alphas)
            assertEquals(share.indices.sumOf { (share[it] * colours[it]).toDouble() }.toFloat(), paint(colours, alphas), 1e-5f)
            assertTrue(alphas.all { it in 0f..1f })
        }
    }

    @Test
    fun theSharesAreWorkedOutAgainOnlyWhenTheViewLeavesThemOrZoomsFar() {
        val covered = Rectangle(0f, 0f, 3000f, 2000f)
        val cell = 12f
        assertFalse(WorldTerrainLayer.needsRefresh(covered, cell, Rectangle(1000f, 600f, 1000f, 700f), wantedCell = 12f))
        assertTrue(WorldTerrainLayer.needsRefresh(covered, cell, Rectangle(2500f, 600f, 1000f, 700f), wantedCell = 12f))
        assertTrue(WorldTerrainLayer.needsRefresh(covered, cell, Rectangle(1000f, 600f, 1000f, 700f), wantedCell = 30f))
        assertTrue(WorldTerrainLayer.needsRefresh(covered, cell, Rectangle(1000f, 600f, 1000f, 700f), wantedCell = 4f))
    }

    /** The skin build writes them there (tools/ui-skin/skinart/world_terrain.py) */
    @Test
    fun eachKindHasItsTextureFile() {
        assertEquals("OnlineTerrain/deep_sea.jpg", WorldTerrainLayer.file(Kind.DeepSea))
        assertEquals("OnlineTerrain/mountains.jpg", WorldTerrainLayer.file(Kind.Mountains))
        assertEquals(listOf("deep_sea", "shallows", "beach", "grass", "forest", "desert", "snow", "mountains"),
            Kind.entries.map { WorldTerrainLayer.file(it).removePrefix("OnlineTerrain/").removeSuffix(".jpg") })
    }

    /** Owner 2026-12-11 "(in dark light)": light from the top left; slopes facing it brighter, facing away darker */
    @Test
    fun slopesFacingTheLightAreBrighter() {
        assertEquals(1f, WorldTerrainLayer.lightOn(0f, 0f), 1e-4f)
        val towardsLight = WorldTerrainLayer.lightOn(1f, -1f)    // falls towards the top left: it faces the light
        val awayFromLight = WorldTerrainLayer.lightOn(-1f, 1f)   // rises towards it: its back to the light
        assertTrue(towardsLight > 1.1f)
        assertTrue(awayFromLight < 0.9f)
        // never so dark or bright it looks like a stain (owner 2026-12-11 screenshot: grey streaks)
        for (steep in listOf(-50f, 50f)) assertTrue(WorldTerrainLayer.lightOn(steep, -steep) in 0.7f..1.3f)
    }
}
