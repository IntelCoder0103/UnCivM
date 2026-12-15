package com.unciv.ui.images

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-15: "for units ... can we make image a bit bigger so it overflow the circle, i think it would look
 *  better" - the unit stands in its circle bigger, feet on the circle's lower rim and head out over its top */
class PortraitStandOutTest {
    private val frame = 52f
    private val placed = Portrait.standOutPlacement(frame)

    @Test
    fun theFigureIsDrawnBiggerThanTheCircle() {
        assertEquals(frame * Portrait.standOutScale, placed[2], 0.01f)
        assertTrue(Portrait.standOutScale in 1.2f..1.4f)
    }

    @Test
    fun theFeetStayInsideTheCircle() {
        // portraits keep 10 of 160 pixels below the feet (tools/unit-art/unitart/portrait.py MARGIN)
        val feet = placed[1] + placed[2] * 10f / 160f
        assertTrue("feet at $feet", feet > 0f && feet < frame * 0.1f)
    }

    @Test
    fun theHeadStandsOutAboveTheCircleAndTheFigureStaysCentred() {
        val head = placed[1] + placed[2] * 150f / 160f
        assertTrue("head at $head", head > frame * 1.1f)
        assertEquals((frame - placed[2]) / 2, placed[0], 0.01f)
    }

    @Test
    fun onlyBigPicturesStandOut() {
        // owner 2026-12-15: "it looks good, but on small icons, it doesn't" - the 30 icons on Civilopedia text lines
        assertTrue(!Portrait.standsOut(30f))
        assertTrue(Portrait.standsOut(40f))   // town screen lists
        assertTrue(Portrait.standsOut(50f))   // Civilopedia list
    }
}
