package com.unciv.ui.screens.online

import com.unciv.Constants
import com.unciv.ui.components.tilegroups.layers.TileLayerTerrain

/** Owner 2026-12-18 "for towns, use capital image of each user": the picture a player's hex shows in the realistic
 *  world map ([WorldLook.Realistic]) */
object WorldTowns {
    /**
     * The capital picture the tileset's tiles at [tiles] (e.g. "TileSets/Realistic/Tiles/") have for a player of nation
     * style [style] in era [era] (an index in [eras], the ruleset's eras in order; -1, not told yet, counts as the
     * first), found as the game finds a town's picture (TileSetStrings, ImageAttempter.tryEraImage): the newest era up
     * to theirs with a picture in their style, else the newest with one without a style, else the style's own, else the
     * plain town; then its "-Capital" version when the tileset paints one. Null when [exists] knows none of them.
     */
    fun capitalPicture(tiles: String, style: String, era: Int, eras: List<String>, exists: (String) -> Boolean): String? {
        val town = tiles + Constants.cityCenter
        val upTo = eras.take(era.coerceIn(0, eras.lastIndex) + 1).asReversed()
        val candidates = sequence {
            if (style.isNotEmpty()) yieldAll(upTo.map { "$town-$style-$it" })
            yieldAll(upTo.map { "$town-$it" })
            if (style.isNotEmpty()) yield("$town-$style")
            yield(town)
        }
        val picture = candidates.firstOrNull(exists) ?: return null
        return TileLayerTerrain.capitalOrTown(picture, isCapital = true, exists)
    }
}
