package com.unciv.ui.screens.worldscreen.minimap

import com.badlogic.gdx.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-11 picked "seamless painted" for the minimap: each tile drawn with Codex's painted hex for what grows
 *  or stands on it, instead of a grey-washed flat colour */
class MinimapTerrainTest {
    @Test
    fun aCityShowsItsCastle() {
        assertEquals("City", MinimapTerrain.imageFor("Grassland", listOf("Forest"), isCityCenter = true))
    }

    @Test
    fun whatGrowsOnTheLandComesBeforeTheHill() {
        assertEquals("Forest", MinimapTerrain.imageFor("Plains", listOf("Hill", "Forest"), isCityCenter = false))
        assertEquals("Jungle", MinimapTerrain.imageFor("Grassland", listOf("Jungle"), isCityCenter = false))
        assertEquals("Marsh", MinimapTerrain.imageFor("Grassland", listOf("Marsh"), isCityCenter = false))
        assertEquals("Flood plains", MinimapTerrain.imageFor("Desert", listOf("Flood plains"), isCityCenter = false))
        assertEquals("Ice", MinimapTerrain.imageFor("Ocean", listOf("Ice"), isCityCenter = false))
        assertEquals("Hill", MinimapTerrain.imageFor("Tundra", listOf("Hill"), isCityCenter = false))
    }

    @Test
    fun otherwiseTheGroundItself() {
        for (ground in listOf("Grassland", "Plains", "Desert", "Tundra", "Snow", "Coast", "Ocean", "Mountain"))
            assertEquals(ground, MinimapTerrain.imageFor(ground, emptyList(), isCityCenter = false))
        assertEquals("Lake", MinimapTerrain.imageFor("Lakes", emptyList(), isCityCenter = false))
        assertEquals("Grassland", MinimapTerrain.imageFor("Grassland", listOf("Oasis"), isCityCenter = false))
    }

    @Test
    fun groundWithNoPaintingKeepsTodaysColour() {
        assertNull(MinimapTerrain.imageFor("Volcanic Wastes", emptyList(), isCityCenter = false))
    }

    @Test
    fun theModernSkinHasEveryPainting() {
        val folder = File("../Images.Skin/Skins/Modern/" + MinimapTerrain.FOLDER)  // tests run in android/assets
        for (name in MinimapTerrain.PAINTED)
            assertTrue(name, File(folder, "$name.png").exists())
    }

    /** Owner 2026-12-11 "for minimap, can we have second option (atlas version)": the atlas's view box is thin gold,
     *  from the skin's colours; without the colour it stays the game's own */
    @Test
    fun theViewBoxTakesTheSkinsColour() {
        val gold = Color(0.9f, 0.7f, 0.3f, 1f)
        assertEquals(gold, MinimapTerrain.viewColour(mapOf(MinimapTerrain.viewColourKey to gold)))
        assertNull(MinimapTerrain.viewColour(emptyMap()))
    }
}
