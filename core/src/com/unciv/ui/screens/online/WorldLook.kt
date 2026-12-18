package com.unciv.ui.screens.online

import com.unciv.UncivGame
import com.unciv.models.tilesets.TileSetCache
import com.unciv.models.tilesets.TileSetConfig

/**
 * How the online world map looks. Owner 2026-12-18: with the Realistic tileset the world map keeps its layout, but its
 * natural ground and scattered features are Codex's realistic paintings ("keep current world map tiles, just change it
 * looks more natural and realistic"), each player's hex shows their own capital picture, and only my lands and my
 * vassals have a border, with no glow. With any other tileset ("if tileset is modern, keep current world map"), as
 * before. A tileset asks for the realistic one with [TileSetConfig.realisticWorldMap].
 */
enum class WorldLook(
    /** Where the terrain paintings are (tools/ui-skin/skinart/world_terrain.py writes them) */
    val terrainFolder: String,
    /** The skin folder of the scattered features (tools/ui-skin/skinart/world_features.py) */
    val featureFolder: String,
    /** How much darker than the paintings the ground and features are drawn */
    val tone: Float,
) {
    /** Codex's painted world (owner 2026-12-11), a little darker ("in dark light") */
    Painted("OnlineTerrain", "OnlineScreen/Feature/", 0.86f),
    /** Codex's realistic world, as painted */
    Realistic("OnlineTerrainRealistic", "OnlineScreen/FeatureRealistic/", 1f);

    companion object {
        fun of(config: TileSetConfig?) = if (config?.realisticWorldMap == true) Realistic else Painted

        /** The look of the tileset chosen in the options */
        fun current(): WorldLook = of(TileSetCache[UncivGame.Current.settings.tileSet]?.config)
    }
}
