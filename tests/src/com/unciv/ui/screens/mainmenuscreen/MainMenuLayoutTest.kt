package com.unciv.ui.screens.mainmenuscreen

import com.unciv.ui.screens.mainmenuscreen.MainMenuLayout.Item
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-10, after mock-ups: layout A2 - the main menu has two doors (a larger "Play online", "Play offline")
 *  and Options; everything for offline play sits behind "Play offline" */
class MainMenuLayoutTest {
    @Test
    fun mainMenuHasTheTwoDoorsAndOptions() {
        assertEquals(listOf(Item.PlayOnline, Item.PlayOffline, Item.Options), MainMenuLayout.mainItems)
    }

    @Test
    fun offlinePlayIsBehindItsDoor() {
        assertEquals(listOf(Item.Resume, Item.Quickstart, Item.NewGame, Item.LoadGame, Item.MapEditor),
            MainMenuLayout.offlineItems(hasAutosave = true, showMods = false))
        for (item in MainMenuLayout.offlineItems(hasAutosave = true, showMods = true))
            assertFalse(item in MainMenuLayout.mainItems)
    }

    @Test
    fun resumeOnlyWithASavedOfflineGame() {
        assertEquals(listOf(Item.Quickstart, Item.NewGame, Item.LoadGame, Item.MapEditor),
            MainMenuLayout.offlineItems(hasAutosave = false, showMods = false))
    }

    @Test
    fun modsOnlyWhenTheRulesetIsNotPinned() {
        assertEquals(Item.Mods, MainMenuLayout.offlineItems(hasAutosave = true, showMods = true).last())
    }

    @Test
    fun offlineItemsFillTheLeftColumnFirst() {
        val five = MainMenuLayout.offlineItems(hasAutosave = true, showMods = false)
        assertEquals(listOf(Item.Resume, Item.Quickstart, Item.NewGame) to listOf(Item.LoadGame, Item.MapEditor),
            MainMenuLayout.columns(five))
        val four = MainMenuLayout.offlineItems(hasAutosave = false, showMods = false)
        assertEquals(listOf(Item.Quickstart, Item.NewGame) to listOf(Item.LoadGame, Item.MapEditor),
            MainMenuLayout.columns(four))
    }

    @Test
    fun playOnlineIsTheLargerPlate() {
        assertEquals(1.3f, MainMenuLayout.onlineScale, 0f)
        assertTrue(MainMenuLayout.onlineFontSize > MainMenuLayout.fontSize)
    }

    @Test
    fun noLinksToAnotherProjectsCommunity() {
        assertFalse(MainMenuLayout.showCommunityLinks)
    }
}
