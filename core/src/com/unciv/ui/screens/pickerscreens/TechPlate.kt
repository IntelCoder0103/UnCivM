package com.unciv.ui.screens.pickerscreens

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Disposable
import com.unciv.ui.components.extensions.getReadonlyPixmap
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.utils.Log
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The tech tree's look (owner 2026-12-11, mock-up T4FI4 "real metals"): each tech's card frame, its medallion and its
 * icon are cast in the metal of its state, on a blank dark field.
 *
 * [stops] is the metal's colour ramp (shadow, dark, body, highlight, glint) at [TechMetal.STOPS] of its light; the
 * skin tool casts the card and ring art with the same ramps (tools/ui-skin/skinart/techtree.py STATES).
 */
enum class TechCardState(vararg stops: Int) {
    /** gold */
    Researched(0x281804, 0x6e4610, 0xc49234, 0xf5d782, 0xfff8d7),
    /** copper */
    Researching(0x240c06, 0x702c16, 0xc06238, 0xf2ac84, 0xffe8d4),
    /** blued steel */
    Queued(0x080c1e, 0x182858, 0x3a569c, 0x84a2d6, 0xcedef8),
    /** verdigris */
    Available(0x0a1e18, 0x225846, 0x529678, 0xa0d4ba, 0xdef6e8),
    /** dark bronze */
    Locked(0x120b05, 0x342110, 0x5c3d20, 0x8a623a, 0xa88054);

    val stops: IntArray = stops

    val cardPath = "TechPickerScreen/TechCard/$name"
    val ringPath = "TechPickerScreen/TechRing/$name"

    /** The metal's body colour, for a plain icon when one cannot be shaded */
    val body: Color get() = Color((stops[2] shl 8) or 0xff)

    companion object {
        const val unlockRingPath = "TechPickerScreen/UnlockRing"

        fun of(isResearched: Boolean, isCurrent: Boolean, isResearchable: Boolean, isQueued: Boolean) = when {
            isResearched -> Researched
            isCurrent -> Researching
            isResearchable -> Available
            isQueued -> Queued
            else -> Locked
        }

        /** True when the skin has the cards; skins without them keep today's tinted buttons */
        fun skinHasArt() = BaseScreen.hasSkin && BaseScreen.skinStrings.getUiStateImage(Locked.cardPath) != null
    }
}

object TechMetal {
    val STOPS = floatArrayOf(0f, 0.3f, 0.55f, 0.8f, 1f)

    /** Light from the top of the icon down: bright top, dark waist, a reflected band low down */
    private val shadeAt = floatArrayOf(0f, 0.25f, 0.55f, 0.8f, 1f)
    private val shadeOf = floatArrayOf(0.92f, 0.72f, 0.42f, 0.66f, 0.5f)

    private fun interp(x: Float, xs: FloatArray, ys: FloatArray): Float {
        if (x <= xs[0]) return ys[0]
        for (i in 1 until xs.size)
            if (x <= xs[i]) return ys[i - 1] + (ys[i] - ys[i - 1]) * (x - xs[i - 1]) / (xs[i] - xs[i - 1])
        return ys.last()
    }

    /** RGB888 of [lum] on the ramp [stops] */
    fun ramp(lum: Float, stops: IntArray): Int {
        val l = lum.coerceIn(0f, 1f)
        var out = 0
        for (shift in intArrayOf(16, 8, 0)) {
            val channel = FloatArray(stops.size) { (stops[it] shr shift and 0xff).toFloat() }
            out = out or (interp(l, STOPS, channel).roundToInt().coerceIn(0, 255) shl shift)
        }
        return out
    }

    /**
     * A silhouette ([alpha], [width] x [height], row 0 at the top) shaded like polished metal in [state]'s metal:
     * the light runs from the top down, top edges are lit and bottom edges shaded. Returns RGBA8888 pixels.
     */
    fun shade(alpha: FloatArray, width: Int, height: Int, state: TechCardState): IntArray {
        val out = IntArray(width * height)
        val rows = (0 until height).filter { y -> (0 until width).any { x -> alpha[y * width + x] > 0.1f } }
        if (rows.isEmpty()) return out
        val top = rows.first()
        val span = max(1, rows.last() - top)
        val edge = max(1, (width / 60f).roundToInt())
        fun a(x: Int, y: Int) = if (y in 0 until height) alpha[y * width + x] else 0f
        for (y in 0 until height) {
            val light = interp(((y - top).toFloat() / span).coerceIn(0f, 1f), shadeAt, shadeOf)
            for (x in 0 until width) {
                val here = alpha[y * width + x]
                if (here <= 0f) continue
                var lum = light
                for ((d, k) in listOf(edge to 0.5f, 2 * edge to 0.25f)) {
                    lum += k * (here - a(x, y - d)).coerceAtLeast(0f)
                    lum -= k * 0.8f * (here - a(x, y + d)).coerceAtLeast(0f)
                }
                out[y * width + x] = (ramp(lum, state.stops) shl 8) or (here * 255).roundToInt().coerceIn(0, 255)
            }
        }
        return out
    }
}

/** The tech tree's icons recoloured from their shapes, made once each while the tech tree is open: the techs' icons
 *  cast in metal, and the unlocks' black glyphs in one flat colour (a tint can only darken them) */
class TechMetalIcons : Disposable {
    private class Mask(val width: Int, val height: Int, val alpha: FloatArray)

    private val masks = HashMap<String, Mask?>()
    private val textures = HashMap<String, Texture>()

    /** [techName]'s icon in [state]'s metal, or null when its image cannot be read (then use [TechCardState.body]) */
    fun drawable(techName: String, state: TechCardState): Drawable? =
        make("TechIcons/$techName", "metal ${state.name}") { mask -> TechMetal.shade(mask.alpha, mask.width, mask.height, state) }

    /** The image at [path] as a silhouette in [colour], or null when it cannot be read */
    fun flat(path: String, colour: Color): Drawable? {
        val rgb = Color.rgba8888(colour) and 0xffffff00.toInt()
        return make(path, "flat $rgb") { mask -> IntArray(mask.alpha.size) { rgb or (mask.alpha[it] * 255).roundToInt() } }
    }

    private fun make(path: String, look: String, pixelsOf: (Mask) -> IntArray): Drawable? {
        val texture = textures.getOrPut("$path $look") {
            val mask = masks.getOrPut(path) { readMask(path) } ?: return null
            val pixels = pixelsOf(mask)
            val pixmap = Pixmap(mask.width, mask.height, Pixmap.Format.RGBA8888)
            pixmap.blending = Pixmap.Blending.None
            for (y in 0 until mask.height) for (x in 0 until mask.width) pixmap.drawPixel(x, y, pixels[y * mask.width + x])
            Texture(pixmap, true).also {
                it.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear)
                pixmap.dispose()
            }
        }
        return TextureRegionDrawable(TextureRegion(texture))
    }

    private fun readMask(path: String): Mask? {
        val region = ImageGetter.getDrawableOrNull(path)?.region ?: return null
        if (region is TextureAtlas.AtlasRegion && region.rotate) return null
        return try {
            val page = region.texture.textureData.getReadonlyPixmap()
            val w = region.regionWidth
            val h = region.regionHeight
            Mask(w, h, FloatArray(w * h) { (page.getPixel(region.regionX + it % w, region.regionY + it / w) and 0xff) / 255f })
        } catch (ex: Exception) {
            Log.debug("Icon $path cannot be recoloured: ${ex.message}")
            null
        }
    }

    override fun dispose() {
        textures.values.forEach { it.dispose() }
        textures.clear()
    }
}
