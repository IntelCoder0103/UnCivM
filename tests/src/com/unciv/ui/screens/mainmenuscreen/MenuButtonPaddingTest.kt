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

    /** Owner 2026-12-18, the Realistic skin: "we don't need stretch - as all buttons have same ratio": the painted
     *  button is one picture scaled to the button, so on the larger "Play online" its curled ends grow too, and the
     *  label and icon keep clear of them only if the padding grows with it */
    @Test
    fun aWholePictureScalesItsPaddingWithTheButton() {
        assertArrayEquals(floatArrayOf(26f, 65f, 39f, 13f),
            MainMenuScreen.wholePicturePadding(floatArrayOf(20f, 50f, 30f, 10f), 1.3f), 0.001f)
        assertArrayEquals(floatArrayOf(20f, 50f, 30f, 10f),
            MainMenuScreen.wholePicturePadding(floatArrayOf(20f, 50f, 30f, 10f), 1f), 0.001f)
    }

    @Test
    fun otherSkinsKeepTodaysPadding() {
        assertArrayEquals(floatArrayOf(15f, 30f, 15f, 30f), MainMenuScreen.menuButtonPadding(framed = false), 0f)
    }
}
