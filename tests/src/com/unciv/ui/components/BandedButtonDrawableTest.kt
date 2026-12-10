package com.unciv.ui.components

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.unciv.json.json
import com.unciv.models.skins.SkinConfig.SkinElement
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Textured buttons and bars: the ends are the nine-patch, the middle is a band tiled at its own size, so the
 *  surface keeps its grain at any width. Owner 2026-12-09: brushed buttons; the top bar in light wood with a wide
 *  band, whose tiles keep their width and the last one is cut ("textures looks repeating" with small tiles) */
@RunWith(GdxTestRunner::class)
class BandedButtonDrawableTest {
    private val texture = Texture(Pixmap(8, 8, Pixmap.Format.RGBA8888))
    private fun region(w: Int, h: Int) = TextureRegion(texture, 0, 0, w, h)
    private val frame = NinePatchDrawable(NinePatch(region(8, 8), 3, 3, 2, 2)).apply { setPadding(5f, 6f, 7f, 8f) }
    private val images = mapOf("General/ButtonBand" to region(128, 100))
    private fun variant(jsonText: String) = json().fromJson(SkinElement::class.java, jsonText)

    @Test
    fun noBandKeepsThePlainFrame() {
        assertSame(frame, BandedButtonDrawable.decorate(frame, variant("{}"), images::get, 0.5f))
        assertSame(frame, BandedButtonDrawable.decorate(frame, null, images::get, 0.5f))
        assertSame(frame, BandedButtonDrawable.decorate(frame, variant("{band: General/Nothing}"), images::get, 0.5f))
    }

    @Test
    fun bandWrapsTheFrameWithoutChangingLayout() {
        val button = BandedButtonDrawable.decorate(frame, variant("{band: General/ButtonBand}"), images::get, 0.5f)
        assertTrue(button is BandedButtonDrawable)
        assertEquals(listOf(frame.leftWidth, frame.rightWidth, frame.topHeight, frame.bottomHeight, frame.minWidth, frame.minHeight),
            listOf(button.leftWidth, button.rightWidth, button.topHeight, button.bottomHeight, button.minWidth, button.minHeight))
    }

    @Test
    fun tintKeepsTheBand() {
        val button = BandedButtonDrawable.decorate(frame, variant("{band: General/ButtonBand}"), images::get, 0.5f)
        assertTrue(button.tint(Color.RED) is BandedButtonDrawable)
    }

    @Test
    fun tilesFillTheMiddleExactlyAtAboutTheirOwnWidth() {
        assertEquals(5 to 60f, BandedButtonDrawable.tiles(300f, 64f))  // 4.7 tiles: 5, a little narrower
        assertEquals(4 to 64f, BandedButtonDrawable.tiles(256f, 64f))
        assertEquals(1 to 10f, BandedButtonDrawable.tiles(10f, 64f))   // a narrow button: one squeezed tile
        assertEquals(0 to 0f, BandedButtonDrawable.tiles(0f, 64f))
    }

    @Test
    fun croppedTilesKeepTheirWidthAndTheLastIsCut() {
        assertEquals(2 to 44f, BandedButtonDrawable.croppedTiles(300f, 128f))  // two whole tiles and 44 of a third
        assertEquals(2 to 0f, BandedButtonDrawable.croppedTiles(256f, 128f))
        assertEquals(0 to 100f, BandedButtonDrawable.croppedTiles(100f, 128f))  // a narrow filler: part of one, not squeezed
        assertEquals(0 to 0f, BandedButtonDrawable.croppedTiles(0f, 128f))
    }

    @Test
    fun bandCropIsTheSkinsChoice() {
        val wide = BandedButtonDrawable.decorate(frame, variant("{band: General/ButtonBand, bandCrop: true}"), images::get, 0.5f)
        val fitted = BandedButtonDrawable.decorate(frame, variant("{band: General/ButtonBand}"), images::get, 0.5f)
        assertTrue((wide as BandedButtonDrawable).crop)
        assertTrue(!(fitted as BandedButtonDrawable).crop)
        assertTrue((wide.tint(Color.RED) as BandedButtonDrawable).crop)
    }
}
