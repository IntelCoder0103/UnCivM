package com.unciv.ui.components.widgets

import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-11: "can't we zoom-in, zoom-out in tech screen?" - the tree sits in a [ZoomGroup] inside its scroll
 *  pane: the group's size is the tree's times the zoom, so the pane scrolls over the zoomed tree */
@RunWith(GdxTestRunner::class)
class ZoomGroupTest {
    private fun tree() = Table().apply { add().size(400f, 200f) }

    @Test
    fun theGroupIsTheTreeTimesTheZoom() {
        val group = ZoomGroup(tree(), 0.5f, 2f)
        assertEquals(400f, group.prefWidth, 0.01f)
        group.zoom = 1.5f
        assertEquals(600f, group.prefWidth, 0.01f)
        assertEquals(300f, group.prefHeight, 0.01f)
    }

    @Test
    fun theTreeKeepsItsLayoutAndIsDrawnScaled() {
        val content = tree()
        val group = ZoomGroup(content, 0.5f, 2f)
        group.zoom = 0.5f
        group.setSize(group.prefWidth, group.prefHeight)
        group.validate()
        assertEquals(400f, content.width, 0.01f)
        assertEquals(0.5f, content.scaleX, 0.001f)
        assertTrue(content.isTransform)
    }

    @Test
    fun zoomStaysInItsRange() {
        val group = ZoomGroup(tree(), 0.5f, 2f)
        group.zoom = 5f
        assertEquals(2f, group.zoom, 0f)
        group.zoom = 0.1f
        assertEquals(0.5f, group.zoom, 0f)
    }

    /** Owner 2026-12-14: zoomed out, the tech tree drew only its lines and one card - the pane's on-screen area is in
     *  zoomed units, the tree culled its cards with it unconverted */
    @Test
    fun theTreeIsToldWhatIsOnScreenInItsOwnUnits() {
        val tree = tree()
        val group = ZoomGroup(tree, 0.4f, 2f)
        group.zoom = 0.5f
        group.setCullingArea(Rectangle(10f, 20f, 100f, 50f))
        assertEquals(Rectangle(20f, 40f, 200f, 100f), tree.cullingArea)
        group.zoom = 2f   // a later zoom is applied to the same pane area
        assertEquals(Rectangle(5f, 10f, 50f, 25f), tree.cullingArea)
        group.setCullingArea(null)
        assertEquals(null, tree.cullingArea)
    }
}
