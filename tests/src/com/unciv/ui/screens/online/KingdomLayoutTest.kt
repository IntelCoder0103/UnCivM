package com.unciv.ui.screens.online

import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.OnlineWorldView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/** Owner 2026-12-11: "design and build world-map differently from current land hex ... just place infinite background,
 *  and place hex relatively": the players' hexes laid out by plain hex maths, no game map under them */
class KingdomLayoutTest {
    private val r = KingdomLayout.hexRadius

    /** Owner 2026-12-11 "make hex bigger enough to include name and icon in it, so it doesn't look overloaded when
     *  lots of players placed together": a hex holds an 8-letter name's ribbon (about 104 map units) and the emblem */
    @Test
    fun theHexHoldsANameAndAnEmblem() {
        assertEquals(150f, KingdomLayout.hexWidth, 0.01f)
        assertEquals(150f * sqrt(3f) / 2, KingdomLayout.hexHeight, 0.01f)
        assertEquals(1f, KingdomLayout.fitScale(104f, 24f, 4f, 4f), 0.001f)     // a ribbon across the middle
        assertEquals(1f, KingdomLayout.fitScale(60f, 30f, 30f, 4f), 0.001f)     // emblem and shield above it
    }

    @Test
    fun whatIsTooBigShrinksToFit() {
        assertEquals(r, KingdomLayout.halfWidthAt(0f), 0.001f)
        assertEquals(r / 2, KingdomLayout.halfWidthAt(KingdomLayout.hexHeight / 2), 0.001f)   // the flat top is half as wide
        for ((w, h, y) in listOf(Triple(200f, 24f, 4f), Triple(104f, 24f, 50f), Triple(80f, 80f, -20f))) {
            val s = KingdomLayout.fitScale(w, h, y, 4f)
            assertTrue("$w x $h at $y: $s", s < 1f)
            val top = kotlin.math.abs(y) + h * s / 2
            assertTrue(top <= KingdomLayout.hexHeight / 2 - 4f + 0.01f)
            assertTrue(w * s / 2 + 4f <= KingdomLayout.halfWidthAt(top) + 0.01f)
        }
    }

    @Test
    fun neighboursTouchEdgeToEdge() {
        val middle = KingdomLayout.centre(0, 0)
        assertEquals(0f, middle.len(), 0.001f)
        for ((dx, dy) in OnlineWorldView.neighbourOffsets)
            assertEquals("($dx, $dy)", sqrt(3f) * r, KingdomLayout.centre(dx, dy).dst(middle), 0.01f)
        // flat-topped, as the hexagon images: the hex above sits straight above
        val above = KingdomLayout.centre(1, 1)
        assertEquals(0f, above.x, 0.01f)
        assertTrue(above.y > 0)
    }

    @Test
    fun aTapFindsTheHexUnderIt() {
        for (hex in listOf(HexCoord(0, 0), HexCoord(3, -2), HexCoord(-40, 17), HexCoord(250, 260))) {
            val c = KingdomLayout.centre(hex.x, hex.y)
            assertEquals(hex, KingdomLayout.hexAt(c.x, c.y))
            assertEquals(hex, KingdomLayout.hexAt(c.x + 0.8f * r, c.y))                 // near its left and right corners
            assertEquals(hex, KingdomLayout.hexAt(c.x - 0.8f * r, c.y))
            assertEquals(hex, KingdomLayout.hexAt(c.x, c.y + 0.8f * KingdomLayout.hexHeight / 2))
        }
    }

    @Test
    fun zoomingOutShowsLessOnEachHex() {
        assertEquals(KingdomLayout.Detail.Names, KingdomLayout.detail(2.2f))      // the opening zoom: the design
        assertEquals(KingdomLayout.Detail.Names, KingdomLayout.detail(KingdomLayout.namesFrom))
        assertEquals(KingdomLayout.Detail.Emblems, KingdomLayout.detail(KingdomLayout.namesFrom - 0.01f))
        assertEquals(KingdomLayout.Detail.Emblems, KingdomLayout.detail(KingdomLayout.emblemsFrom))
        assertEquals(KingdomLayout.Detail.Colours, KingdomLayout.detail(KingdomLayout.emblemsFrom - 0.01f))
        assertTrue(KingdomLayout.minZoom < KingdomLayout.emblemsFrom)
    }

    /** Owner 2026-12-11 "add user name ribbon": a zoom step out from the opening view (hexes about 140 px wide) the
     *  lands showed emblems with no names; their ribbons show there too, grown so the names stay readable */
    @Test
    fun namesShowAStepFurtherOut() {
        assertEquals(KingdomLayout.Detail.Names, KingdomLayout.detail(0.9f))
        assertEquals(KingdomLayout.Detail.Names, KingdomLayout.detail(0.6f))
        assertTrue(KingdomLayout.namesFrom > KingdomLayout.emblemsFrom)
    }

    @Test
    fun nearInARibbonKeepsItsSize() {
        assertEquals(1f, KingdomLayout.ribbonScale(2.2f, 80f, 20f, -20f, 4f), 0.001f)
    }

    @Test
    fun fartherOutARibbonGrowsToStayReadable() {
        val zoom = 0.7f
        val scale = KingdomLayout.ribbonScale(zoom, 80f, 20f, -20f, 4f)
        assertTrue(scale > 1f)
        assertEquals(KingdomLayout.readableRibbon, scale * zoom, 0.01f)
    }

    @Test
    fun aGrownRibbonStaysInsideItsHex() {
        val scale = KingdomLayout.ribbonScale(0.6f, 100f, 20f, -20f, 4f)
        assertTrue(scale > 1f && scale < KingdomLayout.readableRibbon / 0.6f)   // grown, held back by the hex
        assertTrue(100f * scale / 2 + 4f <= KingdomLayout.halfWidthAt(20f + 20f * scale / 2) + 0.01f)
        // one that does not fit even at its own size shrinks as before
        assertEquals(KingdomLayout.fitScale(200f, 20f, -20f, 4f), KingdomLayout.ribbonScale(0.6f, 200f, 20f, -20f, 4f), 0.001f)
    }
}
