package com.unciv.ui.components

import com.badlogic.gdx.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** The colour rule for text on a skin's light paper (for example Modern's sand windows).
 *
 *  Text that already reads on the paper keeps its colour. Near-white text becomes the skin's ink. Any other colour
 *  is darkened, keeping its hue and saturation, until it reads. */
object PaperInk {
    /** WCAG AA for normal text */
    const val minContrast = 4.5f

    private fun channel(c: Float) = if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    private fun luminance(c: Color) = 0.2126f * channel(c.r) + 0.7152f * channel(c.g) + 0.0722f * channel(c.b)

    /** The WCAG contrast ratio of [a] and [b], from 1 to 21; alpha is ignored */
    fun contrast(a: Color, b: Color): Float {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    /** A new colour for text of [color] on [paper]: unchanged if it reads, [ink] if it is near-white, else darkened.
     *  Keeps [color]'s alpha. */
    fun inkFor(color: Color, ink: Color, paper: Color): Color {
        if (contrast(color, paper) >= minContrast) return Color(color)
        val hsv = FloatArray(3)
        color.toHsv(hsv)
        if (hsv[1] < 0.15f && hsv[2] > 0.8f) return Color(ink).apply { a = color.a }
        val (hue, saturation, lightness) = toHsl(color)
        var dark = 0f        // reads
        var light = lightness // does not
        repeat(12) {
            val middle = (dark + light) / 2
            if (contrast(fromHsl(hue, saturation, middle), paper) >= minContrast) dark = middle else light = middle
        }
        return fromHsl(hue, saturation, dark).apply { a = color.a }
    }

    private fun toHsl(c: Color): Triple<Float, Float, Float> {
        val high = max(c.r, max(c.g, c.b))
        val low = min(c.r, min(c.g, c.b))
        val lightness = (high + low) / 2
        if (high == low) return Triple(0f, 0f, lightness)
        val d = high - low
        val saturation = if (lightness > 0.5f) d / (2 - high - low) else d / (high + low)
        val hue = when (high) {
            c.r -> (c.g - c.b) / d + (if (c.g < c.b) 6 else 0)
            c.g -> (c.b - c.r) / d + 2
            else -> (c.r - c.g) / d + 4
        } / 6
        return Triple(hue, saturation, lightness)
    }

    private fun fromHsl(hue: Float, saturation: Float, lightness: Float): Color {
        val chroma = (1 - abs(2 * lightness - 1)) * saturation
        val h = hue * 6
        val x = chroma * (1 - abs(h % 2 - 1))
        val (r, g, b) = when {
            h < 1 -> Triple(chroma, x, 0f)
            h < 2 -> Triple(x, chroma, 0f)
            h < 3 -> Triple(0f, chroma, x)
            h < 4 -> Triple(0f, x, chroma)
            h < 5 -> Triple(x, 0f, chroma)
            else -> Triple(chroma, 0f, x)
        }
        val m = lightness - chroma / 2
        return Color(r + m, g + m, b + m, 1f)
    }
}
