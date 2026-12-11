package com.unciv.ui.components

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.unciv.models.skins.SkinConfig.SkinElement
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A button whose middle is a band of art tiled across it at about its own size, instead of the nine-patch's
 *  stretched middle: rough or textured plates keep their grain and outline at any width.
 *
 *  The frame (a skin element's nine-patch) gives the two ends, the padding and the minimum size; its own middle is
 *  left see-through by the skin. The band has the frame's height and is split into the same top, middle and bottom
 *  rows, so it lines up with the ends when the button is taller than its art. Whole tiles fill the middle exactly
 *  (each a little wider or narrower than the art), so the band always meets both ends at its own start: a skin
 *  makes the band repeat seamlessly and the ends continue it. With [crop] (skin key `bandCrop`), tiles keep the art's
 *  own width and the last one is cut off instead: for wide bands whose art would show squeezed or stretched (e.g. a
 *  top bar's 512-pixel wood grain). Built by [decorate] from a skin element's `band` key. */
class BandedButtonDrawable(
    frame: NinePatchDrawable,
    private val band: TextureRegion,
    private val scale: Float,
    val crop: Boolean = false
) : NinePatchDrawable(frame) {

    private val bandTop: TextureRegion
    private val bandMiddle: TextureRegion
    private val bandBottom: TextureRegion

    init {
        val h = band.regionHeight
        val top = (patch.topHeight / scale).roundToInt().coerceIn(0, h)
        val bottom = (patch.bottomHeight / scale).roundToInt().coerceIn(0, h - top)
        bandTop = TextureRegion(band, 0, 0, band.regionWidth, top)
        bandMiddle = TextureRegion(band, 0, top, band.regionWidth, h - top - bottom)
        bandBottom = TextureRegion(band, 0, h - bottom, band.regionWidth, bottom)
    }

    private val batchColour = Color()
    private val bandColour = Color()

    override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
        // A button much taller than its art draws frame and band larger (owner: "for large buttons, make border thick
        // relatively"): the frame at 1/k of the size, scaled up k times
        val k = if (crop) 1f else rimGrowth(height, band.regionHeight * scale)
        if (k == 1f) super.draw(batch, x, y, width, height)
        else patch.draw(batch, x, y, 0f, 0f, width / k, height / k, k, k, 0f)
        // One pixel into each end: the ends' inner texels are filtered with the frame's see-through middle, which
        // would show as a faint line; the band continues the ends there anyway
        val left = patch.leftWidth * k - joinOverlap
        val bandWidth = width - left - patch.rightWidth * k + joinOverlap
        val artWidth = band.regionWidth * scale * k
        val (count, tileWidth, last) =
            if (crop) croppedTiles(bandWidth, artWidth).let { (n, cut) -> Triple(n, artWidth, cut) }
            else tiles(bandWidth, artWidth).let { (n, w) -> Triple(n, w, 0f) }
        if (count == 0 && last <= 0f) return
        batchColour.set(batch.color)
        batch.color = bandColour.set(batchColour).mul(patch.color)
        for (i in 0 until count) drawTile(batch, x + left + i * tileWidth, y, tileWidth, height, 1f, k)
        if (last > 0f) drawTile(batch, x + left + count * tileWidth, y, last, height, last / artWidth, k)
        batch.color = batchColour
    }

    /** One tile at [tx], [share] of the band's width across (the rest cut off), its rows [k] times the frame's */
    private fun drawTile(batch: Batch, tx: Float, y: Float, tileWidth: Float, height: Float, share: Float, k: Float) {
        val top = patch.topHeight * k
        val bottom = patch.bottomHeight * k
        val middle = height - top - bottom
        if (middle < 0f) {  // lower than its art: the whole band, squeezed
            drawPart(batch, band, tx, y, tileWidth, height, share)
            return
        }
        drawPart(batch, bandBottom, tx, y, tileWidth, bottom, share)
        drawPart(batch, bandMiddle, tx, y + bottom, tileWidth, middle, share)
        drawPart(batch, bandTop, tx, y + bottom + middle, tileWidth, top, share)
    }

    private fun drawPart(batch: Batch, r: TextureRegion, x: Float, y: Float, w: Float, h: Float, share: Float) {
        if (share >= 1f) batch.draw(r, x, y, w, h)
        else batch.draw(r.texture, x, y, w, h, r.u, r.v2, r.u + (r.u2 - r.u) * share, r.v)
    }

    override fun tint(tint: Color): NinePatchDrawable = BandedButtonDrawable(super.tint(tint), band, scale, crop)

    companion object {
        private const val joinOverlap = 1f

        /** How many times larger a button [height] tall draws its frame, for art [artHeight] tall: 1 up to a little
         *  taller than the art, then the square root of the ratio, at most 1.8 */
        fun rimGrowth(height: Float, artHeight: Float): Float {
            if (artHeight <= 0f) return 1f
            val ratio = height / artHeight
            return if (ratio <= 1.15f) 1f else sqrt(ratio).coerceAtMost(1.8f)
        }

        /** How many tiles of about [tileWidth] fill [width] exactly, and the width each gets */
        fun tiles(width: Float, tileWidth: Float): Pair<Int, Float> {
            if (width <= 0f || tileWidth <= 0f) return 0 to 0f
            val count = (width / tileWidth).roundToInt().coerceAtLeast(1)
            return count to width / count
        }

        /** How many whole tiles of exactly [tileWidth] fit in [width], and the width of the cut-off last one (0 if none) */
        fun croppedTiles(width: Float, tileWidth: Float): Pair<Int, Float> {
            if (width <= 0f || tileWidth <= 0f) return 0 to 0f
            val count = (width / tileWidth).toInt()
            return count to width - count * tileWidth
        }

        /** [frame] with its `band` tiled across the middle if [variant] names one and [image] finds it, else [frame] */
        fun decorate(frame: NinePatchDrawable, variant: SkinElement?, image: (String) -> TextureRegion?, scale: Float): NinePatchDrawable {
            val band = variant?.band?.let(image) ?: return frame
            return BandedButtonDrawable(frame, band, scale, variant.bandCrop == true)
        }
    }
}
