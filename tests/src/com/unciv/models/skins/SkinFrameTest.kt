package com.unciv.models.skins

import com.unciv.json.json
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A panel's own art replaces the code's border and padding only when the skin says it is the whole framed panel:
 *  a mod skin that already ships an image for the slot keeps today's layout (review, 2026-12-05) */
@RunWith(GdxTestRunner::class)
class SkinFrameTest {
    @Test
    fun onlyDeclaredFramesDropTheCodesBorder() {
        val framed = json().fromJson(SkinConfig.SkinElement::class.java, """{"frame": true}""")
        assertTrue(SkinStrings.isFramed(framed, hasImage = true))
        assertFalse(SkinStrings.isFramed(framed, hasImage = false))
        assertFalse(SkinStrings.isFramed(SkinConfig.SkinElement(), hasImage = true))  // a mod skin's existing art
        assertFalse(SkinStrings.isFramed(null, hasImage = true))
    }
}
