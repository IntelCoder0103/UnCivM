package com.unciv.ui.components.tilegroups

import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.UncivGame
import com.unciv.dev.FontDesktop
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.map.HexCoord
import com.unciv.models.tilesets.TileSetCache
import com.unciv.models.tilesets.TileSetConfig
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.tilegroups.layers.TileLayerTerrain
import com.unciv.ui.components.tilegroups.layers.TileLayerUnitSprite
import com.unciv.ui.images.ImageGetter
import com.unciv.view.GameView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-18: realistic units are "bit hard to identify cuz behind, there are trees terrain and resource" -
 *  picked look 2: on a tile with a unit the trees and the resource picture fade, and each unit has a soft shadow. */
@RunWith(GdxTestRunner::class)
class UnitReadabilityTest {
    private val testGame = TestGame()
    private val oldTileSet = UncivGame.Current.settings.tileSet
    private val oldUnitSet = UncivGame.Current.settings.unitSet
    private lateinit var civ: Civilization
    private val here = HexCoord(0, 0)

    @Before
    fun setUp() {
        Fonts.fontImplementation = FontDesktop()
        ImageGetter.setNewRuleset(testGame.ruleset)
        TileSetCache.loadTileSetConfigs()
        UncivGame.Current.settings.tileSet = "Realistic"
        UncivGame.Current.settings.unitSet = "Realistic"
        testGame.makeHexagonalMap(2)
        civ = testGame.addCiv()
    }

    @After
    fun tearDown() {
        UncivGame.Current.settings.tileSet = oldTileSet
        UncivGame.Current.settings.unitSet = oldUnitSet
    }

    private fun group(): Pair<TileGroup, GameView> {
        val gameView = GameView(testGame.gameInfo, civ)
        val group = TileGroup(gameView.tileMapView.getTile(testGame.getTile(here)), TileSetStrings())
        group.update(gameView.civView)
        return group to gameView
    }

    private fun TileGroup.image(name: String): Image = layerTerrain.tileBaseImages.first { it.name.substringAfterLast('/').startsWith(name) }

    @Test
    fun aTilesetFadesNothingUnlessItSaysSo() {
        assertEquals(1f, TileSetConfig().fadeBehindUnits, 0f)
        val set = TileSetConfig().apply { fadeBehindUnits = 0.35f }
        assertEquals(0.35f, set.clone().fadeBehindUnits, 0f)
        assertEquals(0.35f, TileSetConfig().apply { updateConfig(set) }.fadeBehindUnits, 0f)
        assertEquals(0.35f, TileSetCache["Realistic"]!!.config.fadeBehindUnits, 0f)
    }

    @Test
    fun treesAndTheResourceAreWhatFadesNotHillsOrGround() {
        val features = listOf("Hill", "Forest")
        assertTrue(TileLayerTerrain.fadesBehindUnit("TileSets/Realistic/Tiles/Forest", features, "Cattle"))
        assertTrue(TileLayerTerrain.fadesBehindUnit("TileSets/Realistic/Tiles/ForestGH", features, "Cattle"))
        assertTrue(TileLayerTerrain.fadesBehindUnit("TileSets/Realistic/Tiles/Cattle", features, "Cattle"))
        assertFalse(TileLayerTerrain.fadesBehindUnit("TileSets/Realistic/Tiles/Hill", features, "Cattle")) // matters for defence
        assertFalse(TileLayerTerrain.fadesBehindUnit("TileSets/Realistic/Tiles/Grassland", features, "Cattle"))
        assertFalse(TileLayerTerrain.fadesBehindUnit("TileSets/Realistic/Tiles/Pasture", features, null))
    }

    @Test
    fun theForestFadesWhileAUnitStandsInIt() {
        testGame.setTileTerrainAndFeatures(here, "Grassland", "Forest")
        testGame.addUnit("Warrior", civ, testGame.getTile(here))
        val (group, _) = group()
        assertEquals(0.35f, group.image("Forest").color.a, 0.001f)
        assertEquals(1f, group.layerTerrain.tileBaseImages.first().color.a, 0f) // the ground stays
    }

    @Test
    fun theResourceFadesUnderAUnit() {
        testGame.setTileTerrainAndFeatures(here, "Grassland")
        testGame.getTile(here).setTileResource("Cattle")
        testGame.addUnit("Warrior", civ, testGame.getTile(here))
        val (group, _) = group()
        assertEquals(0.35f, group.image("Cattle").color.a, 0.001f)
    }

    @Test
    fun aForestNextToAUnitIsNotFaded() {
        testGame.setTileTerrainAndFeatures(here, "Grassland", "Forest")
        testGame.addUnit("Warrior", civ, testGame.getTile(HexCoord(1, 0))) // so the forest is seen
        val (group, _) = group()
        assertEquals(1f, group.image("Forest").color.a, 0f)
    }

    @Test
    fun theForestComesBackWhenTheUnitLeaves() {
        testGame.setTileTerrainAndFeatures(here, "Grassland", "Forest")
        val unit = testGame.addUnit("Warrior", civ, testGame.getTile(here))
        val (group, gameView) = group()
        unit.destroy()
        group.update(gameView.civView)
        assertEquals(1f, group.image("Forest").color.a, 0f)
    }

    @Test
    fun otherTilesetsDoNotFade() {
        UncivGame.Current.settings.tileSet = "Modern"
        testGame.setTileTerrainAndFeatures(here, "Grassland", "Forest")
        testGame.addUnit("Warrior", civ, testGame.getTile(here))
        val (group, _) = group()
        assertTrue(group.layerTerrain.tileBaseImages.all { it.color.a == 1f })
    }

    @Test
    fun aRealisticUnitStandsOnASoftDarkShadow() {
        testGame.addUnit("Warrior", civ, testGame.getTile(here))
        val (group, _) = group()
        val slot = group.layerUnitArt.getSpriteSlot(group.tileView.militaryUnit!!)!!
        val shadow = slot.spriteGroup.children.first() as Image
        assertTrue(shadow.name.endsWith("Warrior-shadow"))
        assertEquals(0f, shadow.color.r + shadow.color.g + shadow.color.b, 0f)
        assertEquals(TileLayerUnitSprite.SHADOW_ALPHA, shadow.color.a, 0f)
    }

    @Test
    fun theShadowTurnsWithTheUnit() {
        val unit = testGame.addUnit("Warrior", civ, testGame.getTile(here))
        unit.facingLeft = true
        val (group, _) = group()
        val images = group.layerUnitArt.getSpriteSlot(group.tileView.militaryUnit!!)!!.spriteGroup.children
        assertTrue(images.all { it.scaleX < 0f })
    }

    @Test
    fun unitsWithoutAShadowPictureHaveNone() {
        UncivGame.Current.settings.unitSet = "Modern"
        testGame.addUnit("Warrior", civ, testGame.getTile(here))
        val (group, _) = group()
        val images = group.layerUnitArt.getSpriteSlot(group.tileView.militaryUnit!!)!!.spriteGroup.children
        assertTrue(images.none { (it.name ?: "").endsWith("-shadow") })
    }
}
