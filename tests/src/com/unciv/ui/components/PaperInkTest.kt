package com.unciv.ui.components

import com.badlogic.gdx.graphics.Color
import com.unciv.testing.GdxTestRunner
import com.unciv.ui.images.ImageGetter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The colour rule for text on a skin's light paper (Modern's sand): dark enough to read, hue kept */
@RunWith(GdxTestRunner::class)
class PaperInkTest {
    private val paper = Color.valueOf("e8caa1ff")
    private val ink = Color.valueOf("342418ff")

    private fun hue(c: Color) = FloatArray(3).also { c.toHsv(it) }[0]

    @Test
    fun whiteBecomesInk() {
        assertEquals(ink, PaperInk.inkFor(Color.WHITE, ink, paper))
    }

    @Test
    fun goldDarkensKeepsHue() {
        val result = PaperInk.inkFor(Color.GOLD, ink, paper)
        assertTrue(PaperInk.contrast(result, paper) >= 4.5f)
        assertEquals(hue(Color.GOLD), hue(result), 2f)
    }

    @Test
    fun darkStaysUnchanged() {
        assertEquals(ImageGetter.CHARCOAL, PaperInk.inkFor(ImageGetter.CHARCOAL, ink, paper))
    }

    @Test
    fun idempotent() {
        for (c in listOf(Color.WHITE, Color.GOLD, Color.LIME, Color.SKY)) {
            val once = PaperInk.inkFor(c, ink, paper)
            assertEquals(c.toString(), once, PaperInk.inkFor(once, ink, paper))
        }
    }

    @Test
    fun alphaKept() {
        assertEquals(0.5f, PaperInk.inkFor(Color(1f, 1f, 1f, 0.5f), ink, paper).a)
        assertEquals(0.5f, PaperInk.inkFor(Color(1f, 0.84f, 0f, 0.5f), ink, paper).a)
    }

    @Test
    fun contrastIsWcag() {
        assertEquals(21f, PaperInk.contrast(Color.BLACK, Color.WHITE), 0.01f)
        assertEquals(1f, PaperInk.contrast(paper, paper), 0.001f)
    }
}
