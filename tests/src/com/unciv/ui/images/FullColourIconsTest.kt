package com.unciv.ui.images

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The redrawn icons are full-colour metal art: dark tints that only made a white glyph readable must not blacken
 *  them, while tints that mean something (red cancel, gold rank, grey disabled, an orange flash) still show */
@RunWith(GdxTestRunner::class)
class FullColourIconsTest {
    @Test
    fun darkContrastTintsAreDropped() {
        assertEquals(Color.WHITE, FullColourIcons.tintFor(ImageGetter.CHARCOAL))
        assertEquals(Color.WHITE, FullColourIcons.tintFor(Color.BLACK))
        assertEquals(Color.WHITE, FullColourIcons.tintFor(Color(0.23f, 0.16f, 0.1f, 1f)))  // the skin's dark ink
        assertEquals(Color(1f, 1f, 1f, 0.4f), FullColourIcons.tintFor(Color(0f, 0f, 0f, 0.4f)))  // alpha kept
    }

    @Test
    fun meaningfulTintsAreKept() {
        for (tint in listOf(Color.RED, Color.GOLD, Color.GRAY, Color.LIGHT_GRAY, Color.FIREBRICK, Color.ORANGE, Color.MAROON))
            assertEquals(tint, FullColourIcons.tintFor(tint))
    }

    @Test
    fun tintedCopyStaysFullColour() {
        val drawable = FullColourDrawable(TextureRegionDrawable(TextureRegion()))
        val dark = drawable.tint(ImageGetter.CHARCOAL)
        assertTrue(dark is FullColourDrawable)
        assertEquals(Color.WHITE, (dark as FullColourDrawable).ownTint)
        assertEquals(Color.GRAY, (drawable.tint(Color.GRAY) as FullColourDrawable).ownTint)
    }

    @Test
    fun modIconsAreNeverTreatedAsRedrawn() {
        // the plan: a mod's own icons are drawn as the mod made them, even under a redrawn base icon's name
        val listed = setOf("StatIcons/Food")
        assertTrue(FullColourIcons.appliesTo("", "StatIcons/Food", listed))
        assertFalse(FullColourIcons.appliesTo("MyIconMod", "StatIcons/Food", listed))
        assertFalse(FullColourIcons.appliesTo("", "StatIcons/Gold", listed))
    }
}
