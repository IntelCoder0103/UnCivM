package com.unciv.ui.components.tilegroups

import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Group
import com.unciv.dev.FontDesktop
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.map.HexCoord
import com.unciv.models.tilesets.TileSetCache
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.tilegroups.layers.TileLayerResource
import com.unciv.ui.components.tilegroups.layers.TileLayerUnitFlag
import com.unciv.ui.images.ImageGetter
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-18: "update resource badges resize relatively when zoom in out" - resource icons follow the unit
 *  badges ([com.unciv.ui.components.tilegroups.layers.TileLayerUnitFlag.flagScaleForZoom]). */
@RunWith(GdxTestRunner::class)
class ResourceIconZoomTest {
    private val testGame = TestGame()
    private lateinit var civ: Civilization
    private val here = HexCoord(0, 0)

    @Before
    fun setUp() {
        Fonts.fontImplementation = FontDesktop()
        ImageGetter.setNewRuleset(testGame.ruleset)
        TileSetCache.loadTileSetConfigs()
        testGame.makeHexagonalMap(2)
        civ = testGame.addCiv()
        testGame.setTileTerrainAndFeatures(here, "Grassland")
        testGame.getTile(here).setTileResource("Cattle")
        testGame.addUnit("Warrior", civ, testGame.getTile(here)) // so the tile is seen
    }

    private fun group(): Pair<TileGroup, GameView> {
        val gameView = GameView(testGame.gameInfo, civ)
        val group = TileGroup(gameView.tileMapView.getTile(testGame.getTile(here)), TileSetStrings())
        group.update(gameView.civView)
        return group to gameView
    }

    private fun TileGroup.icon(): Group = layerResource.getResourceIcon() as Group

    @Test
    fun zoomedOutResourceIconsShrinkLessThanTheMap() { // owner 2026-12-18: "make it bit bigger, hard to see when zoom out"
        val onScreen = { zoom: Float -> zoom * TileLayerResource.iconScaleForZoom(zoom) }
        assertEquals(1f, TileLayerResource.iconScaleForZoom(1f), 0f)
        assertEquals(0.71f, onScreen(0.5f), 0.01f)
        assertEquals(0.5f, onScreen(0.25f), 0.01f)
        assertEquals(1.32f, onScreen(2f), 0.01f) // zoomed in: as the unit badges
        assertEquals(TileLayerUnitFlag.flagScaleForZoom(3f), TileLayerResource.iconScaleForZoom(3f), 0f)
    }

    @Test
    fun aScaledResourceIconShrinksAboutItsMiddle() {
        val (group, _) = group()
        val icon = group.icon()
        val middleX = icon.x + icon.width / 2
        val middleY = icon.y + icon.height / 2
        group.layerResource.setIconScale(0.5f)
        assertTrue(icon.isTransform)
        assertEquals(0.5f, icon.scaleX, 0f)
        assertEquals(0.5f, icon.scaleY, 0f)
        assertEquals(middleX, icon.x + icon.originX, 0.001f)
        assertEquals(middleY, icon.y + icon.originY, 0.001f)
    }

    @Test
    fun aResourceIconMadeAfterZoomingKeepsTheScale() {
        val (group, gameView) = group()
        group.layerResource.setIconScale(0.5f)
        val old = group.icon()
        testGame.getTile(here).setTileResource("Sheep") // a changed resource makes a new icon
        group.update(gameView.civView)
        assertTrue(old !== group.icon())
        group.update(gameView.civView)
        assertEquals(0.5f, group.icon().scaleX, 0f)
        assertTrue(group.icon().isTransform)
    }

    @Test
    fun atNormalZoomResourceIconsAreNotTransformed() {
        val (group, _) = group()
        group.layerResource.setIconScale(0.5f)
        group.layerResource.setIconScale(1f)
        assertEquals(1f, group.icon().scaleX, 0f)
        assertFalse(group.icon().isTransform) // saves drawing time
    }

    @Test
    fun theProvidedStarStaysOnTheIconsCorner() { // the star sits on the icon's top right; scaled about the same middle
        val icon = Group().apply { setBounds(100f, 100f, 20f, 20f) }
        val star = Group().apply { setBounds(115f, 115f, 12f, 12f) }
        val middleX = 110f
        val middleY = 110f
        val cornerBefore = Vector2(star.x + star.width, star.y + star.height).sub(middleX, middleY)
        TileLayerResource.scaleAbout(icon, middleX, middleY, 0.5f)
        TileLayerResource.scaleAbout(star, middleX, middleY, 0.5f)
        val corner = star.localToParentCoordinates(Vector2(star.width, star.height)).sub(middleX, middleY)
        assertEquals(cornerBefore.x * 0.5f, corner.x, 0.001f)
        assertEquals(cornerBefore.y * 0.5f, corner.y, 0.001f)
        assertEquals(0.5f, star.scaleX, 0f)
    }
}
