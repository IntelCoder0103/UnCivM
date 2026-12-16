package com.unciv.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class SplashLayoutTest {
    private val sceneW = 1536f
    private val sceneH = 1024f

    private fun assertBox(x: Float, y: Float, w: Float, h: Float, box: SplashLayout.Box) {
        assertEquals("x", x, box.x, 0.01f)
        assertEquals("y", y, box.y, 0.01f)
        assertEquals("width", w, box.width, 0.01f)
        assertEquals("height", h, box.height, 0.01f)
    }

    @Test
    fun sceneCoversAWideScreenFromTheTop() {
        val boxes = SplashLayout.of(2400f, 1080f, sceneW, sceneH, 1000f, 400f)
        assertBox(0f, -520f, 2400f, 1600f, boxes.scene)
    }

    @Test
    fun sceneCoversATallScreenCentred() {
        val boxes = SplashLayout.of(1080f, 2400f, sceneW, sceneH, 1000f, 400f)
        assertBox(-1260f, 0f, 3600f, 2400f, boxes.scene)
    }

    @Test
    fun titleIsAThirdOfAWideScreenAboveTheBar() {
        val boxes = SplashLayout.of(2400f, 1080f, sceneW, sceneH, 1000f, 400f)
        assertBox(816f, 140.4f, 768f, 307.2f, boxes.title)
        assertBox(600f, 84.24f, 1200f, 12.96f, boxes.bar)
    }

    @Test
    fun titleIsMostOfATallScreen() {
        val boxes = SplashLayout.of(1080f, 2400f, sceneW, sceneH, 1000f, 400f)
        assertEquals(864f, boxes.title.width, 0.01f)
        assertEquals(108f, boxes.title.x, 0.01f)
        assertEquals(2400f * 0.13f, boxes.title.y, 0.01f)
    }

    @Test
    fun aSquareWindowCountsAsWide() {
        val boxes = SplashLayout.of(1000f, 1000f, sceneW, sceneH, 1000f, 400f)
        assertEquals(320f, boxes.title.width, 0.01f)
    }

    @Test
    fun aThinBarIsAtLeastSixHigh() {
        val boxes = SplashLayout.of(800f, 300f, sceneW, sceneH, 1000f, 400f)
        assertEquals(6f, boxes.bar.height, 0.01f)
        assertEquals(300f * 0.09f - 6f, boxes.bar.y, 0.01f)
    }

    @Test
    fun theBandSweepsAcrossAndRepeats() {
        assertEquals(-200f, SplashLayout.bandStart(0f, 1000f), 0.01f)
        assertEquals(400f, SplashLayout.bandStart(0.8f, 1000f), 0.01f)
        assertEquals(-200f, SplashLayout.bandStart(1.6f, 1000f), 0.5f)
        assertEquals(400f, SplashLayout.bandStart(2.4f, 1000f), 0.5f)
        assertEquals(200f, SplashLayout.bandWidth(1000f), 0.01f)
    }
}
