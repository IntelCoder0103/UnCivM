package com.unciv.ui.screens.online.land

import com.unciv.GUI
import com.unciv.UncivGame
import com.unciv.logic.GameInfo
import com.unciv.testing.GdxTestRunner
import com.unciv.ui.screens.worldscreen.WorldScreen
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock

@RunWith(GdxTestRunner::class)
class LeaveOnlinePlayTest {
    private var before: UncivGame? = null

    @Before fun setUp() { before = if (UncivGame.isCurrentInitialized()) UncivGame.Current else null }
    @After fun tearDown() { before?.let { UncivGame.Current = it } }

    @Test
    fun aLeftLandLeavesNothingToResume() {
        val game = UncivGame()
        UncivGame.Current = game
        UncivGame::class.java.getDeclaredField("worldScreen").apply { isAccessible = true }.set(game, mock(WorldScreen::class.java))
        game.gameInfo = GameInfo()
        game.forgetWorldScreen()
        // Resume would otherwise show the land's screen again, with nothing behind it watching the server
        assertFalse(GUI.isWorldLoaded())
        assertNull(game.gameInfo)
    }
}
