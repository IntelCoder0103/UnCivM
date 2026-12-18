package com.unciv.ui.screens.worldscreen.topbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-18 on the stats and resources wrapping onto two rows: "make it scrollable, and show indicator if
 *  overflow, rather than wrap". One row between the civ's name and Overview, scrolled sideways when too long. */
class TopBarScrollRowTest {
    private val gap = WorldScreenTopBar.rowSideGap

    @Test
    fun aRowThatFitsStaysInTheMiddleOfTheBar() {
        // room for the wider side on both sides: centred on the bar as before
        val (left, right) = WorldScreenTopBar.rowSides(rowWidth = 500f, barWidth = 1000f, nameWidth = 200f, overviewWidth = 120f)
        assertEquals(200f + gap, left, 0f)
        assertEquals(200f + gap, right, 0f)
    }

    @Test
    fun aLongRowTakesAllTheRoomBetweenNameAndOverview() {
        val (left, right) = WorldScreenTopBar.rowSides(rowWidth = 700f, barWidth = 1000f, nameWidth = 200f, overviewWidth = 120f)
        assertEquals(200f + gap, left, 0f)
        assertEquals(120f + gap, right, 0f)
    }

    /** Owner 2026-12-18 on "INTEL_PP" touching the gold: "add some more spacing here". A long row started right where
     *  the name ended */
    @Test
    fun aLongRowKeepsClearOfTheNameAndOverview() {
        assertTrue(gap >= 16f)
        val (left, right) = WorldScreenTopBar.rowSides(rowWidth = 2000f, barWidth = 1000f, nameWidth = 200f, overviewWidth = 120f)
        assertTrue(left - 200f >= gap)
        assertTrue(right - 120f >= gap)
    }

    @Test
    fun noMarksWhenEverythingShows() {
        assertFalse(WorldScreenTopBar.moreToTheLeft(scrollX = 0f, maxX = 0f))
        assertFalse(WorldScreenTopBar.moreToTheRight(scrollX = 0f, maxX = 0f))
    }

    @Test
    fun atTheStartOnlyTheRightEdgeHasMore() {
        assertFalse(WorldScreenTopBar.moreToTheLeft(scrollX = 0f, maxX = 80f))
        assertTrue(WorldScreenTopBar.moreToTheRight(scrollX = 0f, maxX = 80f))
    }

    @Test
    fun scrolledToTheEndOnlyTheLeftEdgeHasMore() {
        assertTrue(WorldScreenTopBar.moreToTheLeft(scrollX = 80f, maxX = 80f))
        assertFalse(WorldScreenTopBar.moreToTheRight(scrollX = 80f, maxX = 80f))
    }

    @Test
    fun theMarksAreChevronsLikeOverviews() {  // owner: "use this < and > for overflow indicator"
        assertEquals("\u2039", WorldScreenTopBar.scrollMarkText(-1f))
        assertEquals("\u203A", WorldScreenTopBar.scrollMarkText(1f))
    }

    @Test
    fun halfAPixelIsNotMore() {  // the scroll pane may stop a hair short of its ends
        assertFalse(WorldScreenTopBar.moreToTheLeft(scrollX = 0.4f, maxX = 80f))
        assertFalse(WorldScreenTopBar.moreToTheRight(scrollX = 79.6f, maxX = 80f))
    }
}
