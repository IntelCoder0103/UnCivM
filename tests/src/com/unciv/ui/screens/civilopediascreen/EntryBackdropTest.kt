package com.unciv.ui.screens.civilopediascreen

import com.badlogic.gdx.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-15: "make it small as it is now and show big image on it.. with bit opacity, so like background" -
 *  the unit's big picture, faint, in the empty bottom-right of its entry */
class EntryBackdropTest {
    /** The Archer's figure: 142 x 208 pixels */
    private val archer = 142f / 208f

    @Test
    fun aTallPaneGivesTheFigureMostOfItsHeightAtTheBottomRight() {
        val (x, y, w, h) = EntryBackdrop.placement(900f, 600f, archer).toList()
        assertEquals(600f * EntryBackdrop.heightShare, h, 0.01f)
        assertEquals(h * archer, w, 0.01f)
        assertEquals(900f - EntryBackdrop.pad - w, x, 0.01f)
        assertEquals(EntryBackdrop.pad, y, 0.01f)
    }

    @Test
    fun aNarrowPaneKeepsTheFigureToItsRightPart() {
        val (x, _, w, h) = EntryBackdrop.placement(400f, 900f, archer).toList()
        assertEquals(400f * EntryBackdrop.widthShare, w, 0.01f)
        assertEquals(w / archer, h, 0.01f)
        assertTrue(x >= 400f * (1 - EntryBackdrop.widthShare) - EntryBackdrop.pad - 0.01f)
    }

    @Test
    fun itIsFaint() {
        assertTrue(EntryBackdrop.alpha in 0.1f..0.3f)
    }

    /** Owner 2026-12-15 "why is it wearing white clothes?": the map sprite's colour layers are painted like the portrait's */
    @Test
    fun theColourLayersAreThePortraitsNeutralColours() {
        assertEquals(listOf("", "-1", "-2"), EntryBackdrop.layers.map { it.first })
        assertEquals(Color(196 / 255f, 160 / 255f, 92 / 255f, 1f), EntryBackdrop.layers[1].second)
        assertEquals(Color(96 / 255f, 104 / 255f, 116 / 255f, 1f), EntryBackdrop.layers[2].second)
    }

    @Test
    fun theWholeSpriteIsPlacedSoItsFigureLandsWherePlaced() {
        // a 384 x 336 sprite whose figure (142 x 208) starts 234 from the left and 84 from the bottom
        val figure = floatArrayOf(500f, 24f, 71f, 104f)   // drawn at half size
        val canvas = EntryBackdrop.canvasBounds(figure, offsetX = 234f, offsetY = 84f, figureWidth = 142f, canvasWidth = 384f, canvasHeight = 336f)
        assertEquals(500f - 117f, canvas[0], 0.01f)
        assertEquals(24f - 42f, canvas[1], 0.01f)
        assertEquals(192f, canvas[2], 0.01f)
        assertEquals(168f, canvas[3], 0.01f)
    }
}
