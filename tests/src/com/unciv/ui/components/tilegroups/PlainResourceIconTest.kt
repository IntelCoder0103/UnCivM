package com.unciv.ui.components.tilegroups

import com.badlogic.gdx.graphics.Color
import com.unciv.UncivGame
import com.unciv.dev.FontDesktop
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.map.HexCoord
import com.unciv.models.tilesets.TileSetCache
import com.unciv.models.tilesets.TileSetConfig
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.images.PortraitResource
import com.unciv.view.GameView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-18 on the mock-up's resource icons ("small white circles with black symbols"): "can we do this?" */
@RunWith(GdxTestRunner::class)
class PlainResourceIconTest {
    private val testGame = TestGame()
    private val oldTileSet = UncivGame.Current.settings.tileSet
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

    @After
    fun tearDown() {
        UncivGame.Current.settings.tileSet = oldTileSet
    }

    private fun icon(tileSet: String): PortraitResource {
        UncivGame.Current.settings.tileSet = tileSet
        val gameView = GameView(testGame.gameInfo, civ)
        val group = TileGroup(gameView.tileMapView.getTile(testGame.getTile(here)), TileSetStrings())
        group.update(gameView.civView)
        return group.layerResource.getResourceIcon() as PortraitResource
    }

    @Test
    fun aTilesetKeepsTodaysIconsUnlessItSaysSo() {
        assertFalse(TileSetConfig().plainResourceIcons)
        assertEquals(1f, TileSetConfig().resourceIconScale, 0f)
        val set = TileSetConfig().apply { plainResourceIcons = true; resourceIconScale = 0.5f }
        assertTrue(set.clone().plainResourceIcons)
        assertEquals(0.5f, set.clone().resourceIconScale, 0f)
        val updated = TileSetConfig().apply { updateConfig(set) }
        assertTrue(updated.plainResourceIcons)
        assertEquals(0.5f, updated.resourceIconScale, 0f)
        assertTrue(TileSetCache["Realistic"]!!.config.plainResourceIcons)
    }

    @Test
    fun realisticResourceIconsAreSmallWhiteCircles() {
        val icon = icon("Realistic")
        assertEquals(Color.WHITE, icon.innerTint)
        val scale = TileSetCache["Realistic"]!!.config.resourceIconScale
        assertTrue(scale < 1f)
        assertEquals(20f * scale + icon.borderSize, icon.width, 0.01f)
    }

    @Test
    fun otherTilesetsKeepTheColouredIcons() {
        val icon = icon("Modern")
        assertNotEquals(Color.WHITE, icon.innerTint) // Cattle is a bonus resource: its type colour
        assertEquals(22f, icon.width, 0.01f)
    }
}
