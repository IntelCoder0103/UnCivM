package com.unciv.ui.images

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.unciv.json.json

/**
 * The base game's redrawn icons are full-colour metal art, listed in `jsons/FullColourIcons.json` (written by the
 * icon tool as it installs them). Today's code tints its flat white or black glyphs in many places: a dark tint there
 * only made a glyph readable on a light disc or panel, and would blacken the metal, so it is dropped; any other tint
 * means something (red cancel, gold rank, grey disabled, an orange flash) and is kept.
 */
object FullColourIcons {
    /** A tint whose every channel is below this is a contrast tint (charcoal, black, dark ink) */
    private const val darkTint = 0.4f

    /** Region names of the redrawn icons */
    var names: Set<String> = emptySet()
        private set

    fun load() {
        val file = Gdx.files.internal("jsons/FullColourIcons.json")
        names = if (file.exists()) json().fromJson(Array<String>::class.java, file).toSet() else emptySet()
    }

    /** Whether the region [regionName] from atlas [mod] ("" = the base game) is a redrawn icon: never a mod's own */
    fun appliesTo(mod: String, regionName: String, listed: Set<String> = names): Boolean =
        mod.isEmpty() && regionName in listed

    fun tintFor(tint: Color): Color =
        if (maxOf(tint.r, tint.g, tint.b) < darkTint) Color(1f, 1f, 1f, tint.a) else tint
}

/** Draws a redrawn icon with [FullColourIcons.tintFor] applied to the colour it is drawn with; [ownTint] is the
 *  mapped colour of a [tint] copy (hover, disabled); [name] (the drawable's own name) is the icon's region name, which
 *  buttons use to find its flat symbol (see [ButtonIcons]) */
class FullColourDrawable(
    private val inner: TextureRegionDrawable,
    val ownTint: Color = Color.WHITE,
    name: String = ""
) : TextureRegionDrawable(inner) {

    init {
        if (name.isNotEmpty()) this.name = name
    }

    override fun draw(batch: Batch, x: Float, y: Float, width: Float, height: Float) {
        val old = batch.packedColor
        batch.color = drawColour(batch.color)
        inner.draw(batch, x, y, width, height)
        batch.packedColor = old
    }

    override fun draw(
        batch: Batch, x: Float, y: Float, originX: Float, originY: Float,
        width: Float, height: Float, scaleX: Float, scaleY: Float, rotation: Float
    ) {
        val old = batch.packedColor
        batch.color = drawColour(batch.color)
        inner.draw(batch, x, y, originX, originY, width, height, scaleX, scaleY, rotation)
        batch.packedColor = old
    }

    private fun drawColour(batchColour: Color) = FullColourIcons.tintFor(batchColour).cpy().mul(ownTint)

    override fun tint(tint: Color): Drawable = FullColourDrawable(inner, FullColourIcons.tintFor(tint).cpy(), name ?: "")
}
