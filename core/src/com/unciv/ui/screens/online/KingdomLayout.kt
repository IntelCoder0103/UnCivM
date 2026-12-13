package com.unciv.ui.screens.online

import com.badlogic.gdx.math.Vector2
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Where the players' hexes sit on the world map (owner 2026-12-11: "design and build world-map differently from current
 * land hex ... just place infinite background, and place hex relatively"): plain hex maths, the game's own hex
 * directions, no game map under them. In map units.
 */
object KingdomLayout {
    /** Centre to corner; flat-topped hexes, as the hexagon images. Owner 2026-12-11 "make hex bigger enough to include
     *  name and icon in it": wide enough for an 8-letter name's ribbon (about 104) with the emblem above it */
    const val hexRadius = 75f
    const val hexWidth = 2 * hexRadius
    val hexHeight = sqrt(3f) * hexRadius

    /** The middle of hex ([x], [y]) */
    fun centre(x: Int, y: Int): Vector2 = HexMath.hex2WorldCoords(HexCoord(x, y)).scl(hexRadius)

    /** The hex under map point ([x], [y]) */
    fun hexAt(x: Float, y: Float): HexCoord {
        val rounded = HexMath.roundHexCoords(HexMath.world2HexCoords(Vector2(x / hexRadius, y / hexRadius)))
        return HexCoord(rounded.x.toInt(), rounded.y.toInt())
    }

    /** Half the hex's width at [y] above or below its middle */
    fun halfWidthAt(y: Float) = hexRadius - abs(y) / sqrt(3f)

    /** A ribbon's scale times the zoom kept at least this far out, so its name stays readable (owner 2026-12-11
     *  "add user name ribbon") */
    const val readableRibbon = 0.85f

    /** The scale of a [w] x [h] ribbon centred [y] above its hex's middle at [zoom]: its own size near in, larger
     *  further out to stay [readableRibbon], but never past [margin] inside its hex */
    fun ribbonScale(zoom: Float, w: Float, h: Float, y: Float, margin: Float): Float =
        fitScale(w, h, y, margin, max(1f, readableRibbon / zoom))

    /** The scale (at most [most]) at which a [w] x [h] box centred [y] above the hex's middle stays [margin] inside it */
    fun fitScale(w: Float, h: Float, y: Float, margin: Float, most: Float = 1f): Float {
        fun fits(s: Float): Boolean {
            val top = abs(y) + h * s / 2
            return top <= hexHeight / 2 - margin && w * s / 2 + margin <= halfWidthAt(top)
        }
        if (fits(most)) return most
        var low = 0f
        var high = most
        repeat(24) {
            val mid = (low + high) / 2
            if (fits(mid)) low = mid else high = mid
        }
        return low
    }

    /** What a hex shows at a zoom: everyone's names near; emblems and villages further; far out only each land's
     *  border colour (mine gold), so thousands of players stay readable (1,200-player test, 2026-12-11) */
    enum class Detail { Names, Emblems, Colours }
    const val namesFrom = 0.6f
    const val emblemsFrom = 0.45f
    const val minZoom = 0.08f
    const val maxZoom = 4f

    fun detail(zoom: Float) = when {
        zoom >= namesFrom -> Detail.Names
        zoom >= emblemsFrom -> Detail.Emblems
        else -> Detail.Colours
    }
}
