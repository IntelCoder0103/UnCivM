package com.unciv.ui.screens.online

import com.unciv.logic.online.Player
import com.unciv.logic.online.WorldTerrain.Kind
import com.unciv.models.tilesets.TileSetConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-18: with the Realistic tileset the world map keeps its layout but its ground looks natural and
 *  realistic, each player's hex shows their own capital picture, and only my lands and my vassals have a border */
class WorldLookTest {
    @Test
    fun aTilesetAsksForTheRealisticWorldMap() {
        assertEquals(WorldLook.Painted, WorldLook.of(null))
        assertEquals(WorldLook.Painted, WorldLook.of(TileSetConfig()))
        assertEquals(WorldLook.Realistic, WorldLook.of(TileSetConfig().apply { realisticWorldMap = true }))
    }

    @Test
    fun theRealisticLookHasItsOwnPaintings() {
        // tools/ui-skin/skinart/world_terrain.py and world_features.py write them there
        assertEquals("OnlineTerrain/deep_sea.jpg", WorldTerrainLayer.file(Kind.DeepSea, WorldLook.Painted))
        assertEquals("OnlineTerrainRealistic/deep_sea.jpg", WorldTerrainLayer.file(Kind.DeepSea, WorldLook.Realistic))
        assertEquals("OnlineTerrainRealistic/mountains.jpg", WorldTerrainLayer.file(Kind.Mountains, WorldLook.Realistic))
        assertEquals("OnlineScreen/Feature/", WorldLook.Painted.featureFolder)
        assertEquals("OnlineScreen/FeatureRealistic/", WorldLook.Realistic.featureFolder)
    }

    @Test
    fun theRealisticGroundIsNotDarkened() {
        // the painted world is a little darker (owner 2026-12-11 "in dark light"); the realistic one as Codex painted it
        assertEquals(0.86f, WorldLook.Painted.tone, 1e-6f)
        assertEquals(1f, WorldLook.Realistic.tone, 1e-6f)
    }

    /** Owner 2026-12-18 picked the lit rim (border-rim-round.png): the band in the land's colour, a lighter line on it */
    @Test
    fun theRimsLineIsALighterShadeOfItsColour() {
        val gold = OnlineWorldOverlay.myColor
        val line = OnlineWorldOverlay.rimHighlight(gold)
        assertEquals(1f, line.a, 1e-6f)
        assertTrue(line.r >= gold.r && line.g >= gold.g && line.b >= gold.b)
        assertTrue(line.b > gold.b + 0.2f)                     // gold's missing blue comes up: a pale gold, not white
        assertTrue(line.r + line.g + line.b < 2.95f)
        val purple = OnlineWorldOverlay.rimHighlight(OnlineWorldOverlay.vassalColor)
        assertTrue(purple.b > purple.g)                        // still purple
    }

    private fun player(id: Long, masterId: Long = 0, heldBy: Long = 0) = Player("p$id", "Rome", 0, 0, id, masterId = masterId, heldBy = heldBy)

    @Test
    fun onlyMyLandsAndMyVassalsHaveABorder() {
        val me = 1L
        assertEquals(OnlineWorldOverlay.myColor, OnlineWorldOverlay.tieBorder(player(1), me))
        assertEquals(OnlineWorldOverlay.takenColor, OnlineWorldOverlay.tieBorder(player(5, heldBy = me), me))
        assertEquals(OnlineWorldOverlay.vassalColor, OnlineWorldOverlay.tieBorder(player(6, masterId = me), me))
        assertNull(OnlineWorldOverlay.tieBorder(player(7), me))                 // a neighbour
        assertNull(OnlineWorldOverlay.tieBorder(player(8, masterId = 7), me))   // someone else's vassal
        assertNull(OnlineWorldOverlay.tieBorder(player(9, heldBy = 7), me))     // someone else's taken land
        assertNull(OnlineWorldOverlay.tieBorder(player(7), null))               // not signed in to a land
    }
}
