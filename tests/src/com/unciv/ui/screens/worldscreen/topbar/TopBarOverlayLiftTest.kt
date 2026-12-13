package com.unciv.ui.screens.worldscreen.topbar

import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner 2026-12-11 "fix vertical align on topbar items", after the thick rail: the stats sit in the middle of the
 *  dark band (the bar's padding is heavier at the bottom), so the name and Overview beside them rise as much */
class TopBarOverlayLiftTest {
    @Test
    fun nameAndOverviewRiseWithTheStats() {
        assertEquals(4f, WorldScreenTopBar.overlayLift(topPad = 6f, bottomPad = 14f), 0.001f)
    }

    @Test
    fun anEvenBarLiftsNothing() {
        assertEquals(0f, WorldScreenTopBar.overlayLift(topPad = 10f, bottomPad = 10f), 0.001f)
    }
}
