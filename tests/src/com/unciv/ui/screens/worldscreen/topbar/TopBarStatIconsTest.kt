package com.unciv.ui.screens.worldscreen.topbar

import com.unciv.Constants
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-10 (top bar crop: gold, science, happiness, culture): "can we make these icons bigger?" */
class TopBarStatIconsTest {
    @Test
    fun statIconsAreClearlyBiggerThanTheText() {
        assertTrue(WorldScreenTopBarStats.defaultImageSize >= 1.5f * Constants.defaultFontSize)
    }

    @Test
    fun statIconsSitOnTheTextLine() {
        // the old 6 px lift left the small icons floating above their numbers
        assertTrue(WorldScreenTopBarStats.defaultImageBottomPad <= 2f)
    }
}
