package com.unciv.ui.screens.mainmenuscreen

import com.badlogic.gdx.math.Rectangle
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.dev.FontDesktop
import com.unciv.json.json
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.MapShape
import com.unciv.logic.map.MapSize
import com.unciv.logic.map.MapType
import com.unciv.logic.map.mapgenerator.MapResourceSetting
import com.unciv.models.tilesets.TileSetCache
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.tilegroups.TileGroup
import com.unciv.ui.components.tilegroups.TileGroupMap
import com.unciv.ui.components.tilegroups.TileSetStrings
import com.unciv.ui.components.widgets.ZoomableScrollPane
import com.unciv.ui.images.ImageGetter
import com.unciv.view.TileMapView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

/** Owner 2026-12-17: "can we update main menu background minimap to include resources, and town images in various
 *  era/region?" - the menu map gets a few towns, each a random region and era (sometimes a capital), and abundant
 *  resources. The towns exist only on the menu: nothing is saved and real games do not change. */
@RunWith(GdxTestRunner::class)
class MenuTownsTest {
    private val testGame = TestGame()
    private val oldTileSet = UncivGame.Current.settings.tileSet
    private val tiles = "TileSets/Realistic/Tiles/"
    private val center = tiles + Constants.cityCenter

    @Before
    fun setUp() {
        Fonts.fontImplementation = FontDesktop()
        ImageGetter.setNewRuleset(testGame.ruleset)
        TileSetCache.loadTileSetConfigs()
        UncivGame.Current.settings.tileSet = "Realistic"
        testGame.makeHexagonalMap(8, Constants.grassland)
    }

    @After
    fun tearDown() {
        UncivGame.Current.settings.tileSet = oldTileSet
    }

    @Test
    fun theTownsAreTheTilesetsRegionAndEraPictures() {
        val names = setOf(center, "$center-Africa-Ancient era", "$center-Africa-Modern era",
            "$center-Africa-Modern era-Capital", "$center-Modern era", tiles + "Grassland",
            "TileSets/Modern/Tiles/City center-Africa-Ancient era")
        assertEquals(listOf("$center-Africa-Ancient era", "$center-Africa-Modern era", "$center-Modern era"),
            MenuTowns.townImages(names, center))
    }

    @Test
    fun aTilesetWithOneTownPictureShowsThatOne() {
        assertEquals(listOf(center), MenuTowns.townImages(setOf(center, tiles + "Grassland"), center))
        assertEquals(emptyList<String>(), MenuTowns.townImages(setOf(tiles + "Grassland"), center))
    }

    @Test
    fun aFewTownsForTheMenuMap() {
        assertEquals(4, MenuTowns.townCount(20))
        assertEquals(6, MenuTowns.townCount(150))
        assertEquals(8, MenuTowns.townCount(600))
    }

    @Test
    fun townsStandOnOpenLandFarApart() {
        for (x in -8..8) testGame.setTileTerrain(HexCoord(x, 0), Constants.ocean)
        testGame.setTileTerrain(HexCoord(2, 3), Constants.mountain)
        testGame.getTile(3, 3).naturalWonder = "Mount Fuji"
        val picked = MenuTowns.pickTownTiles(testGame.tileMap, 8, Random(7))
        assertTrue(picked.size >= 4)
        for (tile in picked) {
            assertTrue(tile.isLand && !tile.isImpassible() && tile.naturalWonder == null)
            for (other in picked) if (other !== tile) assertTrue(tile.aerialDistanceTo(other) >= MenuTowns.SPACING)
        }
    }

    /** Owner 2026-12-17: "avoid placing towns on snow tile, it doesn't look fit" */
    @Test
    fun noTownsOnSnow() {
        for (tile in testGame.tileMap.values) if (tile.position.y % 2 == 0) testGame.setTileTerrain(tile.position, Constants.snow)
        val picked = MenuTowns.pickTownTiles(testGame.tileMap, 8, Random(5))
        assertTrue(picked.isNotEmpty())
        assertTrue(picked.none { it.baseTerrain == Constants.snow })
    }

    /** Owner 2026-12-17: keep the towns out from under the menu's buttons */
    @Test
    fun townsOnlyWhereTheyAreAllowed() {
        val picked = MenuTowns.pickTownTiles(testGame.tileMap, 8, Random(6)) { it.position.x > 0 }
        assertTrue(picked.isNotEmpty())
        assertTrue(picked.all { it.position.x > 0 })
        val placed = MenuTowns.placeTowns(testGame.tileMap, listOf("$center-Africa-Ancient era"), { false }, Random(6),
            allowed = { it.position.x > 0 })
        assertTrue(placed.isNotEmpty() && placed.all { it.position.x > 0 })
    }

    @Test
    fun aTownMustNotReachUnderAButton() {
        val button = Rectangle(100f, 100f, 300f, 80f)
        // the town picture is 1.5 times its 50 px tile, so it reaches 12.5 px past each side
        assertEquals(Rectangle(-12.5f, -12.5f, 75f, 75f), MenuTowns.townArea(Rectangle(0f, 0f, 50f, 50f)))
        assertTrue(MenuTowns.isClear(Rectangle(0f, 0f, 50f, 50f), listOf(button)))
        assertFalse(MenuTowns.isClear(Rectangle(200f, 120f, 50f, 50f), listOf(button)))   // right under it
        assertFalse(MenuTowns.isClear(Rectangle(40f, 100f, 50f, 50f), listOf(button)))    // its picture reaches in
        assertTrue(MenuTowns.isClear(Rectangle(30f, 100f, 50f, 50f), listOf(button)))     // just clear
        assertTrue(MenuTowns.isClear(Rectangle(200f, 120f, 50f, 50f), emptyList()))
        assertFalse(MenuTowns.isClear(Rectangle(30f, 100f, 50f, 50f), listOf(button), scale = 2f))  // a wider reach
    }

    @Test
    fun aTownTileLosesItsForestAndResourceLikeARealCity() {
        for (tile in testGame.tileMap.values) {
            tile.setTerrainFeatures(listOf(Constants.hill, Constants.forest))
            tile.setTileResource("Wheat")
        }
        val towns = MenuTowns.placeTowns(testGame.tileMap, listOf("$center-Africa-Ancient era"), { false }, Random(1))
        assertTrue(towns.isNotEmpty())
        for (tile in towns) {
            assertEquals(listOf(Constants.hill), tile.terrainFeatures)    // as founding a city: forest goes, hill stays
            assertNull(tile.resource)
            assertEquals("$center-Africa-Ancient era", tile.decorativeTownImage)
        }
        assertTrue(testGame.tileMap.values.filter { it !in towns }.all { it.decorativeTownImage == null })
    }

    @Test
    fun capitalsOnlyWhereTheTilesetPaintsOne() {
        val modern = "$center-Africa-Modern era"
        val ancient = "$center-Africa-Ancient era"
        val painted = setOf("$modern-Capital")
        val always = MenuTowns.placeTowns(testGame.tileMap, listOf(modern), { it in painted }, Random(2), capitalChance = 1f)
        assertTrue(always.all { it.decorativeTownImage == "$modern-Capital" })
        testGame.makeHexagonalMap(8, Constants.grassland)
        val noCapital = MenuTowns.placeTowns(testGame.tileMap, listOf(ancient), { it in painted }, Random(2), capitalChance = 1f)
        assertTrue(noCapital.all { it.decorativeTownImage == ancient })
        testGame.makeHexagonalMap(8, Constants.grassland)
        val never = MenuTowns.placeTowns(testGame.tileMap, listOf(modern), { it in painted }, Random(2), capitalChance = 0f)
        assertTrue(never.all { it.decorativeTownImage == modern })
    }

    @Test
    fun noTownPicturesMeansNoTowns() {
        assertTrue(MenuTowns.placeTowns(testGame.tileMap, emptyList(), { true }, Random(3)).isEmpty())
        assertTrue(testGame.tileMap.values.all { it.decorativeTownImage == null })
    }

    @Test
    fun theTownPictureIsNeverSaved() {
        val tile = testGame.getTile(0, 0)
        tile.decorativeTownImage = "$center-Africa-Modern era"
        assertFalse(json().toJson(tile).contains("Africa"))
    }

    @Test
    fun theMenuMapHasAbundantResources() {
        val parameters = MenuTowns.backgroundMapParameters(MapSize(20, 14))
        assertEquals(MapResourceSetting.abundant.label, parameters.mapResources)
        assertEquals(MapShape.rectangular, parameters.shape)
        assertEquals(MapType.pangaea, parameters.type)
        assertEquals(20, parameters.mapSize.width)
    }

    @Test
    fun aMenuTownIsDrawnAboveTheGroundLikeACity() {
        val town = "$center-Africa-Modern era"
        assertTrue(ImageGetter.imageExists(town))
        testGame.getTile(0, 0).decorativeTownImage = town
        val view = TileMapView(testGame.tileMap, viewer = null)
        val groups = testGame.tileMap.values.map { TileGroup(view.getTile(it), TileSetStrings()) }
        TileGroupMap(ZoomableScrollPane(), groups)
        for (group in groups) group.update(null)
        val group = groups.first { it.tileView.position() == HexCoord(0, 0) }
        assertEquals(listOf(town), group.layerTerrain.raisedImages.map { it.name })
        assertEquals(1.5f, group.layerTerrain.raisedImages.first().scaleX, 0f)
        assertTrue(groups.filter { it !== group }.all { it.layerTerrain.raisedImages.isEmpty() })
    }
}
