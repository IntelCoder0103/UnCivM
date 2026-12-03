package com.unciv.ui.components.tilegroups

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import com.unciv.models.tilesets.TileSetConfig
import com.unciv.ui.components.tilegroups.layers.LandscapeLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class LandscapeLightTest {
    private val scale = 0.8f * TileGroupMap.groupSize // TileGroupMap places hex (x, y) at hex2WorldCoords * scale

    @Test
    fun everyHexSitsInTheMiddleOfItsCell() {
        for (x in -7..7) for (y in -7..7) {
            val centre = HexMath.hex2WorldCoords(HexCoord(x, y)).scl(scale)
            val (column, row) = LandscapeLight.unwrappedCell(x, y)
            val cellX = column * LandscapeLight.CELL_WIDTH
            val cellY = row * LandscapeLight.CELL_HEIGHT + Math.floorMod(column, 2) * LandscapeLight.CELL_HEIGHT / 2
            assertTrue("($x,$y) x", abs(centre.x - cellX) < 0.01f)
            assertTrue("($x,$y) y", abs(centre.y - cellY) < 0.01f)
        }
    }

    @Test
    fun cellsAreTheLatticeSpacingSoTheyCoverTheMapWithoutOverlap() {
        val origin = HexMath.hex2WorldCoords(HexCoord(0, 0)).scl(scale)
        val above = HexMath.hex2WorldCoords(HexCoord(1, 1)).scl(scale)      // the hex straight above
        val upperRight = HexMath.hex2WorldCoords(HexCoord(0, 1)).scl(scale) // the next column
        assertEquals(LandscapeLight.CELL_HEIGHT, above.y - origin.y, 0.01f)
        assertEquals(LandscapeLight.CELL_WIDTH, upperRight.x - origin.x, 0.01f)
        assertEquals(LandscapeLight.CELL_HEIGHT / 2, upperRight.y - origin.y, 0.01f)
    }

    @Test
    fun differentHexesNeverShareACell() {
        val seen = HashSet<Pair<Int, Int>>()
        for (x in -9..9) for (y in -9..9) assertTrue(seen.add(LandscapeLight.unwrappedCell(x, y)))
    }

    @Test
    fun patternRepeatsEveryPeriodAcrossAndUp() {
        val period = 8
        for (x in -6..6) for (y in -6..6) {
            val cell = LandscapeLight.cell(x, y, period)
            assertEquals(cell, LandscapeLight.cell(x - period / 2, y + period / 2, period)) // one period to the right
            assertEquals(cell, LandscapeLight.cell(x + period, y + period, period))         // one period up
            assertTrue(cell.first in 0 until period && cell.second in 0 until period)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun oddPeriodsAreRejectedBecauseOddColumnsAreOffsetByHalfARow() {
        LandscapeLight.cell(0, 0, 7)
    }

    @Test
    fun imageNameIsColumnDashRowInTheTilesetFolder() {
        // hex (2, 5): column 5 - 2 = 3 (odd), row (2 + 5 - 1) / 2 = 3
        assertEquals("TileSets/Modern/LandscapeLight/3-3", LandscapeLight.imageName("TileSets/Modern/", 2, 5, 8))
    }

    @Test
    fun aWorldWrapShiftOfOneMapWidthPicksTheCellAtTheDrawnPlace() {
        // tiles moved across the world-wrap join pick their piece from where they are drawn, so the light runs on
        val period = 8
        assertEquals(LandscapeLight.imageName("T/", 3, 5, period), LandscapeLight.imageName("T/", 3, 5, period, columnShift = period))
        val (column, row) = LandscapeLight.cell(3, 5, period)
        assertEquals("T/LandscapeLight/${(column + 2) % period}-$row", LandscapeLight.imageName("T/", 3, 5, period, columnShift = 2))
    }

    @Test
    fun lightIsFullAtNormalZoomAndFadesWhenZoomedOut() {
        assertEquals(1f, LandscapeLight.strengthAtZoom(1f), 0.001f)
        assertEquals(1f, LandscapeLight.strengthAtZoom(2f), 0.001f)
        assertEquals(0.25f, LandscapeLight.strengthAtZoom(0.5f), 0.001f)
        assertEquals(0.25f, LandscapeLight.strengthAtZoom(0.2f), 0.001f)
        var previous = 0f
        for (i in 0..40) {
            val s = LandscapeLight.strengthAtZoom(0.3f + i * 0.025f)
            assertTrue(s >= previous)
            previous = s
        }
    }

    @Test
    fun configOptionIsCopiedAndMergedAndOffByDefault() {
        assertEquals(0, TileSetConfig().landscapeLight)
        val config = TileSetConfig().apply { landscapeLight = 8 }
        assertEquals(8, config.clone().landscapeLight)
        assertEquals(8, TileSetConfig().apply { updateConfig(config) }.landscapeLight)
    }
}
