package com.unciv.ui.screens.worldscreen.topbar

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-09 (phone): "top bar is wrapped, can we put time (BC date) into somewhere else rather than top bar?"
 *  The date leaves the bar, and the resources sit on the stats row whenever both fit between the civ's name and the
 *  Overview button; only a phone too narrow for that gets the second row */
class TopBarOneRowTest {
    // a phone held sideways: 800 wide, name and Overview about 160 each
    @Test
    fun resourcesJoinTheStatsRowWhenBothFit() {
        assertTrue(WorldScreenTopBar.resourcesInline(targetWidth = 800f, statsWidth = 380f, resourceWidth = 60f, sideWidth = 160f))
    }

    @Test
    fun resourcesTakeTheirOwnRowWhenTheyDoNot() {
        assertFalse(WorldScreenTopBar.resourcesInline(targetWidth = 800f, statsWidth = 380f, resourceWidth = 200f, sideWidth = 160f))
    }

    @Test
    fun noResourcesNothingToJoin() {
        assertFalse(WorldScreenTopBar.resourcesInline(targetWidth = 800f, statsWidth = 380f, resourceWidth = 0f, sideWidth = 160f))
    }
}
