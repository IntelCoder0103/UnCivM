package com.unciv.ui.screens.online

import com.badlogic.gdx.graphics.Pixmap
import com.unciv.logic.online.WorldTerrain
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-14, phone: the world map showed only its trees and hills on dark ground. A phone can drop the app's
 *  graphics (going to the background, low memory): the terrain's opacity grids must come back by themselves, and the
 *  shared terrain textures and shader must be made again for a new app start in the same process */
@RunWith(GdxTestRunner::class)
class WorldTerrainContextLossTest {
    @Test
    fun opacityGridIsRebuiltFromItsOwnBytes() {
        val bytes = byteArrayOf(10, 20, 30, 40, -1, 0, 0, -1)
        val data = WorldTerrainLayer.GridData(2, 1, bytes)
        assertTrue(data.isManaged)   // the game reloads it after the graphics are dropped
        repeat(2) {   // once when made, once more after a loss
            if (!data.isPrepared) data.prepare()
            val pixmap = data.consumePixmap()
            assertEquals(Pixmap.Format.RGBA8888, pixmap.format)
            assertEquals(0x0A141E28, pixmap.getPixel(0, 0))
            assertEquals(0xFF0000FF.toInt(), pixmap.getPixel(1, 0))
            if (data.disposePixmap()) pixmap.dispose()
        }
    }

    @Test
    fun sharedTexturesAreMadeAgainForANewAppStart() {
        val first = Any()
        val second = Any()
        WorldTerrainLayer.forgetIfNewApp(first)   // whatever app another test left
        assertFalse(WorldTerrainLayer.forgetIfNewApp(first))
        assertTrue(WorldTerrainLayer.forgetIfNewApp(second))
        assertFalse(WorldTerrainLayer.forgetIfNewApp(second))
    }

    private fun pixmaps() = Array(WorldTerrain.Kind.entries.size) { Pixmap(4, 4, Pixmap.Format.RGB888) }.toList()

    /** Owner 2026-12-14, "reduce CPU or RAM on legacy phones": the eight terrain paintings go when the world screen is
     *  left and load again off the drawing thread when it is back */
    @Test
    fun terrainTexturesGoWhenLetGo() {
        WorldTerrainLayer.releaseShared()
        assertTrue(WorldTerrainLayer.installTextures(pixmaps(), WorldTerrainLayer.loadGeneration()))
        assertTrue(WorldTerrainLayer.hasTextures())
        WorldTerrainLayer.releaseShared()
        assertFalse(WorldTerrainLayer.hasTextures())
    }

    @Test
    fun texturesLoadedForAWorldThatWasLeftMeanwhileAreDropped() {
        WorldTerrainLayer.releaseShared()
        val asked = WorldTerrainLayer.loadGeneration()
        WorldTerrainLayer.releaseShared()   // the player left before they were ready
        assertFalse(WorldTerrainLayer.installTextures(pixmaps(), asked))
        assertFalse(WorldTerrainLayer.hasTextures())
    }
}
