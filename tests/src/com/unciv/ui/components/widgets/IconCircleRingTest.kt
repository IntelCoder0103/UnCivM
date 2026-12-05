package com.unciv.ui.components.widgets

import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith

/** A skin's disc and ring (Modern's bronze ring) replace the plain circle of round icons big enough to show it */
@RunWith(GdxTestRunner::class)
class IconCircleRingTest {
    private val disc = BaseDrawable()
    private val ring = BaseDrawable()
    private val both: (String) -> Drawable? = { mapOf("General/IconDisc" to disc, "General/IconRing" to ring)[it] }

    @Test
    fun ringOnlyOnLargeDiscsWithSkinImages() {
        val pair = IconCircleGroup.ringFor(30f, both)
        assertNotNull(pair)
        assertSame(disc, pair!!.first)
        assertSame(ring, pair.second)
        assertNull(IconCircleGroup.ringFor(20f, both))  // too small: the ring would swallow the icon
        assertNull(IconCircleGroup.ringFor(30f) { if (it == "General/IconDisc") disc else null })  // no ring image
        assertNull(IconCircleGroup.ringFor(30f) { null })  // a skin without them (Minimal)
    }
}
