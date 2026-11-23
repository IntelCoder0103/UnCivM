package com.unciv.ui.images

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class TrimmedRegionDrawableTest {
    @Test
    fun untrimmedRegionDrawsAtRequestedBounds() {
        val bounds = TrimmedRegionDrawable.packedBounds(
            offsetX = 0f, offsetY = 0f, packedWidth = 96, packedHeight = 84, originalWidth = 96, originalHeight = 84,
            x = 10f, y = 5f, width = 96f, height = 84f)
        assertArrayEquals(floatArrayOf(10f, 5f, 96f, 84f), bounds, 0.001f)
    }

    @Test
    fun trimmedRegionIsPlacedAndScaledInsideOriginalBounds() {
        // a 192x168 sprite whose content (40x50) sits 110 px from the left and 20 px from the bottom,
        // drawn at half size (96x84) at (10, 5)
        val bounds = TrimmedRegionDrawable.packedBounds(
            offsetX = 110f, offsetY = 20f, packedWidth = 40, packedHeight = 50, originalWidth = 192, originalHeight = 168,
            x = 10f, y = 5f, width = 96f, height = 84f)
        assertArrayEquals(floatArrayOf(65f, 15f, 20f, 25f), bounds, 0.001f)
    }

    @Test
    fun trimmedRegionScalesIndependentlyPerAxis() {
        val bounds = TrimmedRegionDrawable.packedBounds(
            offsetX = 50f, offsetY = 10f, packedWidth = 100, packedHeight = 80, originalWidth = 200, originalHeight = 100,
            x = 0f, y = 0f, width = 400f, height = 50f)
        assertArrayEquals(floatArrayOf(100f, 5f, 200f, 40f), bounds, 0.001f)
    }
}
