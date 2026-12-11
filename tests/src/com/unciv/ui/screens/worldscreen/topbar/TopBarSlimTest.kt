package com.unciv.ui.screens.worldscreen.topbar

import com.unciv.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-10: "make menu icon smaller, and darker, and overview button smaller so that top bar becomes slim,
 *  maybe we can use text button rather than contained", "and make numbers bigger"; picked S2 of the mock-ups
 *  (~/Documents/unciv-ui-design/topbar-slim): Overview as a text link */
class TopBarSlimTest {
    @Test
    fun numbersAreBigger() {
        assertTrue(WorldScreenTopBarStats.numberFontSize >= 24)                   // was the default 18
        assertTrue(WorldScreenTopBarStats.perTurnFontSize >= 18)                  // was 14
        assertTrue(WorldScreenTopBarStats.numberFontSize > Constants.defaultFontSize)
    }

    @Test
    fun iconsStayBiggerThanTheNumbers() {
        assertTrue(WorldScreenTopBarStats.defaultImageSize >= 1.2f * WorldScreenTopBarStats.numberFontSize)
    }

    @Test
    fun statsRowSitsTight() {
        assertTrue(WorldScreenTopBarStats.defaultTopPad <= 3f)   // was 8
    }

    @Test
    fun menuIconIsSmall() {
        assertTrue(WorldScreenTopBar.menuIconSize <= 24f)   // was 36
    }

    @Test
    fun menuIconIsTheFlatGlyphTheInkDarkens() {
        assertEquals("FlatIcons/OtherIcons/MenuIcon", WorldScreenTopBar.menuIconName { true })
        assertEquals("OtherIcons/MenuIcon", WorldScreenTopBar.menuIconName { false })
    }
}
