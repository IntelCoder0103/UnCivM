package com.unciv.ui.components.tilegroups

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Matrix4
import com.unciv.dev.FontDesktop
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.map.HexCoord
import com.unciv.models.tilesets.TileSetCache
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.tilegroups.layers.TileLayerUnitFlag
import com.unciv.ui.components.widgets.UnitIconGroup
import com.unciv.ui.images.ImageGetter
import com.unciv.view.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.atLeastOnce
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/** Owner 2026-12-18: "can you make this stays same size when zoom in? currently it is getting bigger as zoom in" -
 *  the round unit badges keep their screen size when the map is zoomed in. */
@RunWith(GdxTestRunner::class)
class UnitFlagZoomTest {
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
        testGame.addUnit("Warrior", civ, testGame.getTile(here))
    }

    private fun group(): Pair<TileGroup, GameView> {
        val gameView = GameView(testGame.gameInfo, civ)
        val group = TileGroup(gameView.tileMapView.getTile(testGame.getTile(here)), TileSetStrings())
        group.update(gameView.civView)
        return group to gameView
    }

    private fun TileGroup.flag(): UnitIconGroup = layerUnitFlag.getIcon(tileView.militaryUnit!!)!!

    @Test
    fun zoomedInBadgesGrowOnlyABit() { // owner 2026-12-18: fixed size "looks too small on zoom in" - "make it bit bigger"
        val onScreen = { zoom: Float -> zoom * TileLayerUnitFlag.flagScaleForZoom(zoom) }
        assertEquals(1.32f, onScreen(2f), 0.01f)
        assertEquals(1.74f, onScreen(4f), 0.01f)
        assertEquals(1f, TileLayerUnitFlag.flagScaleForZoom(1f), 0f)
        assertEquals(1f, TileLayerUnitFlag.flagScaleForZoom(0.5f), 0f) // zoomed out: the badges shrink with the map, as before
    }

    @Test
    fun aScaledBadgeShrinksAboutItsMiddle() {
        val (group, _) = group()
        val flag = group.flag()
        val middleX = flag.x + flag.width / 2
        val middleY = flag.y + flag.height / 2
        group.layerUnitFlag.setFlagScale(0.5f)
        assertTrue(flag.isTransform)
        assertEquals(0.5f, flag.scaleX, 0f)
        assertEquals(0.5f, flag.scaleY, 0f)
        assertEquals(middleX, flag.x + flag.originX, 0.001f)
        assertEquals(middleY, flag.y + flag.originY, 0.001f)
    }

    @Test
    fun aBadgeMadeAfterZoomingKeepsTheScale() {
        val (group, gameView) = group()
        group.layerUnitFlag.setFlagScale(0.5f)
        group.update(gameView.civView) // makes new badges
        assertEquals(0.5f, group.flag().scaleX, 0f)
        assertTrue(group.flag().isTransform)
    }

    @Test
    fun atNormalZoomBadgesAreNotTransformed() {
        val (group, _) = group()
        group.layerUnitFlag.setFlagScale(0.5f)
        group.layerUnitFlag.setFlagScale(1f)
        assertEquals(1f, group.flag().scaleX, 0f)
        assertFalse(group.flag().isTransform) // saves drawing time, like the city buttons
    }

    private fun recordingBatch(): Batch = mock(Batch::class.java).also { `when`(it.transformMatrix).thenReturn(Matrix4()) }

    @Test
    fun aScaledBadgeIsReallyDrawnScaled() { // it was drawn at the map's corner: NonTransformGroup skipped the transform
        val (group, _) = group()
        group.layerUnitFlag.setFlagScale(0.5f)
        val batch = recordingBatch()
        group.flag().draw(batch, 1f)
        verify(batch, atLeastOnce()).transformMatrix = any(Matrix4::class.java) // set, then reset
    }

    @Test
    fun anUnscaledBadgeIsDrawnWithoutATransform() {
        val (group, _) = group()
        val batch = recordingBatch()
        group.flag().draw(batch, 1f)
        verify(batch, never()).transformMatrix = any(Matrix4::class.java)
    }
}
