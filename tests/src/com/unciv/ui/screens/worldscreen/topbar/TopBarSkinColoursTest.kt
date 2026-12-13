package com.unciv.ui.screens.worldscreen.topbar

import com.badlogic.gdx.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-11: "update top bar with second option, matching design" - the mock-up writes every number, the
 *  nation's name and Overview in one cream, with gold icons and a gold divider, and no underline under Overview.
 *  A skin asks for that with its `skinColors` topBarText and topBarAccent; skins without them keep the game's colours. */
class TopBarSkinColoursTest {
    private val cream = Color.valueOf("f5daa8ff")
    private val science = Color.valueOf("4e8c97ff")
    private val malcontent = Color.valueOf("ef5350ff")

    @Test
    fun statsTakeTheSkinsTextColour() {
        assertEquals(cream, WorldScreenTopBarStats.statInk(science, cream))
    }

    @Test
    fun statsKeepTheirOwnColourWithoutOne() {
        assertEquals(science, WorldScreenTopBarStats.statInk(science, null))
    }

    @Test
    fun unhappinessStaysAWarning() {
        assertEquals(malcontent, WorldScreenTopBarStats.statInk(malcontent, cream, warning = true))
    }

    @Test
    fun theSkinsOwnStatIconWins() {
        val skinned = "Skins/Modern/WorldScreen/TopBar/Icons/Science"
        assertEquals(skinned, WorldScreenTopBarStats.statIconPath("Skins/Modern/", "Science") { it == skinned })
        assertEquals("StatIcons/Gold", WorldScreenTopBarStats.statIconPath("Skins/Modern/", "Gold") { it == skinned })
    }

    @Test
    fun nameAndMenuTakeTheTextColourOnTheBar() {
        assertEquals(cream, WorldScreenTopBar.plainInk(inFight = false, skinText = cream))
        assertEquals(Color.WHITE, WorldScreenTopBar.plainInk(inFight = false, skinText = null))
    }

    @Test
    fun nameStaysWhiteOnTheMapInAFight() {
        assertEquals(Color.WHITE, WorldScreenTopBar.plainInk(inFight = true, skinText = cream))
    }

    @Test
    fun overviewDropsItsUnderlineForTheAccentDivider() {
        assertFalse(WorldScreenTopBar.overviewUnderlined(accent = Color.GOLD))
        assertTrue(WorldScreenTopBar.overviewUnderlined(accent = null))
    }

    @Test
    fun theNationEmblemIsBiggerThanTheStatIcons() {
        // the mock-up's emblem is about 1.2 times its coins
        assertTrue(WorldScreenTopBar.nationIconSize >= 1.1f * WorldScreenTopBarStats.defaultImageSize)
    }
}
