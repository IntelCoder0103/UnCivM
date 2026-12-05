package com.unciv.ui.components

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.scenes.scene2d.Action
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Container
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.IntMap
import com.badlogic.gdx.utils.ObjectMap
import com.badlogic.gdx.utils.ObjectSet
import com.unciv.models.skins.SkinStrings
import com.unciv.models.stats.Stat
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.widgets.SeparatorImage
import com.unciv.ui.screens.basescreen.BaseScreen

/** Keeps the text on its target - a skin's light paper - readable: every frame, labels, check boxes and separator
 *  lines whose colour doesn't read on [paper] get [PaperInk.inkFor] colours.
 *
 *  White glyph icons (see [glyphFolders]) take the ink too. Buttons, round icons and portraits ([HasOwnBackground]),
 *  and tables or containers with a background of their own, are left alone: their text sits on that
 *  background, not on the paper. Check boxes are restyled because their label sits on the paper.
 *  Never finishes; remove it with [applyInk] `null`. */
class PaperInkAction(val ink: Color, val paper: Color) : Action() {
    private val labelStyles = ObjectMap<BitmapFont, IntMap<Label.LabelStyle>>()
    private val checkBoxStyles = ObjectMap<CheckBox.CheckBoxStyle, CheckBox.CheckBoxStyle>()
    private val inkedCheckBoxStyles = ObjectSet<CheckBox.CheckBoxStyle>()
    private val effective = Color()
    /** How to undo each change, recorded before the first one (see [restore]) */
    private val originals = ObjectMap<Actor, () -> Unit>()
    private val producedLabelStyles = ObjectSet<Label.LabelStyle>()

    /** Puts back every colour, style and text this action changed - when the paper goes (e.g. a selected sand row
     *  turns back into a bronze one) */
    fun restore() {
        for (undo in originals.values()) undo()
        originals.clear()
    }

    private fun remember(label: Label) {
        if (producedLabelStyles.contains(label.style)) return  // already ours: the original is recorded
        val style = label.style
        val colour = label.color.cpy()
        val text = label.text.toString()
        originals.put(label) { label.style = style; label.color = colour; label.setText(text) }
    }

    private fun remember(actor: Actor) {
        if (originals.containsKey(actor)) return
        val colour = actor.color.cpy()
        originals.put(actor) { actor.color = colour }
    }

    override fun act(delta: Float): Boolean {
        (target as? Group)?.let { walk(it) }
        return false
    }

    private fun walk(group: Group) {
        val children = group.children
        for (i in 0 until children.size) {
            when (val child = children[i]) {
                is Label -> ink(child)
                is CheckBox -> ink(child)
                is HasOwnBackground -> Unit
                is SeparatorImage -> ink(child)
                is Image -> ink(child)
                is Button -> Unit
                is Table -> if (!hasOwnBackground(child.background)) walk(child)
                is Container<*> -> if (!hasOwnBackground(child.background)) walk(child)
                is Group -> walk(child)
            }
        }
    }

    private fun hasOwnBackground(background: Drawable?) = when (background) {
        null -> false
        is NinePatchDrawable -> background.patch.color.a > 0f
        is SpriteDrawable -> background.sprite.color.a > 0f
        else -> true
    }

    private fun ink(label: Label) {
        val style = label.style
        if (style.background != null) return
        val text = label.text
        if (text.contains('[')) return  // colours itself with markup
        effective.set(style.fontColor ?: Color.WHITE).mul(label.color)
        // Icons need an untinted label even when the words already read (e.g. inked before the icons arrived)
        if (text.any(::isIcon)) return inkAroundIcons(label, text)
        if (PaperInk.contrast(effective, paper) >= PaperInk.minContrast) return
        remember(label)
        val inked = PaperInk.inkFor(effective, ink, paper).apply { a = style.fontColor?.a ?: 1f }
        val byColour = labelStyles.get(style.font) ?: IntMap<Label.LabelStyle>().also { labelStyles.put(style.font, it) }
        val key = Color.rgba8888(inked)
        val inkedStyle = byColour.get(key) ?: Label.LabelStyle(style).apply { fontColor = inked }
            .also { byColour.put(key, it); producedLabelStyles.add(it) }
        label.style = inkedStyle
        label.color.set(1f, 1f, 1f, label.color.a)
    }

    /** Icons in text are font glyphs tinted by the text colour - ink would make them dark blobs. So the label turns
     *  white and its words get the ink through markup, which the icons step out of (`[]`) */
    private fun inkAroundIcons(label: Label, text: CharSequence) {
        remember(label)
        val colour = "[#${PaperInk.inkFor(effective, ink, paper)}]"
        val marked = StringBuilder(colour)
        for (char in text) {
            if (isIcon(char)) marked.append("[]").append(char).append(colour) else marked.append(char)
        }
        val style = label.style
        if (style.fontColor != Color.WHITE) {
            val byColour = labelStyles.get(style.font) ?: IntMap<Label.LabelStyle>().also { labelStyles.put(style.font, it) }
            val key = Color.rgba8888(Color.WHITE)
            label.style = byColour.get(key) ?: Label.LabelStyle(style).apply { fontColor = Color.WHITE }
                .also { byColour.put(key, it); producedLabelStyles.add(it) }
        }
        label.color.set(1f, 1f, 1f, label.color.a)
        label.setText(marked)
    }

    /** A glyph drawn from a coloured image: stat and great people symbols, and the ruleset icons (private use area).
     *  White glyphs (turns, movement, strength...) are left in the text, so they take the ink like the words. */
    private fun isIcon(char: Char) = char in colouredSymbols || char.code in 0xE000..0xF8FF

    private companion object {
        val glyphFolders = listOf("OtherIcons/", "UnitActionIcons/")
        val colouredSymbols = Stat.fontChars + setOf(
            Fonts.greatArtist, Fonts.greatEngineer, Fonts.greatGeneral, Fonts.greatMerchant, Fonts.greatScientist
        )
    }

    private fun ink(checkBox: CheckBox) {
        val style = checkBox.style
        if (inkedCheckBoxStyles.contains(style)) return
        if (PaperInk.contrast(style.fontColor ?: Color.WHITE, paper) >= PaperInk.minContrast) return
        if (!originals.containsKey(checkBox)) originals.put(checkBox) { checkBox.style = style }
        val inkedStyle = checkBoxStyles.get(style) ?: CheckBox.CheckBoxStyle(style).apply {
            fontColor = inkFor(fontColor ?: Color.WHITE)
            downFontColor = downFontColor?.let(::inkFor)
            overFontColor = overFontColor?.let(::inkFor)
            focusedFontColor = focusedFontColor?.let(::inkFor)
            disabledFontColor = disabledFontColor?.let(::inkFor)
            checkedFontColor = checkedFontColor?.let(::inkFor)
            checkedDownFontColor = checkedDownFontColor?.let(::inkFor)
            checkedOverFontColor = checkedOverFontColor?.let(::inkFor)
            checkedFocusedFontColor = checkedFocusedFontColor?.let(::inkFor)
        }.also {
            checkBoxStyles.put(style, it)
            inkedCheckBoxStyles.add(it)
        }
        checkBox.style = inkedStyle
    }

    /** White glyph icons (a link, an arrow) from the folders that hold only glyphs; full-colour images keep theirs */
    private fun ink(image: Image) {
        val name = ((image.drawable as? TextureRegionDrawable)?.region as? TextureAtlas.AtlasRegion)?.name ?: return
        if (glyphFolders.none { name.startsWith(it) }) return
        if (PaperInk.contrast(image.color, paper) >= PaperInk.minContrast) return
        remember(image)
        image.color = PaperInk.inkFor(image.color, ink, paper).apply { a = image.color.a }
    }

    private fun ink(separator: SeparatorImage) {
        if (PaperInk.contrast(separator.color, paper) >= PaperInk.minContrast) return
        remember(separator)
        separator.color = PaperInk.inkFor(separator.color, ink, paper).apply { a = separator.color.a }
    }

    private fun inkFor(color: Color) = PaperInk.inkFor(color, ink, paper)
}

/** Gives this actor a [PaperInkAction] with [ink] on [paper], replacing any it had (whose changes are undone first);
 *  `null` [ink] removes it */
fun Actor.applyInk(ink: Color?, paper: Color) {
    for (i in actions.size - 1 downTo 0)
        (actions[i] as? PaperInkAction)?.let { it.restore(); removeAction(it) }
    if (ink != null) addAction(PaperInkAction(ink, paper))
}

/** Text on this actor - whose background is the skin's [path] - reads on the skin's paper, if the skin makes [path]
 *  paper (its `inkColor`); otherwise nothing changes. Call it next to the `getUiBackground` call for [path]. */
fun Actor.setInkFor(path: String, skinStrings: SkinStrings = BaseScreen.skinStrings) =
    applyInk(skinStrings.getInkColor(path), skinStrings.paperColor)
