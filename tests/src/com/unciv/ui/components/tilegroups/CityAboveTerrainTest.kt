package com.unciv.ui.components.tilegroups

import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.UncivGame
import com.unciv.dev.FontDesktop
import com.unciv.models.tilesets.TileSetCache
import com.unciv.models.tilesets.TileSetConfig
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.tilegroups.layers.BordersMapLayer
import com.unciv.ui.components.tilegroups.layers.FeaturesMapLayer
import com.unciv.ui.components.tilegroups.layers.TerrainMapLayer
import com.unciv.ui.components.tilegroups.layers.TileLayerTerrain
import com.unciv.ui.components.widgets.ZoomableScrollPane
import com.unciv.ui.images.ImageGetter
import com.unciv.view.TileMapView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-16: "currently image is showing big city but tile is small so looks bit not natural.. can we make
 *  city overflow the tile size?" - picked 1.5x. A tileset names images (City center) that are drawn in their own map
 *  layer above every tile's ground, so the part reaching into the tiles in front is not covered by their ground. */
@RunWith(GdxTestRunner::class)
class CityAboveTerrainTest {
    private val testGame = TestGame()
    private val oldTileSet = UncivGame.Current.settings.tileSet
    private lateinit var civ: com.unciv.logic.civilization.Civilization

    @Before
    fun setUp() {
        Fonts.fontImplementation = FontDesktop()
        ImageGetter.setNewRuleset(testGame.ruleset)
        TileSetCache.loadTileSetConfigs()
        UncivGame.Current.settings.tileSet = "Realistic"
        testGame.makeHexagonalMap(4)
    }

    @After
    fun tearDown() {
        UncivGame.Current.settings.tileSet = oldTileSet
    }

    @Test
    fun theListIsTheTilesetsChoice() {
        assertTrue(TileSetConfig().drawnAboveTerrain.isEmpty())
        val set = TileSetConfig().apply { drawnAboveTerrain.add("City center") }
        assertEquals(listOf("City center"), set.clone().drawnAboveTerrain)
        assertEquals(listOf("City center"), TileSetConfig().apply { updateConfig(set) }.drawnAboveTerrain)
    }

    @Test
    fun realisticDrawsCitiesAboveTheGroundAtOneAndAHalf() {
        val config = TileSetCache["Realistic"]!!.config
        assertTrue(config.drawnAboveTerrain.contains("City center"))
        assertEquals(1.5f, config.tileScales["City center"]!!, 0f) // the era images are looked up from this name
    }

    @Test
    fun onlyTheNamedImagesAreRaised() {
        val raised = listOf("City center")
        assertTrue(TileLayerTerrain.isDrawnAboveTerrain("TileSets/Realistic/Tiles/City center", raised))
        assertTrue(TileLayerTerrain.isDrawnAboveTerrain("TileSets/Modern/Tiles/City center", raised))
        assertFalse(TileLayerTerrain.isDrawnAboveTerrain("TileSets/Realistic/Tiles/Grassland", raised))
        assertFalse(TileLayerTerrain.isDrawnAboveTerrain("TileSets/Realistic/Tiles/City ruins", raised))
        assertFalse(TileLayerTerrain.isDrawnAboveTerrain("TileSets/Realistic/Tiles/City center", emptyList<String>()))
    }

    /** Owner 2026-12-16: "so let's just draw capital look for modern and industral era, skip other eras" - a capital
     *  shows `<town>-Capital` where the tileset has it, its era's ordinary town everywhere else. */
    @Test
    fun aCapitalUsesItsOwnTownWhereThereIsOne() {
        val town = "TileSets/Realistic/Tiles/City center-Africa-Modern era"
        val painted = setOf(town, "$town-Capital")
        assertEquals("$town-Capital", TileLayerTerrain.capitalOrTown(town, isCapital = true) { it in painted })
        assertEquals(town, TileLayerTerrain.capitalOrTown(town, isCapital = false) { it in painted })
        val ancient = "TileSets/Realistic/Tiles/City center-Africa-Ancient era"     // no capital painted for this era
        assertEquals(ancient, TileLayerTerrain.capitalOrTown(ancient, isCapital = true) { it == ancient })
        val grass = "TileSets/Realistic/Tiles/Grassland"                           // only towns have capitals
        assertEquals(grass, TileLayerTerrain.capitalOrTown(grass, isCapital = true) { true })
    }

    private fun cityGroups(): Pair<List<TileGroup>, TileGroupMap<TileGroup>> {
        civ = testGame.addCiv()
        testGame.addCity(civ, testGame.getTile(0, 0))
        testGame.addCity(civ, testGame.getTile(3, 0))
        val view = TileMapView(testGame.tileMap, viewer = null)
        val strings = TileSetStrings()
        val groups = testGame.tileMap.values.map { TileGroup(view.getTile(it), strings) }
        val map = TileGroupMap(ZoomableScrollPane(), groups)
        for (group in groups) group.update(null)
        return groups to map
    }

    @Test
    fun theCityImageLeavesTheTerrainLayer() {
        val (groups, _) = cityGroups()
        val city = groups.first { it.tileView.isCityCenter() }
        assertTrue(city.layerTerrain.tileBaseImages.none { it.name.endsWith("City center") })
        assertEquals(1, city.layerTerrain.raisedImages.size)
        assertTrue(city.layerTerrain.raisedImages.first().name.contains("City center"))
    }

    @Test
    fun theCityIsDrawnAfterAllGroundAndBeforeBorders() {
        val (groups, map) = cityGroups()
        val city = groups.first { it.tileView.isCityCenter() }.layerTerrain.raisedImages.first()
        val layers = map.children.toList()
        val cityLayer = layers.indexOf(city.parent)
        assertTrue(cityLayer > layers.indexOfFirst { it is TerrainMapLayer })
        assertTrue(cityLayer > layers.indexOfFirst { it is FeaturesMapLayer })
        assertTrue(cityLayer < layers.indexOfFirst { it is BordersMapLayer })
        assertEquals(1.5f, city.scaleX, 0f)
    }

    @Test
    fun citiesFurtherBackAreDrawnFirst() {
        val (groups, _) = cityGroups()
        val cities = groups.filter { it.tileView.isCityCenter() }.map { it.layerTerrain.raisedImages.first() }
        val back = cities.maxBy { it.y }
        val front = cities.minBy { it.y }
        val layer = back.parent
        assertTrue(layer.children.indexOf(back, true) < layer.children.indexOf(front, true))
    }

    @Test
    fun aCityFoundedLaterBehindAnotherIsStillDrawnFirst() {
        val (groups, _) = cityGroups()
        val front = groups.filter { it.tileView.isCityCenter() }.map { it.layerTerrain.raisedImages.first() }.minBy { it.y }
        val backGroup = groups.filter { !it.tileView.isCityCenter() }.maxBy { it.y }
        testGame.addCity(civ, backGroup.tileView.position().let { testGame.getTile(it.x, it.y) })
        backGroup.update(null)
        val back = backGroup.layerTerrain.raisedImages.first()
        val layer = front.parent
        assertTrue(back.parent === layer)
        assertTrue(layer.children.indexOf(back, true) < layer.children.indexOf(front, true))
    }
}
