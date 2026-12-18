package com.unciv.ui.components.tilegroups

import com.badlogic.gdx.graphics.Color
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
import com.unciv.ui.components.tilegroups.layers.TileLayerUnitSprite
import com.unciv.ui.images.ImageGetter
import com.unciv.view.GameView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-18: units look dark "because of nation color, can we use a bit lighter color - for tinting";
 *  picked 30 % lighter. Only the colours tinting the unit pictures change, not the nation's colours elsewhere. */
@RunWith(GdxTestRunner::class)
class UnitColourLiftTest {
    private val testGame = TestGame()
    private val oldUnitSet = UncivGame.Current.settings.unitSet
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
    }

    @After
    fun tearDown() {
        UncivGame.Current.settings.unitSet = oldUnitSet
        UncivGame.Current.settings.tileSet = oldTileSet
    }

    @Test
    fun aUnitSetLiftsNothingUnlessItSaysSo() {
        assertEquals(0f, TileSetConfig().unitColourLift, 0f)
        val set = TileSetConfig().apply { unitColourLift = 0.3f }
        assertEquals(0.3f, set.clone().unitColourLift, 0f)
        assertEquals(0.3f, TileSetConfig().apply { updateConfig(set) }.unitColourLift, 0f)
        assertEquals(0.3f, TileSetCache["Realistic"]!!.config.unitColourLift, 0f)
    }

    @Test
    fun aDarkColourGetsLighterButKeepsItsHueAndStrength() {
        val darkRed = Color(118 / 255f, 8 / 255f, 12 / 255f, 1f)
        val lifted = TileLayerUnitSprite.lifted(darkRed, 0.3f)
        val brightness = 118 / 255f + (1 - 118 / 255f) * 0.3f
        assertEquals(brightness, lifted.r, 0.001f)
        assertEquals(8f / 118f * brightness, lifted.g, 0.001f) // the same ratios: same hue and colour strength
        assertEquals(12f / 118f * brightness, lifted.b, 0.001f)
        assertEquals(1f, lifted.a, 0f)
    }

    @Test
    fun blackBecomesGrey() { // city-states' outer colour
        val lifted = TileLayerUnitSprite.lifted(Color.BLACK, 0.3f)
        assertEquals(Color(0.3f, 0.3f, 0.3f, 1f), lifted)
    }

    @Test
    fun noLiftKeepsTheColour() {
        val c = Color(0.2f, 0.4f, 0.6f, 1f)
        assertEquals(c, TileLayerUnitSprite.lifted(c, 0f))
    }

    private fun teamLayer(unitSet: String): Image {
        UncivGame.Current.settings.unitSet = unitSet
        UncivGame.Current.settings.tileSet = "Realistic"
        testGame.addUnit("Musketman", civ, testGame.getTile(here))
        val gameView = GameView(testGame.gameInfo, civ)
        val group = TileGroup(gameView.tileMapView.getTile(testGame.getTile(here)), TileSetStrings())
        group.update(gameView.civView)
        val images = group.layerUnitArt.getSpriteSlot(group.tileView.militaryUnit!!)!!.spriteGroup.children
        return images.last() as Image // shadow, picture, -1, -2
    }

    @Test
    fun realisticUnitsAreTintedWithTheLighterColour() {
        val layer = teamLayer("Realistic")
        assertEquals(TileLayerUnitSprite.lifted(civ.nation.getOuterColor(), 0.3f), layer.color)
    }

    @Test
    fun otherUnitSetsKeepTheNationColour() {
        val layer = teamLayer("Modern")
        assertEquals(Color(civ.nation.getOuterColor()), layer.color)
    }
}
