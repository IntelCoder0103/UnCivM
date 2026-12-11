package com.unciv.ui.screens.worldscreen.minimap

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.unciv.GUI
import com.unciv.ui.components.extensions.setSize
import com.unciv.ui.components.input.onClick
import com.unciv.ui.components.extensions.center
import com.unciv.ui.components.widgets.IconCircleGroup
import com.unciv.ui.components.widgets.RingImage
import com.unciv.ui.screens.basescreen.BaseScreen
import com.unciv.ui.images.ImageGetter
import com.unciv.ui.screens.worldscreen.WorldScreen

/**
 * Class that unifies the behaviour of the little green map overlay toggle buttons shown next to the minimap.
 *
 * @param iconPath Path to an [Image] to display, will be fetched via [ImageGetter.getImage].
 * @param iconSize inner icon size (2f outer circle will be added).
 * @property getter A function that returns the current backing state of the toggle.
 * @property setter A function for setting the backing state of the toggle.
 */
class MapOverlayToggleButton(
    iconPath: String,
    iconSize: Float = 30f,
    private val getter: () -> Boolean,
    private val setter: (Boolean) -> Unit
) : IconCircleGroup<Image>(
    size = iconSize + 2f,
    actor = ImageGetter.getImage(iconPath).apply {
        setSize(iconSize)
    },
    resizeActor = false
) {
    /** The skin's look (M3 "dark and gold", owner 2026-12-11): a lit gold ring when on, a dull one when off, the
     *  icon's glyph in gold; null keeps today's green icon on a charcoal circle */
    private class Look(val on: Drawable, val off: Drawable, val glyph: Drawable)
    private val look: Look? = run {
        val on = skinImage(ringOn) ?: return@run null
        val off = skinImage(ringOff) ?: return@run null
        val glyph = skinImage(glyphPath(iconPath)) ?: return@run null
        Look(on, off, glyph)
    }

    init {
        circle.color = ImageGetter.CHARCOAL
        look?.let {
            children.filterIsInstance<RingImage>().forEach { ring -> ring.remove() }  // the ring is the skin's own
            circle.color = Color.WHITE
            circle.drawable = it.off
            actor.drawable = it.glyph
            actor.setSize(iconSize * 0.72f)
            actor.center(this)
        }
        onClick(::toggle)
    }

    companion object {
        const val ringOn = "WorldScreen/Minimap/ToggleOn"
        const val ringOff = "WorldScreen/Minimap/ToggleOff"
        fun glyphPath(iconPath: String) = "WorldScreen/Minimap/Toggle/" + iconPath.substringAfter("MapOverlayToggle")
        private fun skinImage(path: String): Drawable? = if (!BaseScreen.hasSkin) null
            else BaseScreen.skinStrings.getUiImageLocation(path)?.let { ImageGetter.getDrawable(it) }
    }

    /** Toggle overlay. Called on click. */
    fun toggle() {
        setter(!getter())
        GUI.setUpdateWorldOnNextRender()
        // Setting worldScreen.shouldUpdate implicitly causes this.update() to be called by the WorldScreen on the next update.
    }

    /** Update. Called via [WorldScreen.shouldUpdate] on toggle. */
    fun update() {
        look?.let { circle.drawable = if (getter()) it.on else it.off }
        actor.color.a = if (getter()) 1f else if (look != null) 0.6f else 0.5f
    }
}
