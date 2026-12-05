package com.unciv.ui.components.widgets

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.utils.Align
import com.unciv.ui.components.HasOwnBackground
import com.unciv.ui.components.NonTransformGroup
import com.unciv.ui.components.extensions.center
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.basescreen.BaseScreen

open class IconCircleGroup<T: Actor>(
    size: Float,
    val actor: T,
    resizeActor: Boolean = true,
    color: Color = Color.WHITE,
    circleImage: String = defaultCircle
): NonTransformGroup(), HasOwnBackground {

    val circle = ImageGetter.getImage(circleImage).apply {
        setSize(size, size)
        setColor(color)
    }

    init {
        setSize(size, size)
        addActor(circle)
        // A skin's disc and ring (Modern's bronze) replace the plain circle; the disc keeps the code's tint
        if (circleImage == defaultCircle) ringFor(size, ::skinImage)?.let { (disc, ring) ->
            circle.drawable = disc
            addActor(RingImage(ring, circle).apply { setSize(size, size) })
        }
        if (resizeActor) actor.setSize(size * 0.75f, size * 0.75f)
        actor.center(this)
        actor.setOrigin(Align.center)
        addActor(actor)
    }

    override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, parentAlpha * color.a)

    companion object {
        const val defaultCircle = "OtherIcons/Circle"
        private const val minRingSize = 24f

        /** The skin's disc and ring for a round icon of [size], or null if [image] lacks either or the icon is too
         *  small to show a ring */
        fun ringFor(size: Float, image: (String) -> Drawable?): Pair<Drawable, Drawable>? {
            if (size < minRingSize) return null
            val disc = image("General/IconDisc") ?: return null
            val ring = image("General/IconRing") ?: return null
            return disc to ring
        }

        private fun skinImage(path: String): Drawable? = if (!BaseScreen.hasSkin) null
            else BaseScreen.skinStrings.getUiImageLocation(path)?.let { ImageGetter.getDrawable(it) }
    }
}

/** A skin's ring over a round icon's edge, drawn with its [circle]'s alpha: a hidden or dimmed circle (a Color.CLEAR
 *  spacer, a deselected or disabled icon) hides or dims its ring too */
class RingImage(drawable: Drawable, private val circle: Actor) : Image(drawable) {
    fun alphaFor(parentAlpha: Float) = parentAlpha * circle.color.a
    override fun draw(batch: Batch?, parentAlpha: Float) = super.draw(batch, alphaFor(parentAlpha))
}
