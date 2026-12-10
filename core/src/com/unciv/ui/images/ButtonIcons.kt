package com.unciv.ui.images

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.unciv.models.skins.SkinConfig.SkinElement
import com.unciv.ui.components.NonTransformGroup
import com.unciv.ui.components.extensions.center
import com.unciv.ui.screens.basescreen.BaseScreen

/**
 * Buttons with a label show today's flat symbol of a redrawn icon, in the skin's disc and ring where the skin has them
 * (owner, 2026-12-05: on a metal button the raw metal icon doesn't fit). The icon tool keeps each flat symbol as
 * `FlatIcons/<icon name>`; the redrawn metal icons stay everywhere else.
 */
object ButtonIcons {
    const val flatFolder = "FlatIcons"

    /** A button's disc is this much larger than its text */
    const val discScale = 1.5f

    /** The size of a button's icon cell for text or icon size [base]: larger for a [disc] */
    fun cellSize(disc: Boolean, base: Float): Float = if (disc) base * discScale else base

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

/** A flat white symbol on the skin's disc and ring (Modern's dark bronze); without them, the symbol alone as today */
class ButtonIcon(symbolName: String) : NonTransformGroup() {
    private val symbol = ImageGetter.getImage(symbolName)
    private val disc: Image?
    private val ring: Image?
    private var symbolBase: Color = Color.WHITE.cpy()

    init {
        val discArt = skinImage("General/IconDisc")
        val ringArt = skinImage("General/IconRing")
        if (discArt != null && ringArt != null) {
            disc = Image(discArt).apply { color = skinColour("icon-disc", defaultDisc) }
            ring = Image(ringArt)
            addActor(disc)
            addActor(ring)
        } else {
            disc = null
            ring = null
        }
        symbolBase = skinColour("icon-symbol", Color.WHITE).cpy()
        applySymbolColour()
        addActor(symbol)
    }

    /** Whether the skin's disc is drawn (a skin without one, like Minimal, shows the symbol alone at today's size) */
    val hasDisc: Boolean get() = disc != null

    /** The symbol's colour as drawn: its own colour times this icon's colour */
    val symbolColor: Color get() = symbol.color

    /** Colours the symbol (e.g. a next-turn action's colour); the disc keeps the skin's */
    fun setSymbolColor(colour: Color) { symbolBase = colour.cpy(); applySymbolColour() }

    /** Tinting the icon tints its symbol (the chat button flashes it orange); the disc keeps the skin's colour */
    override fun setColor(color: Color) { super.setColor(color); applySymbolColour() }
    override fun setColor(r: Float, g: Float, b: Float, a: Float) { super.setColor(r, g, b, a); applySymbolColour() }

    private fun applySymbolColour() { symbol.color = symbolBase.cpy().mul(color) }

    override fun sizeChanged() {
        super.sizeChanged()
        disc?.setSize(width, height)
        ring?.setSize(width, height)
        val share = if (disc == null) 1f else symbolShare
        symbol.setSize(width * share, height * share)
        symbol.center(this)
    }

    private companion object {
        /** Share of the disc the symbol fills, as in the design */
        const val symbolShare = 0.58f
        /** The design's disc, measured from the concept (80, 57, 36) */
        val defaultDisc = Color(0.314f, 0.224f, 0.141f, 1f)

        fun skinImage(path: String): Drawable? = if (!BaseScreen.hasSkin) null
            else BaseScreen.skinStrings.getUiImageLocation(path)?.let { ImageGetter.getDrawable(it) }

        fun skinColour(name: String, default: Color): Color =
            (if (BaseScreen.hasSkin) BaseScreen.skinStrings.skinConfig.skinColors[name] else null) ?: default
    }
}
