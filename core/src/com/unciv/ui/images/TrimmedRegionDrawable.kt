package com.unciv.ui.images

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable

/**
 * Draws an atlas region whose transparent border was stripped by the texture packer
 * (`stripWhitespaceX/Y` in an image folder's `TexturePacker.settings`) as if it still had its original size.
 *
 * A plain [TextureRegionDrawable] would stretch the trimmed content over the whole requested area.
 * This keeps sprites such as map units, whose content fills only part of the hex canvas, in place,
 * while the atlas stores only their visible pixels.
 */
class TrimmedRegionDrawable(private val atlasRegion: TextureAtlas.AtlasRegion) : TextureRegionDrawable(atlasRegion) {
    init {
        minWidth = atlasRegion.originalWidth.toFloat()
        minHeight = atlasRegion.originalHeight.toFloat()
    }

    /** Where across the full canvas (0..1) the visible pixels are centred: a mirrored unit turns about it */
    val contentCentreX get() = UnitSetImages.mirrorAxis(atlasRegion.offsetX, atlasRegion.packedWidth, atlasRegion.originalWidth)

    override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
        val b = bounds(x, y, width, height)
        batch.draw(atlasRegion, b[0], b[1], b[2], b[3])
    }

    override fun draw(
        batch: Batch, x: Float, y: Float, originX: Float, originY: Float,
        width: Float, height: Float, scaleX: Float, scaleY: Float, rotation: Float
    ) {
        val b = bounds(x, y, width, height)
        batch.draw(atlasRegion, b[0], b[1], originX - (b[0] - x), originY - (b[1] - y), b[2], b[3], scaleX, scaleY, rotation)
    }

    private fun bounds(x: Float, y: Float, width: Float, height: Float) = packedBounds(
        atlasRegion.offsetX, atlasRegion.offsetY, atlasRegion.packedWidth, atlasRegion.packedHeight,
        atlasRegion.originalWidth, atlasRegion.originalHeight, x, y, width, height)

    companion object {
        fun isTrimmed(region: TextureAtlas.AtlasRegion) =
            region.offsetX != 0f || region.offsetY != 0f
                || region.packedWidth != region.originalWidth || region.packedHeight != region.originalHeight

        /** Where to draw the packed part `[x, y, width, height]` when the original-size image is drawn at the given bounds.
         *  libGDX offsets are measured from the original image's bottom-left corner. */
        fun packedBounds(
            offsetX: Float, offsetY: Float, packedWidth: Int, packedHeight: Int, originalWidth: Int, originalHeight: Int,
            x: Float, y: Float, width: Float, height: Float
        ): FloatArray {
            val scaleX = width / originalWidth
            val scaleY = height / originalHeight
            return floatArrayOf(x + offsetX * scaleX, y + offsetY * scaleY, packedWidth * scaleX, packedHeight * scaleY)
        }
    }
}
