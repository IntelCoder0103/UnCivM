package com.unciv.ui.screens.pickerscreens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-11 picked mock-up T4FI4 "real metals": a tech's frame and its icon are cast in its state's metal */
class TechPlateTest {

    @Test
    fun eachTechTakesTheMetalOfItsState() {
        assertEquals(TechCardState.Researched, TechCardState.of(isResearched = true, isCurrent = true, isResearchable = true, isQueued = true))
        assertEquals(TechCardState.Researching, TechCardState.of(isResearched = false, isCurrent = true, isResearchable = true, isQueued = true))
        assertEquals(TechCardState.Available, TechCardState.of(isResearched = false, isCurrent = false, isResearchable = true, isQueued = true))
        assertEquals(TechCardState.Queued, TechCardState.of(isResearched = false, isCurrent = false, isResearchable = false, isQueued = true))
        assertEquals(TechCardState.Locked, TechCardState.of(isResearched = false, isCurrent = false, isResearchable = false, isQueued = false))
    }

    @Test
    fun theSkinArtIsNamedAfterTheState() {
        assertEquals("TechPickerScreen/TechCard/Researching", TechCardState.Researching.cardPath)
        assertEquals("TechPickerScreen/TechRing/Locked", TechCardState.Locked.ringPath)
    }

    private fun square(size: Int, from: Int, to: Int) = FloatArray(size * size) { i ->
        val x = i % size; val y = i / size
        if (x in from until to && y in from until to) 1f else 0f
    }

    private fun rgb(pixel: Int) = Triple(pixel ushr 24 and 0xff, pixel ushr 16 and 0xff, pixel ushr 8 and 0xff)
    private fun lum(pixel: Int) = rgb(pixel).let { (r, g, b) -> 0.3f * r + 0.59f * g + 0.11f * b }

    @Test
    fun anIconIsShadedLikePolishedMetal() {
        val size = 40
        val px = TechMetal.shade(square(size, 10, 30), size, size, TechCardState.Researched)
        fun at(x: Int, y: Int) = px[y * size + x]
        assertTrue("the lit top edge is the brightest", lum(at(20, 10)) > lum(at(20, 14)))
        assertTrue("the top is brighter than the waist", lum(at(20, 12)) > lum(at(20, 21)))
        assertTrue("a reflected band lies below the waist", lum(at(20, 25)) > lum(at(20, 21)))
        assertTrue("the bottom edge is shaded", lum(at(20, 29)) < lum(at(20, 26)))
    }

    @Test
    fun anIconKeepsItsShapeAndTakesItsMetalsColour() {
        val size = 40
        val px = TechMetal.shade(square(size, 10, 30), size, size, TechCardState.Researching)
        assertEquals("outside the icon stays clear", 0, px[5 * size + 5] and 0xff)
        assertEquals("inside is opaque", 255, px[20 * size + 20] and 0xff)
        val (r, _, b) = rgb(px[20 * size + 20])
        assertTrue("copper is red-orange", r > b + 40)
    }

    @Test
    fun anEmptyIconStaysEmpty() {
        val px = TechMetal.shade(FloatArray(16), 4, 4, TechCardState.Available)
        assertTrue(px.all { it and 0xff == 0 })
    }
}
