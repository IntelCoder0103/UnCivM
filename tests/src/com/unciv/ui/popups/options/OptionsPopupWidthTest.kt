package com.unciv.ui.popups.options

import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner, 10 Dec 2026, of the Multiplayer page cut off on a phone: "it should fit" */
class OptionsPopupWidthTest {
    @Test
    fun landscapeOptionsOpenAtTheirFullWidth() {
        // the desktop at the phone's screen size: a page as wide as Multiplayer's needs more than 60% of 960
        val (min, max) = OptionsPopup.pagerWidths(stageWidth = 960f, portrait = false)
        assertEquals(0.8f * 960f, max, 0.01f)
        assertEquals(max, min, 0.01f)
    }

    @Test
    fun portraitOptionsUseTheWholeScreen() {
        val (min, max) = OptionsPopup.pagerWidths(stageWidth = 600f, portrait = true)
        assertEquals(590f, max, 0.01f)
        assertEquals(max, min, 0.01f)
    }
}
