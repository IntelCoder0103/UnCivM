package com.unciv.ui.components.tilegroups

import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.models.tilesets.TileSetCache
import com.unciv.models.tilesets.TileSetConfig
import com.unciv.dev.FontDesktop
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.components.tilegroups.layers.TileLayerBorders
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.images.ImageGetter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-18: country borders with "rounded corners + more lighter and transparent". A rounded inner corner
 *  bulges past the hex's edge, so the Realistic pieces reach [TileSetConfig.borderOverhang] of their width below it. */
@RunWith(GdxTestRunner::class)
class BorderOverhangTest {

    @Test
    fun aTilesetKeepsItsPiecesOnTheEdgeUnlessItSaysSo() {
        assertEquals(0f, TileSetConfig().borderOverhang, 0f)
        val set = TileSetConfig().apply { borderOverhang = 0.07f }
        assertEquals(0.07f, set.clone().borderOverhang, 0f)
        assertEquals(0.07f, TileSetConfig().apply { updateConfig(set) }.borderOverhang, 0f)
        Fonts.fontImplementation = FontDesktop()
        ImageGetter.setNewRuleset(TestGame().ruleset)
        TileSetCache.loadTileSetConfigs()
        assertEquals(12f / 162f, TileSetCache["Realistic"]!!.config.borderOverhang, 0.0001f)
    }

    /** an image placed like setHexagonSize: the origin is the hex's centre, the bottom row on the hex's bottom edge */
    private fun piece() = Image().apply {
        setSize(150f, 150f * 168f / 648f)
        setOrigin(75f, 64.95f)
        setPosition(10f, 20f)
    }

    @Test
    fun aPieceReachingPastTheEdgeKeepsTheHexCentreAndMovesDown() {
        val image = piece()
        val centreX = image.x + image.originX
        val centreY = image.y + image.originY
        TileLayerBorders.reachPastEdge(image, 0.1f)
        assertEquals(centreX, image.x + image.originX, 0.001f)
        assertEquals(centreY, image.y + image.originY, 0.001f) // turned about the same point
        assertEquals(20f - 15f, image.y, 0.001f)              // its extra rows hang below the edge
    }

    @Test
    fun noOverhangChangesNothing() {
        val image = piece()
        TileLayerBorders.reachPastEdge(image, 0f)
        assertEquals(20f, image.y, 0f)
        assertEquals(64.95f, image.originY, 0f)
        assertTrue(image.x == 10f)
    }
}
