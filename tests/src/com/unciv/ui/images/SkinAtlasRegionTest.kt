package com.unciv.ui.images

import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A skin folder may hold plain images too (Modern's parchment is tiled, not stretched); only images with nine-patch
 *  splits are nine-patches - a plain one used to crash the game at start */
@RunWith(GdxTestRunner::class)
class SkinAtlasRegionTest {
    private val texture = Texture(Pixmap(8, 8, Pixmap.Format.RGBA8888))
    private fun region(name: String, split: Boolean) = AtlasRegion(texture, 0, 0, 8, 8).apply {
        this.name = name
        if (split) { names = arrayOf("split"); values = arrayOf(intArrayOf(2, 2, 2, 2)) }
    }

    @Test
    fun skinImagesWithSplitsAreNinePatches() {
        assertTrue(ImageGetter.isSkinNinePatch(region("Skins/Modern/General/Button", split = true)))
    }

    @Test
    fun plainSkinImagesAreNot() {
        assertFalse(ImageGetter.isSkinNinePatch(region("Skins/Modern/General/Paper", split = false)))
    }

    @Test
    fun imagesOutsideSkinsAreNot() {
        assertFalse(ImageGetter.isSkinNinePatch(region("OtherIcons/Options", split = true)))
    }
}
