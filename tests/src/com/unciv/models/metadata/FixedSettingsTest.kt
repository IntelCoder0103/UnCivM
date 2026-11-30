package com.unciv.models.metadata

import com.badlogic.gdx.Gdx
import com.unciv.UncivGame
import com.unciv.logic.files.SETTINGS_FILE_NAME
import com.unciv.logic.files.UncivFiles
import com.unciv.models.metadata.GameSettings.LongPressIndicatorSetting
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class FixedSettingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var files: UncivFiles

    @Before
    fun setUp() {
        UncivGame.Current = UncivGame()
        files = UncivFiles(Gdx.files, folder.root.absolutePath)
    }

    private fun assertFixed(settings: GameSettings) {
        assertEquals(LongPressIndicatorSetting.Off, settings.showLongPressIndicators)
        assertFalse(settings.showZoomButtons)
        assertFalse(settings.useCirclesToIndicateMovableTiles)
        assertEquals(0f, settings.pediaUnitArtSize)
        assertFalse(settings.continuousRendering)
        assertNull(settings.alternativeRendering)
        assertFalse(settings.unitMovementButtonAnimation)
        assertFalse(settings.unitActionsTableAnimation)
        assertFalse(settings.enableEasterEggs)
        assertEquals(6f, settings.maxWorldZoomOut)
    }

    private fun changedSettings() = GameSettings().apply {
        showLongPressIndicators = LongPressIndicatorSetting.On
        showZoomButtons = true
        useCirclesToIndicateMovableTiles = true
        pediaUnitArtSize = 120f
        continuousRendering = true
        alternativeRendering = true
        unitMovementButtonAnimation = true
        unitActionsTableAnimation = true
        enableEasterEggs = true
        maxWorldZoomOut = 3f
    }

    @Test
    fun newSettingsAreFixed() = assertFixed(GameSettings())

    @Test
    fun firstStartIsFixed() {
        val settings = files.getGeneralSettings()
        assertTrue(settings.isFreshlyCreated)
        assertFixed(settings)
    }

    @Test
    fun earlierChoicesOfThePlayerAreOverridden() {
        files.setGeneralSettings(changedSettings())
        assertFixed(files.getGeneralSettings())
    }

    @Test
    fun unreadableSettingsAreFixed() {
        files.getLocalFile(SETTINGS_FILE_NAME).writeString("{not json", false)
        assertFixed(files.getGeneralSettings())
    }

    @Test
    fun otherChoicesArePreserved() {
        files.setGeneralSettings(changedSettings().apply {
            forbidPopupClickBehindToClose = true
            showMinimap = false
            useAStarPathfinding = true
            enlargeSelectedNotification = false
            showUnitMovements = true
        })
        val settings = files.getGeneralSettings()
        assertTrue(settings.forbidPopupClickBehindToClose)
        assertFalse(settings.showMinimap)
        assertTrue(settings.useAStarPathfinding)
        assertFalse(settings.enlargeSelectedNotification)
        assertTrue(settings.showUnitMovements)
    }
}
