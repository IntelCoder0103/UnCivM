package com.unciv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-10: "for large buttons, make border thick relatively": a button taller than its art draws its frame
 *  and band larger, so the metal rim keeps about its share of the button */
class LargeButtonRimTest {
    @Test
    fun buttonsAtTheirArtHeightKeepTheirRim() {
        assertEquals(1f, BandedButtonDrawable.rimGrowth(50f, 50f), 0f)
        assertEquals(1f, BandedButtonDrawable.rimGrowth(40f, 50f), 0f)
        assertEquals(1f, BandedButtonDrawable.rimGrowth(55f, 50f), 0f)   // a little taller: not worth it
    }

    @Test
    fun aButtonTwiceAsTallGetsAClearlyThickerRim() {
        val k = BandedButtonDrawable.rimGrowth(100f, 50f)
        assertTrue("$k", k >= 1.35f && k < 2f)
    }

    @Test
    fun theRimGrowsWithTheButtonButNeverTooFar() {
        var last = 1f
        for (h in 50..400 step 10) {
            val k = BandedButtonDrawable.rimGrowth(h.toFloat(), 50f)
            assertTrue("$h", k >= last && k <= 1.8f)
            last = k
        }
    }
}
