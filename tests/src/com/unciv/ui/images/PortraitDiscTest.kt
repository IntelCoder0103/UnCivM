package com.unciv.ui.images

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The redrawn metal icons stand on their own (owner, 2026-12-04: "remove those white circles, so that icons look
 *  bigger"); today's flat glyphs, and mods' icons, still need the disc to be seen */
@RunWith(GdxTestRunner::class)
class PortraitDiscTest {
    @Test
    fun fullColourIconsHaveNoDisc() {
        val plain = TextureRegionDrawable(TextureRegion())
        assertFalse(Portrait.wantsDisc(FullColourDrawable(plain)))
        assertTrue(Portrait.wantsDisc(plain))
    }
}
