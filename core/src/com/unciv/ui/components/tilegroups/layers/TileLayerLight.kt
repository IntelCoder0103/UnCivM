package com.unciv.ui.components.tilegroups.layers

import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.ui.components.tilegroups.TileGroup
import com.unciv.ui.components.tilegroups.TileGroupMap
import com.unciv.ui.images.ImageGetter
import com.unciv.view.CivView
import kotlin.math.sqrt

/** Landscape light: a tileset's soft, world-wide pattern of sunlit and shaded patches that crosses tile borders.
 *
 *  Tile images can't carry such patches: every tile must meet its neighbours at the same colour, or hex shapes show.
 *  So the pattern is cut into the brick-shaped cells of the hex lattice instead: one cell per tile, one lattice column
 *  wide and one row high, centred on the tile. Unlike the (slightly overlapping) hexagon images, these cells cover the
 *  map exactly, so the pattern runs on without seams. It repeats every [TileSetConfig.landscapeLight] cells across
 *  and up, as images `LandscapeLight/<column>-<row>`. */
object LandscapeLight {
    private const val LATTICE = 0.8f * TileGroupMap.groupSize  // TileGroupMap places hexes at hex2WorldCoords * this
    /** Horizontal distance between neighbouring columns of hexes */
    val CELL_WIDTH = 1.5f * LATTICE
    /** Vertical distance between a hex and the one straight above it; odd columns sit half of this higher */
    val CELL_HEIGHT = sqrt(3f) * LATTICE

    /** (column, row) of the cell around hex ([x], [y]): column = y - x; its centre is at
     *  (column * [CELL_WIDTH], row * [CELL_HEIGHT] + (column odd ? half a row : 0)). */
    fun unwrappedCell(x: Int, y: Int): Pair<Int, Int> {
        val column = y - x
        return Pair(column, (x + y - Math.floorMod(column, 2)) / 2)  // x + y has the parity of column
    }

    /** The cell's place in a pattern of [period] x [period] cells. The period must be even, since odd columns are
     *  offset by half a row and the pattern has to line up again after one period. */
    fun cell(x: Int, y: Int, period: Int): Pair<Int, Int> {
        require(period > 0 && period % 2 == 0) { "landscapeLight must be even, got $period" }
        val (column, row) = unwrappedCell(x, y)
        return Pair(Math.floorMod(column, period), Math.floorMod(row, period))
    }

    fun imageName(tileSetLocation: String, x: Int, y: Int, period: Int): String {
        val (column, row) = cell(x, y, period)
        return "${tileSetLocation}LandscapeLight/$column-$row"
    }
}

/** This tile's piece of the [LandscapeLight], drawn by [LightMapLayer] multiplied over the terrain layer
 *  (ground, hills, forests) and under roads, borders and units. Only on the map, never on single-tile icons. */
class TileLayerLight(tileGroup: TileGroup, size: Float) : TileLayer(tileGroup, size) {

    private var image: Image? = null
    private var imageName: String? = null

    override fun getUpdateKey(viewingCiv: CivView?): Long =
        strings.tileSetConfig.landscapeLight.toLong() * 2 + (if (parentMapLayer is LightMapLayer) 1 else 0)

    override fun doUpdate(viewingCiv: CivView?) {
        val period = strings.tileSetConfig.landscapeLight
        // Standalone tile groups (Civilopedia, editor icons) would draw the piece as a plain grey square
        val name = if (period <= 0 || parentMapLayer !is LightMapLayer || tileGroup.isForMapEditorIcon) null
            else tileGroup.tileView.position().let { LandscapeLight.imageName(strings.tileSetLocation, it.x, it.y, period) }
                .takeIf { ImageGetter.imageExists(it) }
        if (name == imageName) return
        image?.let { removeOwnedActor(it) }
        image = null
        imageName = name
        if (name == null) return

        val piece = ImageGetter.getImage(name)
        val centreX = tileX + tileGroup.hexagonImagePosition.first + tileGroup.hexagonImageOriginX
        val centreY = tileY + tileGroup.hexagonImagePosition.second + tileGroup.hexagonImageOriginY
        piece.setSize(LandscapeLight.CELL_WIDTH, LandscapeLight.CELL_HEIGHT)
        piece.setPosition(centreX - LandscapeLight.CELL_WIDTH / 2, centreY - LandscapeLight.CELL_HEIGHT / 2)
        image = piece
        addOwnedActor(piece)
    }
}
