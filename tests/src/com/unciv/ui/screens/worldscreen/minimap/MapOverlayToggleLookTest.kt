package com.unciv.ui.screens.worldscreen.minimap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-11 picked minimap concept M3 "dark and gold": the toggles take the skin's rings and gold glyphs */
class MapOverlayToggleLookTest {
    private val icons = listOf("Movement", "Yields", "WorkedTiles", "Resources", "Improvements")

    @Test
    fun eachToggleFindsItsGoldGlyph() {
        assertEquals("WorldScreen/Minimap/Toggle/Yields", MapOverlayToggleButton.glyphPath("TileIcons/MapOverlayToggleYields"))
    }

    @Test
    fun theModernSkinHasEveryGlyphAndBothRings() {
        val skin = File("../Images.Skin/Skins/Modern")  // tests run in android/assets
        for (icon in icons)
            assertTrue(icon, File(skin, MapOverlayToggleButton.glyphPath("TileIcons/MapOverlayToggle$icon") + ".png").exists())
        assertTrue(File(skin, MapOverlayToggleButton.ringOn + ".png").exists())
        assertTrue(File(skin, MapOverlayToggleButton.ringOff + ".png").exists())
    }
}
