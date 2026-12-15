package com.unciv.ui.components.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner, 2026-12-15: zooming in stops at 4x (unit art is cut for it); zooming out keeps the setting's 6x */
class WorldZoomRangeTest {
    @Test
    fun zoomingInStopsAtFourTimes() {
        assertEquals(4f, ZoomableScrollPane.worldZoomRange(6f).second, 0f)
    }

    @Test
    fun zoomingOutStillReachesTheSetting() {
        assertEquals(1f / 6f, ZoomableScrollPane.worldZoomRange(6f).first, 1e-6f)
    }

    @Test
    fun aSmallerSettingLimitsBothWays() {
        assertEquals(1f / 2f to 2f, ZoomableScrollPane.worldZoomRange(2f))
    }
}
