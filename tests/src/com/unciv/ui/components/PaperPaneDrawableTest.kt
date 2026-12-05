package com.unciv.ui.components

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.unciv.json.json
import com.unciv.models.skins.SkinConfig.SkinElement
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Owner's pick for text panes: parchment tiled inside the pane's frame, aged edges, and on big panes a header and
 *  footer of glyph bands with a seal, plus corner marks */
@RunWith(GdxTestRunner::class)
class PaperPaneDrawableTest {
    private val texture = Texture(Pixmap(8, 8, Pixmap.Format.RGBA8888))
    private fun region(w: Int, h: Int) = TextureRegion(texture, 0, 0, w, h)
    private val frame = NinePatchDrawable(NinePatch(region(8, 8), 2, 2, 2, 2)).apply { setPadding(5f, 6f, 7f, 8f) }
    private val images = mapOf(
        "General/Paper" to region(512, 512), "General/PaperVignette" to region(128, 128),
        "General/PaperGlyphBand" to region(780, 44), "General/PaperSeal" to region(104, 104),
        "General/PaperCorner" to region(56, 56)
    )
    private fun variant(jsonText: String) = json().fromJson(SkinElement::class.java, jsonText)

    @Test
    fun noPaperKeepsThePlainFrame() {
        assertSame(frame, PaperPaneDrawable.decorate(frame, variant("{}"), images::get, 0.5f))
        assertSame(frame, PaperPaneDrawable.decorate(frame, null, images::get, 0.5f))
    }

    @Test
    fun missingImagesKeepThePlainFrame() {
        assertSame(frame, PaperPaneDrawable.decorate(frame, variant("{paper: General/Nothing}"), images::get, 0.5f))
    }

    @Test
    fun paperWrapsTheFrameWithoutChangingLayout() {
        val pane = PaperPaneDrawable.decorate(frame, variant("{paper: General/Paper, vignette: General/PaperVignette}"), images::get, 0.5f)
        assertTrue(pane is PaperPaneDrawable)
        assertEquals(listOf(frame.leftWidth, frame.rightWidth, frame.topHeight, frame.bottomHeight, frame.minWidth, frame.minHeight),
            listOf(pane.leftWidth, pane.rightWidth, pane.topHeight, pane.bottomHeight, pane.minWidth, pane.minHeight))
    }

    @Test
    fun ornamentsOnlyOnRoomyPanes() {
        val sizes = PaperPaneDrawable.OrnamentSizes(band = 390f to 22f, seal = 52f, corner = 28f)
        assertNull(PaperPaneDrawable.ornamentLayout(Rectangle(0f, 0f, 280f, 160f), sizes))  // a picker description
        assertNotNull(PaperPaneDrawable.ornamentLayout(Rectangle(0f, 0f, 600f, 400f), sizes))
    }

    @Test
    fun ornamentsStayInsideAndApart() {
        val inner = Rectangle(10f, 20f, 600f, 400f)
        val layout = PaperPaneDrawable.ornamentLayout(inner, PaperPaneDrawable.OrnamentSizes(390f to 22f, 52f, 28f))!!
        val all = layout.bands + layout.seals + layout.corners
        for (r in all) assertTrue("$r inside $inner", inner.contains(r))
        for (band in layout.bands) for (other in layout.seals + layout.corners)
            assertTrue("$band clear of $other", !band.overlaps(other))
        assertEquals(4, layout.bands.size)   // left and right of the seal, top and bottom
        assertEquals(2, layout.seals.size)
        assertEquals(4, layout.corners.size)
        for (seal in layout.seals) assertEquals(inner.x + inner.width / 2, seal.x + seal.width / 2, 0.01f)  // centred
        assertTrue(layout.seals[0].y > layout.seals[1].y)  // header above footer
    }
}
