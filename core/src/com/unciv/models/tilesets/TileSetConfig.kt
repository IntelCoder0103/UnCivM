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
    /** Tile images (by name, e.g. `City center`) drawn in their own map layer above every tile's ground, roads and light
     *  instead of with their own tile's terrain, so that, scaled up with [tileScales], they can reach into the tiles in
     *  front without those tiles' ground covering them. */
    var drawnAboveTerrain: ArrayList<String> = ArrayList()
    /** Opacity of a tile's trees (its features, except hills) and resource picture while a unit stands on it, so
     *  the unit stands out from them; 1 = not faded. Owner 2026-12-18 picked 0.35 for Realistic. */
    var fadeBehindUnits = 1f
    /** Resource icons on the map as small white circles with the black symbol, without the resource type's colour
     *  (owner 2026-12-18, from the Realistic mock-up: "can we do this?") */
    var plainResourceIcons = false
    /** Size of the resource icons on the map against today's */
    var resourceIconScale = 1f
    /** As a unit set: how far the nation colours that tint its unit pictures are lifted toward full brightness, hue and
     *  colour strength kept (0 = the nation's own colours). Owner 2026-12-18 picked 0.3 for Realistic: shaded cloth in
     *  the dark nation colours looked almost black. Nation colours elsewhere are untouched. */
    var unitColourLift = 0f
    /** Owner 2026-12-18: the online world map's natural ground painted realistic, each player's hex showing their own
     *  capital picture, and a border only on my lands and my vassals (WorldLook.Realistic) */
    var realisticWorldMap = false
    /** Owner 2026-12-18: rounded country borders - a rounded inner corner bulges past the hex's edge, so the border
     *  pieces reach this share of their width below it (TileLayerBorders.reachPastEdge) */
    var borderOverhang = 0f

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
        toReturn.drawnAboveTerrain.addAll(drawnAboveTerrain)
        toReturn.fadeBehindUnits = fadeBehindUnits
        toReturn.plainResourceIcons = plainResourceIcons
        toReturn.resourceIconScale = resourceIconScale
        toReturn.unitColourLift = unitColourLift
        toReturn.realisticWorldMap = realisticWorldMap
        toReturn.borderOverhang = borderOverhang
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
        fadeBehindUnits = other.fadeBehindUnits
        plainResourceIcons = other.plainResourceIcons
        resourceIconScale = other.resourceIconScale
        unitColourLift = other.unitColourLift
        realisticWorldMap = other.realisticWorldMap
        borderOverhang = other.borderOverhang
        for (name in other.drawnAboveTerrain) if (name !in drawnAboveTerrain) drawnAboveTerrain.add(name)
        for ((tileString, scale) in other.tileScales) {
            tileScales[tileString] = scale
        }
        for ((tileSetString, renderOrder) in other.ruleVariants) {
            ruleVariants[tileSetString] = renderOrder
        }
    }
}
