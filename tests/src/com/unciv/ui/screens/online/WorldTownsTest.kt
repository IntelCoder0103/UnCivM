package com.unciv.ui.screens.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Owner 2026-12-18 "for towns, use capital image of each user": each player's hex shows the capital picture the
 *  tileset has for their nation's style and their era, found as the game finds a town's picture (TileSetStrings) */
class WorldTownsTest {
    private val tiles = "TileSets/Realistic/Tiles/"
    private val eras = listOf("Ancient era", "Classical era", "Medieval era", "Renaissance era", "Industrial era",
        "Modern era", "Atomic era", "Information era", "Future era")
    // as the Realistic tileset paints them: capitals only for the later eras, one style without its early eras
    private val painted = setOf("City center", "City center-Medieval era", "City center-Industrial era",
        "City center-East Asia-Ancient era", "City center-East Asia-Medieval era", "City center-East Asia-Industrial era",
        "City center-East Asia-Industrial era-Capital", "City center-East Asia-Modern era",
        "City center-East Asia-Modern era-Capital", "City center-Asia-Industrial era", "City center-Asia-Industrial era-Capital")
        .map { tiles + it }.toSet()

    private fun capital(style: String, era: Int, have: Set<String> = painted) =
        WorldTowns.capitalPicture(tiles, style, era, eras) { it in have }?.removePrefix(tiles)

    @Test
    fun theCapitalOfTheStyleAndEra() {
        assertEquals("City center-East Asia-Modern era-Capital", capital("East Asia", 5))
        assertEquals("City center-East Asia-Industrial era-Capital", capital("East Asia", 4))
    }

    @Test
    fun anEraWithoutACapitalPictureShowsItsTown() {
        assertEquals("City center-East Asia-Medieval era", capital("East Asia", 2))
    }

    @Test
    fun anEraWithoutAPictureShowsTheNewestEarlierOne() {
        assertEquals("City center-East Asia-Ancient era", capital("East Asia", 1))
        assertEquals("City center-East Asia-Modern era-Capital", capital("East Asia", 8))
    }

    @Test
    fun aLandThatToldNoEraShowsTheFirstEra() {
        assertEquals("City center-East Asia-Ancient era", capital("East Asia", -1))
    }

    @Test
    fun aStyleWithoutPicturesUpToItsEraShowsTheTownWithoutAStyle() {
        assertEquals("City center-Medieval era", capital("Asia", 3))
        assertEquals("City center-Asia-Industrial era-Capital", capital("Asia", 6))
        assertEquals("City center", capital("Pacific", 0))
        assertEquals("City center-Industrial era", capital("", 4))
    }

    @Test
    fun noneWhenTheTilesetPaintsNoTowns() {
        assertNull(capital("East Asia", 5, emptySet()))
    }
}
