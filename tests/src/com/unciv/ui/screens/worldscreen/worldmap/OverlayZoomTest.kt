package com.unciv.ui.screens.worldscreen.worldmap

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.testing.GdxTestRunner
import com.unciv.ui.components.tilegroups.layers.TileLayerUnitFlag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-18 (the "move here" button with the boots and turn count): "this move icon still big when zoom in" -
 *  the buttons over a tile grow with zoom no more than the unit badges do. */
@RunWith(GdxTestRunner::class)
class OverlayZoomTest {
    @Test
    fun aZoomedInOverlayGrowsOnlyLikeTheBadges() {
        val overlay = Table()
        WorldMapHolder.fitOverlayToZoom(overlay, 2f)
        assertTrue(overlay.isTransform)
        assertEquals(TileLayerUnitFlag.flagScaleForZoom(2f), overlay.scaleX, 0f)
        assertEquals(TileLayerUnitFlag.flagScaleForZoom(2f), overlay.scaleY, 0f)
    }

    @Test
    fun atNormalZoomAnOverlayIsNotTransformed() {
        val overlay = Table()
        WorldMapHolder.fitOverlayToZoom(overlay, 2f)
        WorldMapHolder.fitOverlayToZoom(overlay, 1f)
        assertEquals(1f, overlay.scaleX, 0f)
        assertFalse(overlay.isTransform)
    }
}
