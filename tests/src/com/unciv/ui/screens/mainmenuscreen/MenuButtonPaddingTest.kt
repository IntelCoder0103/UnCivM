package com.unciv.ui.screens.mainmenuscreen

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owner 2026-12-10: taller main menu buttons with fantasy borders. A skin whose menu-button art is a framed plate pads
 *  the content itself, clear of its ornaments (and so sets the height); other skins keep today's padding */
class MenuButtonPaddingTest {
    @Test
    fun framedPlatesBringTheirOwnPadding() {
        assertNull(MainMenuScreen.menuButtonPadding(framed = true))
    }

    @Test
    fun otherSkinsKeepTodaysPadding() {
        assertArrayEquals(floatArrayOf(15f, 30f, 15f, 30f), MainMenuScreen.menuButtonPadding(framed = false), 0f)
    }
}
