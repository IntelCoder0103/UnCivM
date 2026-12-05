package com.unciv.ui.images

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Cell
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.utils.Align
import com.unciv.Constants
import com.unciv.ui.components.extensions.toLabel
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.screens.basescreen.BaseScreen

/**
 * Translate a [String] and make a [Button] widget from it, with control over font size, font colour, an optional icon, and custom formatting.
 *
 * @param text Text of the button.
 * @property icon If non-null, [Actor] instance for icon left of the label.
 * @param fontSize Text size for [String.toLabel]. Also used to size the [icon].
 * @param fontColor Text colour for [String.toLabel].
 */
open class IconTextButton(
    text: String,
    icon: Actor? = null,
    fontSize: Int = Constants.defaultFontSize,
    val fontColor: Color = Color.WHITE
) : Button(BaseScreen.skin) {
    /** [Label] instance produced by, and with content and formatting as specified in [String.toLabel]. */
    val label = text.toLabel(fontColor, fontSize, hideIcons = true) // Since by definition we already have an icon

    /** The icon as shown: a redrawn metal icon becomes its flat symbol on the skin's disc (see [ButtonIcons]) */
    val icon: Actor? = ButtonIcons.forButton(icon)

    /** Table cell containing the [icon] if any, or `null` (that is, when no [icon] was supplied, the Cell will exist but have no Actor). */
    val iconCell: Cell<Actor> =
        if (this.icon != null) {
            val shown = this.icon
            val size = ButtonIcons.cellSize(shown is ButtonIcon && shown.hasDisc, fontSize.toFloat())
            shown.setSize(size, size)
            shown.setOrigin(Align.center)
            add(shown).size(size).padRight(fontSize / 3.0f)
        } else {
            add().padRight(fontSize / 2f)
        }

    /** Table cell instance containing the [label]. */
    val labelCell: Cell<Label> = add(label)

    /** Replaces the icon after creation (as Cycle and Next unit do), shown as [ButtonIcons] shows it, [size] for a plain
     *  icon; [colour] tints a plain icon or a disc's symbol */
    fun setIcon(icon: Actor, size: Float, colour: Color? = null) {
        val shown = ButtonIcons.forButton(icon)!!
        val cell = ButtonIcons.cellSize(shown is ButtonIcon && shown.hasDisc, size)
        shown.setSize(cell, cell)
        if (colour != null) if (shown is ButtonIcon) shown.setSymbolColor(colour) else shown.color = colour
        iconCell.setActor(shown).size(cell)
    }

    init {
        pad(10f)
        // aligned with icon
        labelCell.padTopDescent()
    }
}

/**
 * Intended for labels in tables that also contain icons, to ensure
 * the label vertically aligns correctly to the icon, respecting the baseline of the text.
 */
fun Cell<Label>.padTopDescent(): Cell<Label> {
    return padTop(Fonts.getDescenderHeight(Fonts.ORIGINAL_FONT_SIZE.toInt()) * actor.fontScaleY)
}
