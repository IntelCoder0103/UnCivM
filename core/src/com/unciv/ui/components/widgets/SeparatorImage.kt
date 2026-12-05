package com.unciv.ui.components.widgets

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.Drawable

/** A line between sections (see `addSeparator`): a flat [drawable] in [colour], which it keeps in its own [color] so a
 *  skin's ink can darken it on light paper (see [PaperInkAction][com.unciv.ui.components.PaperInkAction]) */
class SeparatorImage(drawable: Drawable?, colour: Color) : Image(drawable) {
    init {
        color = colour
    }
}
