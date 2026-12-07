package com.unciv.ui.screens.online.land

import com.unciv.ui.screens.worldscreen.mainmenu.WorldScreenMenuPopup
import org.junit.Assert.assertEquals
import org.junit.Test

class LandMenuTest {
    @Test
    fun landMenuHasWorldMapAndNoSaving() {
        assertEquals(listOf("World map", "Main menu", "Civilopedia", "Options", "Exit"),
            WorldScreenMenuPopup.entries(inFight = false, inLand = true, onlineMultiplayer = false, showMusic = false, expertMode = true))
    }

    @Test
    fun offlineMenuIsUnchanged() {
        assertEquals(listOf("Main menu", "Civilopedia", "Save game", "Load game", "Start new game", "Victory status", "Options",
            "Music", "Developer Console", "Exit"),
            WorldScreenMenuPopup.entries(inFight = false, inLand = false, onlineMultiplayer = false, showMusic = true, expertMode = true))
    }

    @Test
    fun fightMenuIsUnchanged() {
        assertEquals(listOf("Main menu", "Civilopedia", "Options", "Exit"),
            WorldScreenMenuPopup.entries(inFight = true, inLand = false, onlineMultiplayer = false, showMusic = false, expertMode = false))
    }
}
