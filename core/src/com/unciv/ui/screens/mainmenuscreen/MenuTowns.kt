package com.unciv.ui.screens.mainmenuscreen

import com.badlogic.gdx.math.Rectangle
import com.unciv.Constants
import com.unciv.logic.map.MapParameters
import com.unciv.logic.map.MapShape
import com.unciv.logic.map.MapSize
import com.unciv.logic.map.MapType
import com.unciv.logic.map.TileMap
import com.unciv.logic.map.mapgenerator.MapResourceSetting
import com.unciv.logic.map.tile.Tile
import kotlin.random.Random

/** The main menu's background map: abundant resources, and a few towns of random regions and eras (owner
 *  2026-12-17). The towns are only pictures ([Tile.decorativeTownImage]): no nation, no city, nothing saved. */
object MenuTowns {
    /** Least distance between two menu towns, in tiles */
    const val SPACING = 4
    /** How often a town shows its capital picture, where the tileset paints one */
    const val CAPITAL_CHANCE = 0.25f

    fun backgroundMapParameters(size: MapSize) = MapParameters().apply {
        shape = MapShape.rectangular
        mapSize = size
        type = MapType.pangaea
        temperatureintensity = .7f
        waterThreshold = -0.1f // mainly land, gets about 30% water
        mapResources = MapResourceSetting.abundant.label
    }

    /** The town pictures among [imageNames]: every "[cityCenterLocation]-<region>-<era>" (capitals left out, they
     *  are chosen in [placeTowns]), or the plain [cityCenterLocation] when the tileset paints only that one. */
    fun townImages(imageNames: Collection<String>, cityCenterLocation: String): List<String> {
        val variants = imageNames.filter { it.startsWith("$cityCenterLocation-") && !it.endsWith("-Capital") }.sorted()
        return variants.ifEmpty { if (cityCenterLocation in imageNames) listOf(cityCenterLocation) else emptyList() }
    }

    fun townCount(landTiles: Int) = (landTiles / 25).coerceIn(4, 8)

    // no snow: a town there "doesn't look fit" (owner 2026-12-17)
    private fun canHoldTown(tile: Tile) = tile.isLand && !tile.isImpassible() && tile.naturalWonder == null
        && tile.baseTerrain != Constants.snow

    /** Up to [count] open land tiles where [allowed], at least [SPACING] apart */
    fun pickTownTiles(tileMap: TileMap, count: Int, random: Random, allowed: (Tile) -> Boolean = { true }): List<Tile> {
        val picked = ArrayList<Tile>()
        for (tile in tileMap.values.filter { canHoldTown(it) && allowed(it) }.shuffled(random)) {
            if (picked.size >= count) break
            if (picked.all { it.aerialDistanceTo(tile) >= SPACING }) picked.add(tile)
        }
        return picked
    }

    /** Puts towns on [tileMap] with pictures from [images] (see [townImages]); a town shows its "-Capital" picture
     *  at [capitalChance] where [exists]; only on tiles [allowed] (the menu keeps them clear of its buttons). Like founding a city, the tile loses its resource and removable features. */
    fun placeTowns(tileMap: TileMap, images: List<String>, exists: (String) -> Boolean, random: Random,
                   capitalChance: Float = CAPITAL_CHANCE, allowed: (Tile) -> Boolean = { true }): List<Tile> {
        if (images.isEmpty()) return emptyList()
        val landTiles = tileMap.values.count(::canHoldTown)
        val towns = pickTownTiles(tileMap, townCount(landTiles), random, allowed)
        for (tile in towns) {
            val town = images.random(random)
            val capital = "$town-Capital"
            tile.decorativeTownImage = if (random.nextFloat() < capitalChance && exists(capital)) capital else town
            tile.setTileResource(null)
            tile.improvement = null
            tile.setTerrainFeatures(tile.terrainFeatures.filterNot { tile.ruleset.tileImprovements.containsKey("Remove $it") })
        }
        return towns
    }

    /** Where a town picture on a tile at [tileArea] reaches: it is drawn [scale] times the tile, about its centre */
    fun townArea(tileArea: Rectangle, scale: Float = 1.5f): Rectangle {
        val width = tileArea.width * scale
        val height = tileArea.height * scale
        return Rectangle(tileArea.x - (width - tileArea.width) / 2, tileArea.y - (height - tileArea.height) / 2, width, height)
    }

    /** True when a town on a tile at [tileArea], reaching [scale] times the tile, stays clear of every area in
     *  [covered] (the menu's buttons) */
    fun isClear(tileArea: Rectangle, covered: List<Rectangle>, scale: Float = 1.5f): Boolean {
        val town = townArea(tileArea, scale)
        return covered.none { it.overlaps(town) }
    }
}
