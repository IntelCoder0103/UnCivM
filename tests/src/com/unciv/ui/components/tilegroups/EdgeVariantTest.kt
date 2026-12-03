package com.unciv.ui.components.tilegroups

import com.unciv.logic.map.HexCoord
import com.unciv.ui.components.tilegroups.layers.TileLayerTerrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Edge images with numbered variants (Name, Name2, Name3...) must use the same variant on both tiles of an edge,
 *  or the two halves of a border shape would not meet. */
class EdgeVariantTest {
    private val neighbourOffsets = listOf(1 to 1, 0 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to 0)

    @Test
    fun bothTilesOfAnEdgePickTheSameVariant() {
        for (x in -8..8) for (y in -8..8) for ((dx, dy) in neighbourOffsets) {
            val a = HexCoord(x, y)
            val b = HexCoord(x + dx, y + dy)
            assertEquals(TileLayerTerrain.edgeVariantIndex(3, a, b), TileLayerTerrain.edgeVariantIndex(3, b, a))
        }
    }

    @Test
    fun picksStayInRangeAndUseEveryVariantAboutEqually() {
        val counts = IntArray(3)
        for (x in -20..20) for (y in -20..20) for ((dx, dy) in neighbourOffsets) {
            val index = TileLayerTerrain.edgeVariantIndex(3, HexCoord(x, y), HexCoord(x + dx, y + dy))
            assertTrue(index in 0..2)
            counts[index]++
        }
        val mean = counts.sum() / 3.0
        for (c in counts) assertTrue("counts ${counts.toList()}", c > mean * 0.85 && c < mean * 1.15)
    }

    @Test
    fun theSixEdgesOfATileAreNotAllTheSame() {
        var mixed = 0
        for (x in -10..10) for (y in -10..10) {
            val picks = neighbourOffsets.map { (dx, dy) -> TileLayerTerrain.edgeVariantIndex(3, HexCoord(x, y), HexCoord(x + dx, y + dy)) }
            if (picks.toSet().size > 1) mixed++
        }
        assertTrue(mixed > 21 * 21 * 0.95)
    }

    @Test
    fun aSingleVariantIsAlwaysIndexZero() {
        assertEquals(0, TileLayerTerrain.edgeVariantIndex(1, HexCoord(3, 4), HexCoord(4, 4)))
    }
}
