package com.unciv.ui.screens

import com.unciv.ui.images.ImageGetter
import org.junit.Assert.assertEquals
import org.junit.Test

class LoadingProgressTest {
    @Test
    fun nothingDoneIsZero() {
        val progress = LoadingProgress()
        progress.expect("images", 3f, 10)
        assertEquals(0f, progress.fraction, 0.001f)
    }

    @Test
    fun partsCountByTheirWeight() {
        val progress = LoadingProgress()
        progress.expect("images", 3f, 10)
        progress.expect("menu", 1f, 2)
        repeat(5) { progress.advance("images") }
        assertEquals(1.5f / 4f, progress.fraction, 0.001f)
        progress.advance("menu")
        assertEquals(2f / 4f, progress.fraction, 0.001f)
    }

    @Test
    fun finishingAPartFillsItsShare() {
        val progress = LoadingProgress()
        progress.expect("images", 3f, 10)
        progress.expect("menu", 1f, 2)
        progress.finish("images")
        assertEquals(0.75f, progress.fraction, 0.001f)
    }

    @Test
    fun neverPastTheEndAndUnknownPartsAreIgnored() {
        val progress = LoadingProgress()
        progress.expect("images", 1f, 2)
        repeat(5) { progress.advance("images") }
        progress.advance("nothing")
        assertEquals(1f, progress.fraction, 0.001f)
    }

    @Test
    fun aBarFillsFromTheLeft() {
        assertEquals(0f, SplashLayout.filledWidth(1200f, 0f), 0.01f)
        assertEquals(300f, SplashLayout.filledWidth(1200f, 0.25f), 0.01f)
        assertEquals(1200f, SplashLayout.filledWidth(1200f, 1.5f), 0.01f)
    }

    private val listed = listOf("AbsoluteUnits", "ConstructionIcons", "EasterEggs", "Flags", "ModernTerrain",
        "RealisticTerrain", "RealisticUnits", "Skin")
    private val onDemand = setOf("AbsoluteUnits", "EasterEggs", "RealisticUnits", "RealisticTerrain")

    @Test
    fun startLoadsTheChosenRealisticSetsButNotOtherWaitingOnes() {
        assertEquals(listOf("ConstructionIcons", "Flags", "ModernTerrain", "RealisticTerrain", "RealisticUnits", "Skin"),
            ImageGetter.startupAtlasNames(listed, onDemand, "Realistic", "Realistic"))
    }

    @Test
    fun startLeavesWaitingAtlasesAloneForTheModernLook() {
        assertEquals(listOf("ConstructionIcons", "Flags", "ModernTerrain", "Skin"),
            ImageGetter.startupAtlasNames(listed, onDemand, "Modern", "Modern"))
    }
}
