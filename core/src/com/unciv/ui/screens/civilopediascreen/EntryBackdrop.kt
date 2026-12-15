package com.unciv.ui.screens.civilopediascreen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Widget
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.unciv.UncivGame
import com.unciv.models.ruleset.Ruleset
import com.unciv.models.ruleset.unit.BaseUnit
import com.unciv.ui.components.tilegroups.TileSetStrings
import com.unciv.ui.images.ImageGetter

/**
 * A unit's big picture, faint, at the bottom right of its Civilopedia entry, behind the text (owner 2026-12-15: "make it
 * small as it is now and show big image on it.. with bit opacity, so like background"). The picture is the unit's map
 * sprite with its colour layers in the portrait's neutral colours, placed by its figure; it stays put while the text
 * scrolls.
 */
class EntryBackdrop : Widget() {
    /** The sprite's layers, each drawn over the whole sprite's area, with its colour */
    private var drawn = emptyList<Pair<Drawable, Color>>()
    /** Where the figure stands inside the sprite, from its base layer: left, bottom, width, height; and the sprite's size */
    private var figureX = 0f
    private var figureY = 0f
    private var figureWidth = 1f
    private var figureHeight = 1f
    private var canvasWidth = 1f
    private var canvasHeight = 1f

    init {
        touchable = Touchable.disabled
    }

    /** Shows [unit]'s figure, or nothing for anything else */
    fun show(unit: BaseUnit?, ruleset: Ruleset) {
        drawn = emptyList()
        if (unit == null) return
        val strings = TileSetStrings(ruleset, UncivGame.Current.settings)
        val location = strings.orFallback(strings.getString(strings.unitsLocation, unit.name)) {
            getString(unitsLocation, unit.name)
        }
        if (!ImageGetter.imageExists(location)) return
        // the base layer's packed region is the figure: the packer cut away the empty canvas around it
        val region = ImageGetter.getDrawable(location).region
        if (region.regionHeight == 0) return
        val atlasRegion = region as? TextureAtlas.AtlasRegion
        figureX = atlasRegion?.offsetX ?: 0f
        figureY = atlasRegion?.offsetY ?: 0f
        figureWidth = region.regionWidth.toFloat()
        figureHeight = region.regionHeight.toFloat()
        canvasWidth = atlasRegion?.originalWidth?.toFloat() ?: figureWidth
        canvasHeight = atlasRegion?.originalHeight?.toFloat() ?: figureHeight
        drawn = layers.mapNotNull { (suffix, colour) ->
            val path = location + suffix
            if (ImageGetter.imageExists(path)) ImageGetter.getDrawable(path) to colour else null
        }
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        if (drawn.isEmpty()) return
        validate()
        val figure = placement(width, height, figureWidth / figureHeight)
        val (cx, cy, cw, ch) = canvasBounds(figure, figureX, figureY, figureWidth, canvasWidth, canvasHeight).toList()
        val old = batch.color.cpy()
        for ((drawable, colour) in drawn) {
            batch.setColor(colour.r, colour.g, colour.b, alpha * parentAlpha)
            drawable.draw(batch, x + cx, y + cy, cw, ch)
        }
        batch.color = old
    }

    companion object {
        /** The map sprite's layers and their colours: the base as it is, then the two nation-colour layers in the
         *  portraits' neutral bronze and slate (tools/unit-art/unitart/imageops.py recolour_neutral) */
        val layers = listOf(
            "" to Color.WHITE,
            "-1" to Color(196 / 255f, 160 / 255f, 92 / 255f, 1f),
            "-2" to Color(96 / 255f, 104 / 255f, 116 / 255f, 1f))

        /** The whole sprite's bounds for its [figure] (x, y, width, height, from [placement]) when the figure starts at
         *  [offsetX], [offsetY] in a sprite of [canvasWidth] x [canvasHeight] and is [figureWidth] wide there */
        fun canvasBounds(figure: FloatArray, offsetX: Float, offsetY: Float, figureWidth: Float, canvasWidth: Float, canvasHeight: Float): FloatArray {
            val k = figure[2] / figureWidth
            return floatArrayOf(figure[0] - offsetX * k, figure[1] - offsetY * k, canvasWidth * k, canvasHeight * k)
        }

        /** How strongly the picture shows: enough to make out, faint enough for the text over it */
        const val alpha = 0.2f
        /** The figure's height as a share of the entry's height, and its widest as a share of the entry's width */
        const val heightShare = 0.6f
        const val widthShare = 0.45f
        /** Room to the entry's right and bottom edges */
        const val pad = 24f

        /** Where the figure of width/height [aspect] goes in an entry of [width] x [height]: x, y, width, height */
        fun placement(width: Float, height: Float, aspect: Float): FloatArray {
            var h = height * heightShare
            var w = h * aspect
            if (w > width * widthShare) {
                w = width * widthShare
                h = w / aspect
            }
            return floatArrayOf(width - pad - w, pad, w, h)
        }
    }
}
