package com.unciv.ui.images

import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Portraits (units, buildings, resources...) get the skin's bronze ring where it shows and means nothing else */
@RunWith(GdxTestRunner::class)
class PortraitRingTest {
    @Test
    fun portraitRingSkipsSmallIconsUnitFramesAndMeaningfulBorders() {
        assertTrue(Portrait.wantsRing(30f, hasUnitFrame = false, borderIsDefault = true))
        assertFalse(Portrait.wantsRing(20f, hasUnitFrame = false, borderIsDefault = true))   // too small
        assertFalse(Portrait.wantsRing(30f, hasUnitFrame = true, borderIsDefault = true))    // a portrait's own frame
        assertFalse(Portrait.wantsRing(30f, hasUnitFrame = false, borderIsDefault = false))  // a tech colour, a red wonder
    }
}
