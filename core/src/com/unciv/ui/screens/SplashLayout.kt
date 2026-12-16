package com.unciv.ui.screens

import kotlin.math.max

/** Where the start screen puts the scene, the title and the loading bar, in stage units with y up. */
object SplashLayout {
    data class Box(val x: Float, val y: Float, val width: Float, val height: Float)
    data class Boxes(val scene: Box, val title: Box, val bar: Box)

    /** Seconds the shimmer takes to cross the bar once */
    const val sweepSeconds = 1.6f

    fun of(screenW: Float, screenH: Float, sceneW: Float, sceneH: Float, titleW: Float, titleH: Float): Boxes {
        // The scene covers the screen; its top stays at the top so the sky and the sword are never cut.
        val scale = max(screenW / sceneW, screenH / sceneH)
        val shownW = sceneW * scale
        val shownH = sceneH * scale
        val scene = Box((screenW - shownW) / 2, screenH - shownH, shownW, shownH)

        val barW = screenW * 0.5f
        val barH = max(6f, screenH * 0.012f)
        val bar = Box((screenW - barW) / 2, screenH * 0.09f - barH, barW, barH)

        val shownTitleW = screenW * (if (screenW >= screenH) 0.32f else 0.8f)
        val shownTitleH = shownTitleW * titleH / titleW
        val title = Box((screenW - shownTitleW) / 2, screenH * 0.13f, shownTitleW, shownTitleH)

        return Boxes(scene, title, bar)
    }

    /** How much of a bar [barWidth] wide is gold when loading is [fraction] (0 to 1) done */
    fun filledWidth(barWidth: Float, fraction: Float) = barWidth * fraction.coerceIn(0f, 1f)

    fun bandWidth(barWidth: Float) = barWidth * 0.2f

    /** Left edge of the light band, relative to the bar, [seconds] after the screen appeared */
    fun bandStart(seconds: Float, barWidth: Float): Float {
        val band = bandWidth(barWidth)
        val progress = (seconds % sweepSeconds) / sweepSeconds
        return -band + progress * (barWidth + band)
    }
}
