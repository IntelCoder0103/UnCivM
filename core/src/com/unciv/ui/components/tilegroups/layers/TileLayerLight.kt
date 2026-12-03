package com.unciv.ui.components.tilegroups.layers

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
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

    /** [columnShift]: columns the tile is drawn away from its own place (world wrap moves whole map widths, which
     *  are even), so the piece matches where it is drawn and the light runs on across the wrap join. */
    fun imageName(tileSetLocation: String, x: Int, y: Int, period: Int, columnShift: Int = 0): String {
        val (column, row) = cell(x, y, period)
        return "${tileSetLocation}LandscapeLight/${Math.floorMod(column + columnShift, period)}-$row"
    }

    /** How strongly the light is drawn at a map zoom: full at normal zoom and closer, down to a quarter zoomed far
     *  out, where the soft patches would turn into a busy, warped-looking pattern. */
    fun strengthAtZoom(zoom: Float): Float {
        val t = ((zoom - 0.5f) / 0.5f).coerceIn(0f, 1f)
        return 0.25f + 0.75f * t * t * (3 - 2 * t)
    }
}

/** A light piece, drawn at its layer's [LightMapLayer.strength]. The image stores light - 0.5 (so mid-grey is no
 *  change); with the layer's blend, colour 2a and alpha a give: below x (1 + 2a (light - 1)), i.e. the full light at
 *  a = 0.5 and nothing at a = 0, without washing the colours out. */
class LightPiece(drawable: Drawable) : Image(drawable) {
    override fun draw(batch: Batch, parentAlpha: Float) {
        val a = 0.5f * ((parent as? LightMapLayer)?.strength ?: 1f)
        batch.setColor(2 * a, 2 * a, 2 * a, a)
        drawable.draw(batch, x, y, width, height)
    }
}

/** This tile's piece of the [LandscapeLight], drawn by [LightMapLayer] multiplied over the terrain layer
 *  (ground, hills, forests) and under roads, borders and units. Only on the map, never on single-tile icons. */
class TileLayerLight(tileGroup: TileGroup, size: Float) : TileLayer(tileGroup, size) {

    private var image: LightPiece? = null
    private var imageName: String? = null
    /** Columns this tile is drawn away from its own place by the world-wrap (see [shiftForWorldWrap]) */
    private var columnShift = 0

    /** Called when world wrap moves this tile by [dx]: pick the piece for where it is now drawn. */
    fun shiftForWorldWrap(dx: Float) {
        val columns = Math.round(dx / LandscapeLight.CELL_WIDTH)
        if (columns % 2 != 0) return  // a wrapping hex map is an even number of columns wide; keep the piece otherwise
        columnShift += columns
        val name = pieceName() ?: return
        if (name == imageName || !ImageGetter.imageExists(name)) return
        imageName = name
        image?.drawable = ImageGetter.getDrawable(name)
    }

    private fun pieceName(): String? {
        val period = strings.tileSetConfig.landscapeLight
        if (period <= 0 || parentMapLayer !is LightMapLayer || tileGroup.isForMapEditorIcon) return null
        val position = tileGroup.tileView.position()
        return LandscapeLight.imageName(strings.tileSetLocation, position.x, position.y, period, columnShift)
    }

    override fun getUpdateKey(viewingCiv: CivView?): Long =
        strings.tileSetConfig.landscapeLight.toLong() * 2 + (if (parentMapLayer is LightMapLayer) 1 else 0)

    override fun doUpdate(viewingCiv: CivView?) {
        // Standalone tile groups (Civilopedia, editor icons) would draw the piece as a plain grey square
        val name = pieceName()?.takeIf { ImageGetter.imageExists(it) }
        if (name == imageName) return
        image?.let { removeOwnedActor(it) }
        image = null
        imageName = name
        if (name == null) return

        val piece = LightPiece(ImageGetter.getDrawable(name))
        val centreX = tileX + tileGroup.hexagonImagePosition.first + tileGroup.hexagonImageOriginX
        val centreY = tileY + tileGroup.hexagonImagePosition.second + tileGroup.hexagonImageOriginY
        piece.setSize(LandscapeLight.CELL_WIDTH, LandscapeLight.CELL_HEIGHT)
        piece.setPosition(centreX - LandscapeLight.CELL_WIDTH / 2, centreY - LandscapeLight.CELL_HEIGHT / 2)
        image = piece
        addOwnedActor(piece)
    }
}
