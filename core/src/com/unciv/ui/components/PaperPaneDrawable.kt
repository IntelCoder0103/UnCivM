package com.unciv.ui.components

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Rectangle
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.badlogic.gdx.scenes.scene2d.utils.TiledDrawable
import com.badlogic.gdx.utils.Align
import com.unciv.models.skins.SkinConfig.SkinElement

/** A text pane on parchment: the skin's frame, with paper tiled inside it, aged edges (a vignette stretched over the
 *  inside) and - on panes with room for them - a header and footer of glyph bands with a seal, and corner marks.
 *
 *  Layout (padding, minimum size) is the frame's; the paper never stretches, so it looks the same at any size.
 *  Built by [decorate] from a skin element's `paper`, `vignette`, `ornament` and `edges` keys (`edges`: a torn or
 *  rough border drawn in place of the frame, its edges repeated so they never smear). */
class PaperPaneDrawable(
    frame: NinePatchDrawable,
    private val paper: TextureRegion?,
    private val vignette: TextureRegion?,
    private val ornaments: Ornaments?,
    private val scale: Float,
    private val edges: TextureRegion? = null
) : NinePatchDrawable(frame) {

    /** Drawn with [edges] in place of the frame's stretched nine-patch */
    val hasEdges get() = edges != null

    /** Where the frame's border goes on screen: corners (top left, top right, bottom left, bottom right) and the edges
     *  between them (top, bottom, left, right) */
    class EdgeLayout(val corners: List<Rectangle>, val edges: List<Rectangle>)

    /** The same pieces in the [edges] image: x, y, width, height in its pixels, counted from its top left */
    class EdgePieces(val corners: List<List<Int>>, val edges: List<List<Int>>)

    /** Left, top, right, bottom: the [edges] image's border in its own pixels */
    val edgeBorder: List<Int> = frame.patch.run { listOf(leftWidth, topHeight, rightWidth, bottomHeight) }
        .map { Math.round(it / scale) }   // the patch's border, where draw() puts them - not the content padding

    private val edgeRegions: Pair<List<TextureRegion>, List<TextureRegion>>? = edges?.let { image ->
        val (left, top, right, bottom) = edgeBorder
        val pieces = edgePieces(image.regionWidth, image.regionHeight, left, top, right, bottom)
        val region = { r: List<Int> -> TextureRegion(image, r[0], r[1], r[2], r[3]) }
        pieces.corners.map(region) to pieces.edges.map(region)
    }

    class Ornaments(val band: TextureRegion, val seal: TextureRegion, val corner: TextureRegion)

    /** On-screen sizes of the ornament images: the band (width to height), the round seal and a corner mark */
    data class OrnamentSizes(val band: Pair<Float, Float>, val seal: Float, val corner: Float)

    /** Where the ornaments go: bands left and right of each seal (header first, then footer), the seals (header,
     *  footer), and corners (top-left, top-right, bottom-left, bottom-right) */
    class OrnamentLayout(val bands: List<Rectangle>, val seals: List<Rectangle>, val corners: List<Rectangle>)

    private var layoutWidth = -1f
    private var layoutHeight = -1f
    private var layout: OrnamentLayout? = null

    override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
        val regions = edgeRegions
        if (regions == null) super.draw(batch, x, y, width, height)
        else drawEdges(batch, regions, x, y, width, height)
        val left = patch.leftWidth
        val bottom = patch.bottomHeight
        val innerWidth = width - left - patch.rightWidth
        val innerHeight = height - bottom - patch.topHeight
        if (innerWidth <= 0f || innerHeight <= 0f) return
        val ix = x + left
        val iy = y + bottom
        paper?.let { TiledDrawable.draw(batch, it, ix, iy, innerWidth, innerHeight, scale, Align.topLeft) }
        vignette?.let { batch.draw(it, ix, iy, innerWidth, innerHeight) }
        ornaments?.let { drawOrnaments(batch, it, ix, iy, innerWidth, innerHeight) }
    }

    private fun drawEdges(batch: Batch, regions: Pair<List<TextureRegion>, List<TextureRegion>>,
                          x: Float, y: Float, width: Float, height: Float) {
        val layout = edgeLayout(Rectangle(x, y, width, height), patch.leftWidth, patch.rightWidth, patch.topHeight, patch.bottomHeight)
        val old = batch.color.cpy()
        batch.color = old.cpy().mul(patch.color)
        for ((r, region) in layout.edges.zip(regions.second))
            if (r.width > 0f && r.height > 0f) TiledDrawable.draw(batch, region, r.x, r.y, r.width, r.height, scale, Align.topLeft)
        for ((r, region) in layout.corners.zip(regions.first)) batch.draw(region, r.x, r.y, r.width, r.height)
        batch.color = old
    }

    private fun drawOrnaments(batch: Batch, o: Ornaments, ix: Float, iy: Float, width: Float, height: Float) {
        if (width != layoutWidth || height != layoutHeight) {
            layoutWidth = width
            layoutHeight = height
            val sizes = OrnamentSizes(o.band.regionWidth * scale to o.band.regionHeight * scale,
                o.seal.regionWidth * scale, o.corner.regionWidth * scale)
            layout = ornamentLayout(Rectangle(0f, 0f, width, height), sizes)
        }
        val l = layout ?: return
        for (r in l.bands) TiledDrawable.draw(batch, o.band, ix + r.x, iy + r.y, r.width, r.height, scale, Align.left)
        for (r in l.seals) batch.draw(o.seal, ix + r.x, iy + r.y, r.width, r.height)
        for ((i, r) in l.corners.withIndex()) {  // the image is the top-left mark; mirror it for the others
            val flipX = if (i % 2 == 1) -1f else 1f
            val flipY = if (i >= 2) -1f else 1f
            batch.draw(o.corner, ix + r.x, iy + r.y, r.width / 2, r.height / 2, r.width, r.height, flipX, flipY, 0f)
        }
    }

    override fun tint(tint: Color): NinePatchDrawable =
        PaperPaneDrawable(super.tint(tint), paper, vignette, ornaments, scale, edges)

    companion object {
        private const val minOrnateWidth = 300f
        private const val minOrnateHeight = 200f
        private const val gap = 8f
        private const val inset = 4f

        /** [frame] as a paper pane if [variant] asks for paper or ornaments and [image] finds them, else [frame] */
        fun decorate(frame: NinePatchDrawable, variant: SkinElement?, image: (String) -> TextureRegion?, scale: Float): NinePatchDrawable {
            if (variant == null) return frame
            val paper = variant.paper?.let(image)
            val vignette = variant.vignette?.let(image)
            val ornaments = variant.ornament?.let { prefix ->
                val band = image(prefix + "GlyphBand")
                val seal = image(prefix + "Seal")
                val corner = image(prefix + "Corner")
                if (band == null || seal == null || corner == null) null else Ornaments(band, seal, corner)
            }
            val edges = variant.edges?.let(image)
            if (paper == null && vignette == null && ornaments == null && edges == null) return frame
            return PaperPaneDrawable(frame, paper, vignette, ornaments, scale, edges)
        }

        /** The border of a pane at [pane] whose frame is [left], [right], [top] and [bottom] wide (screen units) */
        fun edgeLayout(pane: Rectangle, left: Float, right: Float, top: Float, bottom: Float): EdgeLayout {
            val x2 = pane.x + pane.width - right
            val yTop = pane.y + pane.height - top
            val innerWidth = (pane.width - left - right).coerceAtLeast(0f)
            val innerHeight = (pane.height - top - bottom).coerceAtLeast(0f)
            return EdgeLayout(
                listOf(Rectangle(pane.x, yTop, left, top), Rectangle(x2, yTop, right, top),
                    Rectangle(pane.x, pane.y, left, bottom), Rectangle(x2, pane.y, right, bottom)),
                listOf(Rectangle(pane.x + left, yTop, innerWidth, top), Rectangle(pane.x + left, pane.y, innerWidth, bottom),
                    Rectangle(pane.x, pane.y + bottom, left, innerHeight), Rectangle(x2, pane.y + bottom, right, innerHeight))
            )
        }

        /** The pieces of an edges image [width] x [height] px whose border is [left], [top], [right], [bottom] px */
        fun edgePieces(width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int): EdgePieces {
            val midW = width - left - right
            val midH = height - top - bottom
            return EdgePieces(
                listOf(listOf(0, 0, left, top), listOf(width - right, 0, right, top),
                    listOf(0, height - bottom, left, bottom), listOf(width - right, height - bottom, right, bottom)),
                listOf(listOf(left, 0, midW, top), listOf(left, height - bottom, midW, bottom),
                    listOf(0, top, left, midH), listOf(width - right, top, right, midH))
            )
        }

        /** Header and footer rows inside [inner]: a seal in the middle, glyph bands between it and the corner marks.
         *  null when the pane is too small for them (they would crowd its text). */
        fun ornamentLayout(inner: Rectangle, sizes: OrnamentSizes): OrnamentLayout? {
            if (inner.width < minOrnateWidth || inner.height < minOrnateHeight) return null
            val bandHeight = sizes.band.second  // bands tile sideways: their image width doesn't limit them
            val corner = sizes.corner
            val seal = sizes.seal
            val right = inner.x + inner.width
            val top = inner.y + inner.height
            val corners = listOf(
                Rectangle(inner.x + inset, top - inset - corner, corner, corner),
                Rectangle(right - inset - corner, top - inset - corner, corner, corner),
                Rectangle(inner.x + inset, inner.y + inset, corner, corner),
                Rectangle(right - inset - corner, inner.y + inset, corner, corner)
            )
            val centreX = inner.x + inner.width / 2
            val bandStart = inner.x + inset + corner + gap
            val bandEnd = right - inset - corner - gap
            val beforeSeal = centreX - seal / 2 - gap
            val afterSeal = centreX + seal / 2 + gap
            val bands = mutableListOf<Rectangle>()
            val seals = mutableListOf<Rectangle>()
            for (rowCentre in listOf(top - inset - seal / 2, inner.y + inset + seal / 2)) {
                val bandY = rowCentre - bandHeight / 2
                if (beforeSeal > bandStart) bands += Rectangle(bandStart, bandY, beforeSeal - bandStart, bandHeight)
                if (bandEnd > afterSeal) bands += Rectangle(afterSeal, bandY, bandEnd - afterSeal, bandHeight)
                seals += Rectangle(centreX - seal / 2, rowCentre - seal / 2, seal, seal)
            }
            return OrnamentLayout(bands, seals, corners)
        }
    }
}
