package com.unciv.ui.images

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.models.skins.SkinConfig.SkinElement
import com.unciv.ui.components.NonTransformGroup
import com.unciv.ui.components.extensions.center
import com.unciv.ui.screens.basescreen.BaseScreen

/**
 * Buttons with a label show today's flat symbol of a redrawn icon (owner, 2026-12-05: on a metal button the raw metal
 * icon doesn't fit), alone with no disc (owner, 2026-12-14: easier to tell apart). The icon tool keeps each flat symbol as
 * `FlatIcons/<icon name>`; the redrawn metal icons stay everywhere else.
 */
object ButtonIcons {
    const val flatFolder = "FlatIcons"

    /** A skin's button symbol is this much larger than its text */
    const val symbolScale = 1.25f

    /** The size of a button's icon cell for text or icon size [base]: larger for a [skinSymbol] */
    fun cellSize(skinSymbol: Boolean, base: Float): Float = if (skinSymbol) base * symbolScale else base

    /** The icon cell size for [shown], as [forButton] made it, at text or icon size [base] */
    fun cellSize(shown: Actor?, base: Float): Float = cellSize(shown is ButtonIcon && shown.isSkinSymbol, base)

    /** [name]'s flat symbol, or [name] itself if the game has none */
    fun flatName(name: String, exists: (String) -> Boolean): String = "$flatFolder/$name".takeIf(exists) ?: name

    /** The region name of [icon] if it is a redrawn full-colour icon (an [Image] or a [Portrait] of one), else null */
    fun redrawnName(icon: Actor?): String? {
        val drawable = when (icon) {
            is Image -> icon.drawable
            is Portrait -> icon.image.drawable
            else -> null
        }
        return (drawable as? FullColourDrawable)?.name?.takeIf { it.isNotEmpty() }
    }

    /** The name of today's icon for a redrawn [icon], if the game kept it, else null (a mod's or a plain icon) */
    fun todaysName(icon: Actor?, exists: (String) -> Boolean): String? {
        val name = redrawnName(icon) ?: return null
        return flatName(name, exists).takeIf { it != name }
    }

    /** Today's icon in place of a redrawn [icon] (map yields, owner 2026-12-05: colours tell food, production and
     *  gold apart at 12 px), else [icon] itself */
    fun todaysIcon(icon: Image): Image =
        todaysName(icon, ImageGetter::imageExists)?.let { ImageGetter.getImage(it).apply { setSize(icon.width, icon.height) } } ?: icon

    /** The colour for a plain symbol (no disc) on buttons of skin element [element], if its skin gives one */
    fun plainColour(element: SkinElement?): Color? = element?.iconColor

    /** [icon] as a button shows it: a redrawn icon becomes a [ButtonIcon], any other is kept */
    fun forButton(icon: Actor?): Actor? {
        val name = redrawnName(icon) ?: return icon
        return ButtonIcon(flatName(name, ImageGetter::imageExists))
    }
}

/** A flat symbol in the skin's symbol colour (Modern's cream), alone; without a skin colour, the white symbol as today */
class ButtonIcon(symbolName: String) : NonTransformGroup() {
    private val symbol = ImageGetter.getImage(symbolName)
    private var symbolBase: Color = Color.WHITE.cpy()

    /** Whether the skin colours this symbol, and so draws it larger (Minimal shows it at today's size) */
    val isSkinSymbol: Boolean

    init {
        val skinColour = if (BaseScreen.hasSkin) BaseScreen.skinStrings.skinConfig.skinColors["icon-symbol"] else null
        isSkinSymbol = skinColour != null
        symbolBase = (skinColour ?: Color.WHITE).cpy()
        applySymbolColour()
        addActor(symbol)
    }

    /** The symbol's colour as drawn: its own colour times this icon's colour */
    val symbolColor: Color get() = symbol.color

    /** Colours the symbol (e.g. a next-turn action's colour) */
    fun setSymbolColor(colour: Color) { symbolBase = colour.cpy(); applySymbolColour() }

    /** Tinting the icon tints its symbol (the chat button flashes it orange) */
    override fun setColor(color: Color) { super.setColor(color); applySymbolColour() }
    override fun setColor(r: Float, g: Float, b: Float, a: Float) { super.setColor(r, g, b, a); applySymbolColour() }

    private fun applySymbolColour() { symbol.color = symbolBase.cpy().mul(color) }

    override fun sizeChanged() {
        super.sizeChanged()
        symbol.setSize(width, height)
        symbol.center(this)
    }
}
