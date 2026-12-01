package com.unciv.models.metadata

import com.badlogic.gdx.Gdx
import com.unciv.UncivGame
import com.unciv.logic.files.SETTINGS_FILE_NAME
import com.unciv.logic.files.UncivFiles
import com.unciv.models.metadata.GameSettings.LongPressIndicatorSetting
import com.unciv.testing.GdxTestRunner
import com.unciv.ui.components.fonts.FontFamilyData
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
        assertFalse(settings.checkForDueUnitsCycles)
        assertTrue(settings.smallUnitButton)
        assertTrue(settings.autoUnitCycle)
        assertFalse(settings.alternateUnitCycleOrder)
        assertTrue(settings.longTapMove)
        assertEquals(5, settings.notificationsLogMaxTurns)
        assertEquals(10, settings.maxAutosavesStored)
        assertEquals(1, settings.turnsBetweenAutosaves)
        assertEquals(FontFamilyData.default, settings.fontFamilyData)
        assertNull(settings.fontFamilyData.filePath)
        assertEquals(1f, settings.fontSizeMultiplier)
        assertEquals(1.1f, settings.longPressDelay)
        assertEquals(0.25f, settings.multiTapInterval)
        assertTrue(settings.enlargeSelectedNotification)
        assertFalse(settings.useAStarPathfinding)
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
        checkForDueUnitsCycles = true
        smallUnitButton = false
        autoUnitCycle = false
        alternateUnitCycleOrder = true
        longTapMove = false
        notificationsLogMaxTurns = 12
        maxAutosavesStored = 50
        turnsBetweenAutosaves = 20
        fontFamilyData = FontFamilyData("Some Font", "Some Font", "mods/Some Mod/fonts/Some.ttf")
        fontSizeMultiplier = 1.5f
        longPressDelay = 1.7f
        multiTapInterval = 0.5f
        enlargeSelectedNotification = false
        useAStarPathfinding = true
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
            androidHideSystemUi = false
            androidCutout = true
            showUnitMovements = true
            checkForDueUnits = false
            singleTapMove = true
            orderTradeOffersByAmount = false
            confirmNextTurn = true
        })
        val settings = files.getGeneralSettings()
        assertTrue(settings.forbidPopupClickBehindToClose)
        assertFalse(settings.showMinimap)
        assertFalse(settings.androidHideSystemUi)
        assertTrue(settings.androidCutout)
        assertTrue(settings.showUnitMovements)
        assertFalse(settings.checkForDueUnits)
        assertTrue(settings.singleTapMove)
        assertFalse(settings.orderTradeOffersByAmount)
        assertTrue(settings.confirmNextTurn)
    }
}
