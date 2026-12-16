package com.unciv.ui.components.tilegroups

import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.UncivGame
import com.unciv.dev.FontDesktop
import com.unciv.logic.civilization.Civilization
import com.unciv.models.tilesets.TileSetCache
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.images.ImageGetter
import com.unciv.view.GameView
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-15: a unit that moved left is drawn mirrored (Modern art faces right) */
@RunWith(GdxTestRunner::class)
class UnitSpriteFacingTest {
    private val testGame = TestGame()
    private lateinit var civ: Civilization

    @Before
    fun setUp() {
        Fonts.fontImplementation = FontDesktop()
        ImageGetter.setNewRuleset(testGame.ruleset)
        TileSetCache.loadTileSetConfigs()
        UncivGame.Current.settings.unitSet = "Modern"
        testGame.makeHexagonalMap(3)
        civ = testGame.addCiv()
    }

    private fun drawnScaleX(facingLeft: Boolean): Float {
        val unit = testGame.addUnit("Cannon", civ, testGame.getTile(0, 0))
        unit.facingLeft = facingLeft
        val gameView = GameView(testGame.gameInfo, civ)
        val tileMapView = gameView.tileMapView
        val group = TileGroup(tileMapView.getTile(unit.getTile()), TileSetStrings())
        group.update(gameView.civView)
        val slot = group.layerUnitArt.getSpriteSlot(group.tileView.militaryUnit!!)!!
        unit.destroy()
        return (slot.spriteGroup.children.first() as Image).scaleX
    }

    @Test
    fun aUnitFacingLeftIsDrawnMirrored() {
        assertTrue(drawnScaleX(facingLeft = true) < 0f)
    }

    @Test
    fun aUnitFacingRightIsDrawnAsPainted() {
        assertTrue(drawnScaleX(facingLeft = false) > 0f)
    }
}
