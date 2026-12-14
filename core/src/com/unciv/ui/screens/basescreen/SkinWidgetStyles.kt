package com.unciv.ui.screens.basescreen

import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.utils.JsonReader
import com.badlogic.gdx.utils.JsonValue
import com.badlogic.gdx.utils.JsonWriter
import java.io.InputStream
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Button.ButtonStyle
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox.CheckBoxStyle
import com.badlogic.gdx.scenes.scene2d.ui.List.ListStyle
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxStyle
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Slider.SliderStyle
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldStyle
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.unciv.ui.images.IconTextButton

/** Lets a UI skin draw widget states with its own images instead of one shared shape tinted by code.
 *
 *  Each style field is replaced only when the skin has the matching image (or text colour) - see the slot names
 *  below - so skins without them, Minimal included, keep today's styles exactly. */
object SkinWidgetStyles {
    private const val button = "General/Button"
    private const val positive = "General/ButtonPositive"
    private const val negative = "General/ButtonNegative"
    private const val disabled = "General/ButtonDisabled"
    private const val tab = "General/Tab"

    /** TextButton style name to its slot. "gold", "silver", "steel" and "darkbronze" are extra metal finishes a skin
     *  can give (Modern does; darkbronze is ButtonPurpose.Leave's); without their images they look like "default". */
    private val textButtonSlots = listOf(
        "default" to button, "positive" to positive, "negative" to negative,
        "gold" to "General/ButtonGold", "silver" to "General/ButtonSilver", "steel" to "General/ButtonSteel",
        "darkbronze" to "General/ButtonDarkBronze"
    )

    /** Skin.json's [skinJson] text with a skin's own shared [colors] (its config's `skinColors`) in place of its colours
     *  of the same name - before loading, as loading tints drawables with them (split pane dividers, list selection).
     *  The text itself when there are none. */
    fun withSkinColors(skinJson: String, colors: Map<String, Color>): String {
        if (colors.isEmpty()) return skinJson
        val root = JsonReader().parse(skinJson)
        val section = root.get(Color::class.java.name) ?: return skinJson
        for ((name, colour) in colors) {
            val entry = section.get(name) ?: JsonValue(JsonValue.ValueType.`object`).also { section.addChild(name, it) }
            for ((key, value) in listOf("r" to colour.r, "g" to colour.g, "b" to colour.b, "a" to colour.a)) {
                entry.remove(key)
                entry.addChild(key, JsonValue(value.toDouble()))
            }
        }
        return root.toJson(JsonWriter.OutputType.json)
    }

    /** [original]'s place and type, read as [text] instead: Skin.load reads the file it is given */
    class TextFileHandle(original: FileHandle, private val text: String) : FileHandle(original.path(), original.type()) {
        override fun read(): InputStream = text.byteInputStream()
    }

    /** Marks [button] as the one to press or the one chosen ([on]), or back to normal: the skin's "positive" style
     *  when [image] has the skin's own positive art (a tint would muddy the art), and back to the style it had; else
     *  [fallback] tinted over its look, and white again, as before */
    fun highlightPositive(button: Button, skin: Skin, image: (String) -> Drawable?, fallback: Color, on: Boolean = true) {
        val current = button.style
        if (!on) {
            if (current is PositiveStyle) button.style = current.restoreStyle else button.color = Color.WHITE
            return
        }
        if (current is PositiveStyle) return
        val positiveArt = if (image(positive) != null) skin.optional("positive", TextButtonStyle::class.java) else null
        if (positiveArt != null) button.style = PositiveStyle(positiveArt, current) else button.color = fallback
    }

    /** The positive style put on a button by [highlightPositive], remembering the style it had */
    class PositiveStyle(positive: TextButtonStyle, val restoreStyle: ButtonStyle) : TextButtonStyle(positive)

    /** @param image the skin's own image for a slot, or null
     *  @param textColor the skin's text colour (`foregroundColor`) for a slot, or null */
    fun apply(skin: Skin, image: (String) -> Drawable?, textColor: (String) -> Color?) {
        for ((name, slot) in textButtonSlots)
            skin.optional(name, TextButtonStyle::class.java)?.let { setButton(it, slot, image, textColor) }
        skin.optional("disabled", TextButtonStyle::class.java)?.let { style ->
            image(disabled)?.let { style.up = it; style.down = it; style.over = it }
            textColor(disabled)?.let { style.fontColor = it }
        }
        skin.optional("default", ButtonStyle::class.java)?.let { style ->
            image(button)?.let { style.up = it }
            image("${button}Hover")?.let { style.over = it }
            image("${button}Pressed")?.let { style.down = it }
        }
        skin.optional("default", CheckBoxStyle::class.java)?.let { style ->
            image("General/CheckBox")?.let { style.checkboxOff = it }
            image("General/CheckBoxChecked")?.let { style.checkboxOn = it }
            image("General/CheckBoxDisabled")?.let { style.checkboxOffDisabled = it }
            image("General/CheckBoxCheckedDisabled")?.let { style.checkboxOnDisabled = it }
        }
        skin.optional("default", SelectBoxStyle::class.java)?.let { style ->
            image("General/SelectBox")?.let { style.background = it }
            image("General/SelectBoxHover")?.let { style.backgroundOver = it }
            image("General/SelectBoxOpen")?.let { style.backgroundOpen = it }
            image("General/SelectBoxDisabled")?.let { style.backgroundDisabled = it }
        }
        skin.optional("default-horizontal", SliderStyle::class.java)?.let { style ->
            image("General/SliderTrack")?.let { style.background = it }
            image("General/SliderFill")?.let { style.knobBefore = it }
            image("General/SliderKnob")?.let { style.knob = it }
            image("General/SliderKnobHover")?.let { style.knobOver = it; style.knobDown = it }
        }
        image("General/ScrollKnob")?.let { knob ->
            for (name in listOf("default", "select-box-scroll", "mods-scroll"))
                skin.optional(name, ScrollPaneStyle::class.java)?.apply { vScrollKnob = knob; hScrollKnob = knob }
        }
        skin.optional("default", TextFieldStyle::class.java)?.let { style ->
            image("General/TextField")?.let { style.background = it }
            image("General/TextFieldFocus")?.let { style.focusedBackground = it }
            image("General/TextFieldDisabled")?.let { style.disabledBackground = it }
        }
        image("General/ListSelection")?.let { selection ->
            skin.optional("default", ListStyle::class.java)?.selection = selection
        }
        image("General/ListBackground")?.let { background ->
            skin.optional("default", ListStyle::class.java)?.background = background
            skin.optional("select-box-scroll", ScrollPaneStyle::class.java)?.background = background
        }
        // A list inside a drop-down's framed pane: a plain fill, so the frame isn't drawn twice
        image("General/ListFill")?.let { fill -> skin.optional("default", ListStyle::class.java)?.background = fill }
    }

    /** [slot] and its Hover, Pressed and Disabled states; the default style's disabled state is "General/ButtonDisabled" */
    private fun setButton(style: TextButtonStyle, slot: String, image: (String) -> Drawable?, textColor: (String) -> Color?) {
        image(slot)?.let { style.up = it }
        image("${slot}Hover")?.let { style.over = it }
        image("${slot}Pressed")?.let { style.down = it }
        textColor(slot)?.let { style.fontColor = it }
        textColor("${slot}Hover")?.let { style.overFontColor = it }
        textColor("${slot}Pressed")?.let { style.downFontColor = it }
        image("${slot}Disabled")?.let { style.disabled = it }
        textColor("${slot}Disabled")?.let { style.disabledFontColor = it }
    }

    /** The look of a disabled button whose style is [current]: its own disabled art and text colour when the skin
     *  gave its style one other than [shared]'s (Modern: each metal duller and darker, owner 2026-12-13), else the
     *  [shared] "disabled" style as before. [current] is left as it is, to be restored on enable. */
    fun disabledStyle(current: ButtonStyle, shared: TextButtonStyle): TextButtonStyle {
        if (current !is TextButtonStyle) return shared
        val own = current.disabled ?: return shared
        if (own === shared.up) return shared
        val colour = current.disabledFontColor ?: shared.fontColor
        return TextButtonStyle(current).apply {
            up = own; down = own; over = own; checked = null; checkedOver = null
            fontColor = colour; overFontColor = colour; downFontColor = colour
        }
    }

    /** Pads [table] - a button that sets its own fixed padding - by its skin [art]'s content padding, so its text
     *  clears the art's frame */
    fun padForArt(table: Table, art: Drawable) {
        table.pad(art.topHeight, art.leftWidth, art.bottomHeight, art.rightWidth)
    }

    /** Raises [window]'s padding to at least its background's own content padding, so content never runs under a
     *  skin's window frame - also where a popup asked for less (Options pads 0). Frameless backgrounds pad 0. */
    fun keepInsideFrame(window: Table) {
        val frame = window.background ?: return
        window.pad(
            maxOf(window.padTop, frame.topHeight), maxOf(window.padLeft, frame.leftWidth),
            maxOf(window.padBottom, frame.bottomHeight), maxOf(window.padRight, frame.rightWidth)
        )
    }

    /** Gives [button] the skin's tab look, selected or not: the art (padded so its text clears the frame) and the
     *  text colour, also on a white glyph icon. false, changing nothing, when the skin has no tab art. */
    fun styleTab(button: IconTextButton, selected: Boolean): Boolean {
        val style = tabStyle(selected) ?: return false
        button.style = style
        padForArt(button, style.up)
        tabTextColor(selected)?.let { colour ->
            button.label.color = colour
            if (isGlyphIcon(button.icon)) button.icon!!.color = colour
        }
        return true
    }

    /** Shows [row] (a list row with a background) as selected or not with the skin's art for [slot] and
     *  `[slot]Selected`, and gives its labels the slots' text colours. false, changing nothing, when the skin has no
     *  art for [slot] - the caller then marks the selection as before. */
    fun selectRow(
        row: Table, slot: String, selected: Boolean,
        image: (String) -> Drawable? = BaseScreen.skinStrings::getUiStateImage,
        textColor: (String) -> Color? = BaseScreen.skinStrings::getUIFontColor
    ): Boolean {
        val state = if (selected) "${slot}Selected" else slot
        val art = image(state) ?: image(slot) ?: return false
        row.background = art
        textColor(state)?.let { colour ->
            for (child in row.children) if (child is Label) child.color = colour
        }
        return true
    }

    /** Atlas folders whose icons are white glyphs drawn to be tinted (unlike flags or stat icons, which are coloured) */
    private val glyphFolders = listOf("OtherIcons/", "UnitPromotionIcons/", "UnitActionIcons/", "UnitIcons/")

    /** Whether [icon] is a white glyph that may take a text colour, so it stays visible on a light tab */
    fun isGlyphIcon(icon: Actor?): Boolean {
        val region = ((icon as? Image)?.drawable as? TextureRegionDrawable)?.region as? TextureAtlas.AtlasRegion
        val name = region?.name ?: return false
        return glyphFolders.any { name.startsWith(it) }
    }

    /** The text colour for a [TabbedPager][com.unciv.ui.components.widgets.TabbedPager] page button from the skin
     *  (`foregroundColor` of `General/Tab` or `General/TabSelected`), or null to keep the pager's own */
    fun tabTextColor(selected: Boolean, textColor: (String) -> Color? = BaseScreen.skinStrings::getUIFontColor): Color? =
        textColor(if (selected) "${tab}Selected" else tab)

    /** The style for a [TabbedPager][com.unciv.ui.components.widgets.TabbedPager] page button, or null when the
     *  skin has no `General/Tab` image (then the pager tints its buttons as before). */
    fun tabStyle(selected: Boolean, image: (String) -> Drawable? = BaseScreen.skinStrings::getUiStateImage): ButtonStyle? {
        val up = image(tab) ?: return null
        val selectedImage = image("${tab}Selected") ?: up
        return ButtonStyle().apply {
            this.up = if (selected) selectedImage else up
            down = selectedImage
            over = if (selected) selectedImage else image("${tab}Hover") ?: up
        }
    }
}

/** [SkinWidgetStyles.highlightPositive] in the current skin: this button is the one to press or the one chosen ([on]),
 *  or back to normal; [fallback] is the tint for skins without their own positive art */
fun Button.highlightPositive(fallback: Color = Color.GREEN, on: Boolean = true) =
    SkinWidgetStyles.highlightPositive(this, BaseScreen.skin, BaseScreen.skinStrings::getUiStateImage, fallback, on)
