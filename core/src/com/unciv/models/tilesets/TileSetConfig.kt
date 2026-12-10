package com.unciv.models.tilesets

import com.badlogic.gdx.graphics.Color
import com.unciv.Constants
import com.unciv.ui.images.ImageGetter

class TileSetConfig {
    var useColorAsBaseTerrain = false
    var useSummaryImages = false
    var fogOfWarColor: Color = ImageGetter.CHARCOAL
    /** Name of the tileset to use when this one is missing images. Null to disable. */
    var fallbackTileSet: String? = Constants.defaultFallbackTileset
    /** Scale factor for hex images, with hex center as origin. */
    var tileScale: Float = 1f
    var tileScales: HashMap<String, Float> = HashMap()
    var ruleVariants: HashMap<String, Array<String>> = HashMap()
    /** When a terrain image has a multiple of 3 variants, pick the variant's class (index % 3) from the tile's
     *  position so that neighbouring tiles always differ (e.g. lighter / middle / darker shades). */
    var variantColoring = false
    /** Size N (even) of the landscape light pattern: N x N images `LandscapeLight/<column>-<row>` of soft sunlit and
     *  shaded patches that cross tile borders, multiplied over the terrain. 0 = none. See [com.unciv.ui.components.tilegroups.layers.LandscapeLight]. */
    var landscapeLight = 0
    /** Width of the unexplored-tile images against the hex's. Above 1 their soft rims overlap each other and reach over
     *  the explored tiles at the boundary, like fog. A tileset may give several: `UnexploredTile`, `UnexploredTile2`... */
    var unexploredScale = 1f

    fun clone(): TileSetConfig {
        val toReturn = TileSetConfig()
        toReturn.useColorAsBaseTerrain = useColorAsBaseTerrain
        toReturn.useSummaryImages = useSummaryImages
        toReturn.fogOfWarColor = fogOfWarColor
        toReturn.fallbackTileSet = fallbackTileSet
        toReturn.tileScale = tileScale
        toReturn.tileScales.putAll(tileScales)
        toReturn.ruleVariants.putAll(ruleVariants.map { Pair(it.key, it.value.clone()) })
        toReturn.variantColoring = variantColoring
        toReturn.landscapeLight = landscapeLight
        toReturn.unexploredScale = unexploredScale
        return toReturn
    }

    fun updateConfig(other: TileSetConfig) {
        useColorAsBaseTerrain = other.useColorAsBaseTerrain
        useSummaryImages = other.useSummaryImages
        fogOfWarColor = other.fogOfWarColor
        fallbackTileSet = other.fallbackTileSet
        tileScale = other.tileScale
        variantColoring = other.variantColoring
        landscapeLight = other.landscapeLight
        unexploredScale = other.unexploredScale
        for ((tileString, scale) in other.tileScales) {
            tileScales[tileString] = scale
        }
        for ((tileSetString, renderOrder) in other.ruleVariants) {
            ruleVariants[tileSetString] = renderOrder
        }
    }
}
