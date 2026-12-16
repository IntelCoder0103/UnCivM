package com.unciv.ui.screens

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.utils.Disposable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The start screen's loading bar: the titles' antique gold on a near-black track, with a light band sweeping across
 * it again and again (loading has no measured steps). Draws with its own 1x1 white texture, as the atlas is not loaded yet.
 */
class ShimmerBar : Actor(), Disposable {
    private val white = Texture(Pixmap(1, 1, Pixmap.Format.RGBA8888).apply {
        setColor(Color.WHITE)
        fill()
    })
    private var seconds = 0f

    override fun act(delta: Float) {
        super.act(delta)
        seconds = (seconds + delta) % (SplashLayout.sweepSeconds * 100)
        // the setting "continuous rendering" may be off: ask for the next frame while the bar is shown
        Gdx.graphics.requestRendering()
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        val old = batch.color.cpy()
        val edge = max(2f, height * 0.25f)
        put(batch, track, parentAlpha, x - edge, y - edge, width + 2 * edge, height + 2 * edge)
        put(batch, gold, parentAlpha, x, y, width, height)

        // the band: thin strips, brightest in the middle, cut to the bar
        val bandW = SplashLayout.bandWidth(width)
        val start = SplashLayout.bandStart(seconds, width)
        val strip = bandW / STRIPS
        for (i in 0 until STRIPS) {
            val from = max(0f, start + i * strip)
            val to = min(width, start + (i + 1) * strip)
            if (to <= from) continue
            val middle = (i + 0.5f) / STRIPS
            val strength = 1f - abs(middle - 0.5f) * 2f
            put(batch, light, parentAlpha * strength * 0.85f, x + from, y, to - from, height)
        }
        batch.color = old
    }

    private fun put(batch: Batch, colour: Color, alpha: Float, x: Float, y: Float, w: Float, h: Float) {
        batch.setColor(colour.r, colour.g, colour.b, colour.a * alpha)
        batch.draw(white, x, y, w, h)
    }

    override fun dispose() = white.dispose()

    companion object {
        private const val STRIPS = 12
        private val track = Color(30 / 255f, 14 / 255f, 8 / 255f, 1f)
        private val gold = Color(198 / 255f, 150 / 255f, 72 / 255f, 1f)
        private val light = Color(1f, 0.90f, 0.68f, 1f)
    }
}
