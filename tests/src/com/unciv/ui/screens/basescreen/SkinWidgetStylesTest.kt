package com.unciv.ui.screens.basescreen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Button.ButtonStyle
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox.CheckBoxStyle
import com.badlogic.gdx.scenes.scene2d.ui.List.ListStyle
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxStyle
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Slider.SliderStyle
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldStyle
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureAtlas
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.utils.JsonReader
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A skin's state images (General/Button, General/ButtonHover, ...) replace the tinted shared shape in the widget
 *  styles; a skin without them keeps today's styles untouched. */
@RunWith(GdxTestRunner::class)
class SkinWidgetStylesTest {
    /** Stand-in for today's tinted shape, in every style field */
    private val shape = NamedDrawable("shape")

    private class NamedDrawable(val label: String) : BaseDrawable() {
        override fun toString() = label
    }

    private fun skinWithTodaysStyles() = Skin().apply {
        for (name in listOf("default", "positive", "negative", "disabled", "gold", "silver", "steel", "darkbronze"))
            add(name, TextButtonStyle(shape, shape, shape, null).apply { over = shape; disabled = shape; fontColor = Color.WHITE })
        add("default", ButtonStyle(shape, shape, shape).apply { over = shape })
        add("default", CheckBoxStyle().apply { checkboxOn = shape; checkboxOff = shape; checkboxOnDisabled = shape; checkboxOffDisabled = shape })
        add("default", ListStyle().apply { selection = shape; background = shape })
        for (name in listOf("default", "select-box-scroll", "mods-scroll"))
            add(name, ScrollPaneStyle().apply { vScrollKnob = shape; hScrollKnob = shape; background = shape })
        add("default", SelectBoxStyle().apply { background = shape; backgroundOver = shape; backgroundOpen = shape; backgroundDisabled = shape })
        add("default-horizontal", SliderStyle().apply { background = shape; knobBefore = shape; knob = shape; knobOver = shape; knobDown = shape })
        add("default", TextFieldStyle().apply { background = shape; focusedBackground = shape; disabledBackground = shape })
    }

    /** Images for the given slots only; a [NamedDrawable] named after its slot */
    private fun images(vararg slots: String): (String) -> Drawable? {
        val map = slots.associateWith { NamedDrawable(it) }
        return { map[it] }
    }

    private fun Skin.textButton(name: String) = get(name, TextButtonStyle::class.java)
    private fun name(d: Drawable?) = d?.toString()

    @Test
    fun buttonUsesSlotImagesWhenPresent() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images("General/Button", "General/ButtonHover", "General/ButtonPressed", "General/ButtonDisabled")) { null }
        val style = skin.textButton("default")
        assertEquals("General/Button", name(style.up))
        assertEquals("General/ButtonHover", name(style.over))
        assertEquals("General/ButtonPressed", name(style.down))
        assertEquals("General/ButtonDisabled", name(style.disabled))
        val plain = skin.get(ButtonStyle::class.java)
        assertEquals("General/Button", name(plain.up))
        assertEquals("General/ButtonHover", name(plain.over))
        assertEquals("General/ButtonPressed", name(plain.down))
    }

    @Test
    fun buttonKeepsTintedShapeWhenAbsent() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, { null }) { null }
        val style = skin.textButton("default")
        assertSame(shape, style.up)
        assertSame(shape, style.over)
        assertSame(shape, style.down)
        assertEquals(Color.WHITE, style.fontColor)
        assertSame(shape, skin.get(SelectBoxStyle::class.java).background)
    }

    @Test
    fun hoverWithoutImageKeepsTodaysHover() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images("General/Button")) { null }
        assertEquals("General/Button", name(skin.textButton("default").up))
        assertSame(shape, skin.textButton("default").over)
    }

    @Test
    fun buttonTextColoursFromForegroundColor() {
        val skin = skinWithTodaysStyles()
        val colours = mapOf("General/Button" to Color.TAN, "General/ButtonHover" to Color.GOLD,
            "General/ButtonPressed" to Color.ORANGE, "General/ButtonDisabled" to Color.GRAY)
        SkinWidgetStyles.apply(skin, images("General/Button")) { colours[it] }
        val style = skin.textButton("default")
        assertEquals(Color.TAN, style.fontColor)
        assertEquals(Color.GOLD, style.overFontColor)
        assertEquals(Color.ORANGE, style.downFontColor)
        assertEquals(Color.GRAY, style.disabledFontColor)
    }

    @Test
    fun negativeAndPositiveUseOwnSlots() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images("General/Button", "General/ButtonNegative", "General/ButtonNegativeHover",
            "General/ButtonNegativePressed", "General/ButtonPositive", "General/ButtonPositiveHover", "General/ButtonPositivePressed")) {
            if (it == "General/ButtonPositive") Color.GOLD else null
        }
        val negative = skin.textButton("negative")
        assertEquals("General/ButtonNegative", name(negative.up))
        assertEquals("General/ButtonNegativeHover", name(negative.over))
        assertEquals("General/ButtonNegativePressed", name(negative.down))
        val positive = skin.textButton("positive")
        assertEquals("General/ButtonPositive", name(positive.up))
        assertEquals("General/ButtonPositiveHover", name(positive.over))
        assertEquals("General/ButtonPositivePressed", name(positive.down))
        assertEquals(Color.GOLD, positive.fontColor)
    }

    @Test
    fun disabledStyleUsesButtonDisabled() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images("General/ButtonDisabled")) { if (it == "General/ButtonDisabled") Color.GRAY else null }
        val disabled = skin.textButton("disabled")
        assertEquals("General/ButtonDisabled", name(disabled.up))
        assertEquals("General/ButtonDisabled", name(disabled.down))
        assertEquals("General/ButtonDisabled", name(disabled.over))
        assertEquals(Color.GRAY, disabled.fontColor)
    }

    @Test
    fun checkBoxSelectSliderScrollTextFieldListMapped() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images(
            "General/CheckBox", "General/CheckBoxChecked", "General/CheckBoxDisabled", "General/CheckBoxCheckedDisabled",
            "General/SelectBox", "General/SelectBoxHover", "General/SelectBoxOpen", "General/SelectBoxDisabled",
            "General/SliderTrack", "General/SliderFill", "General/SliderKnob", "General/SliderKnobHover",
            "General/ScrollKnob", "General/TextField", "General/TextFieldFocus", "General/TextFieldDisabled",
            "General/ListSelection")) { null }

        val check = skin.get(CheckBoxStyle::class.java)
        assertEquals("General/CheckBox", name(check.checkboxOff))
        assertEquals("General/CheckBoxChecked", name(check.checkboxOn))
        assertEquals("General/CheckBoxDisabled", name(check.checkboxOffDisabled))
        assertEquals("General/CheckBoxCheckedDisabled", name(check.checkboxOnDisabled))

        val select = skin.get(SelectBoxStyle::class.java)
        assertEquals("General/SelectBox", name(select.background))
        assertEquals("General/SelectBoxHover", name(select.backgroundOver))
        assertEquals("General/SelectBoxOpen", name(select.backgroundOpen))
        assertEquals("General/SelectBoxDisabled", name(select.backgroundDisabled))

        val slider = skin.get("default-horizontal", SliderStyle::class.java)
        assertEquals("General/SliderTrack", name(slider.background))
        assertEquals("General/SliderFill", name(slider.knobBefore))
        assertEquals("General/SliderKnob", name(slider.knob))
        assertEquals("General/SliderKnobHover", name(slider.knobOver))
        assertEquals("General/SliderKnobHover", name(slider.knobDown))

        for (scroll in listOf("default", "select-box-scroll", "mods-scroll")) {
            val style = skin.get(scroll, ScrollPaneStyle::class.java)
            assertEquals("General/ScrollKnob", name(style.vScrollKnob))
            assertEquals("General/ScrollKnob", name(style.hScrollKnob))
        }

        val field = skin.get(TextFieldStyle::class.java)
        assertEquals("General/TextField", name(field.background))
        assertEquals("General/TextFieldFocus", name(field.focusedBackground))
        assertEquals("General/TextFieldDisabled", name(field.disabledBackground))

        assertEquals("General/ListSelection", name(skin.get(ListStyle::class.java).selection))
    }

    @Test
    fun listBackgroundMappedToListsAndDropDownPane() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images("General/ListBackground")) { null }
        assertEquals("General/ListBackground", name(skin.get(ListStyle::class.java).background))
        assertEquals("General/ListBackground", name(skin.get("select-box-scroll", ScrollPaneStyle::class.java).background))
        assertSame(shape, skin.get("default", ScrollPaneStyle::class.java).background)  // ordinary scroll panes keep theirs
    }

    @Test
    fun tabStyleOnlyWithTabImage() {
        assertNull(SkinWidgetStyles.tabStyle(false, images()))
        val inactive = SkinWidgetStyles.tabStyle(false, images("General/Tab", "General/TabHover", "General/TabSelected"))!!
        assertEquals("General/Tab", name(inactive.up))
        assertEquals("General/TabHover", name(inactive.over))
        val selected = SkinWidgetStyles.tabStyle(true, images("General/Tab", "General/TabHover", "General/TabSelected"))!!
        assertEquals("General/TabSelected", name(selected.up))
    }

    @Test
    fun metalButtonStylesUseOwnSlots() {
        val skin = skinWithTodaysStyles()
        val slots = listOf("Gold", "Silver", "Steel", "DarkBronze").flatMap { kind ->
            listOf("", "Hover", "Pressed", "Disabled").map { "General/Button$kind$it" }
        }
        SkinWidgetStyles.apply(skin, images(*slots.toTypedArray())) { if (it == "General/ButtonGold") Color.BROWN else null }
        for ((style, kind) in listOf("gold" to "Gold", "silver" to "Silver", "steel" to "Steel", "darkbronze" to "DarkBronze")) {
            val button = skin.textButton(style)
            assertEquals("General/Button$kind", name(button.up))
            assertEquals("General/Button${kind}Hover", name(button.over))
            assertEquals("General/Button${kind}Pressed", name(button.down))
            assertEquals("General/Button${kind}Disabled", name(button.disabled))
        }
        assertEquals(Color.BROWN, skin.textButton("gold").fontColor)
        assertEquals(Color.WHITE, skin.textButton("silver").fontColor)  // no colour for the slot: today's stays
    }

    @Test
    fun everyButtonStyleTakesItsDisabledImage() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images("General/ButtonPositiveDisabled", "General/ButtonNegativeDisabled")) {
            if (it == "General/ButtonNegativeDisabled") Color.GRAY else null
        }
        assertEquals("General/ButtonPositiveDisabled", name(skin.textButton("positive").disabled))
        assertEquals("General/ButtonNegativeDisabled", name(skin.textButton("negative").disabled))
        assertEquals(Color.GRAY, skin.textButton("negative").disabledFontColor)
    }

    @Test
    fun skinJsonDefinesMetalStylesLikeDefault() {
        val styles = JsonReader().parse(Gdx.files.internal("Skin.json"))
            .get("com.badlogic.gdx.scenes.scene2d.ui.TextButton\$TextButtonStyle")
        val default = styles.get("default")
        for (name in listOf("gold", "silver", "steel", "darkbronze")) {
            val style = styles.get(name)
            assertTrue(name, style != null)
            for (field in listOf("font", "up", "down", "over")) // without skin art they look like today's buttons
                assertEquals("$name.$field", default.getString(field), style.getString(field))
        }
    }

    @Test
    fun tabTextColourFromSkin() {
        val colours = mapOf("General/Tab" to Color.BROWN, "General/TabSelected" to Color.WHITE)
        assertEquals(Color.BROWN, SkinWidgetStyles.tabTextColor(false) { colours[it] })
        assertEquals(Color.WHITE, SkinWidgetStyles.tabTextColor(true) { colours[it] })
        assertNull(SkinWidgetStyles.tabTextColor(true) { null })
    }

    @Test
    fun onlyWhiteGlyphIconsFollowTabTextColour() {
        val texture = Texture(Pixmap(4, 4, Pixmap.Format.RGBA8888))
        fun icon(name: String) = Image(TextureAtlas.AtlasRegion(texture, 0, 0, 4, 4).apply { this.name = name })
        assertTrue(SkinWidgetStyles.isGlyphIcon(icon("OtherIcons/Options")))
        assertTrue(SkinWidgetStyles.isGlyphIcon(icon("UnitPromotionIcons/Scouting")))
        assertFalse(SkinWidgetStyles.isGlyphIcon(icon("FlagIcons/English")))  // coloured art keeps its colours
        assertFalse(SkinWidgetStyles.isGlyphIcon(icon("StatIcons/Gold")))
        assertFalse(SkinWidgetStyles.isGlyphIcon(Label("x", Label.LabelStyle(BitmapFont(), Color.WHITE))))
        assertFalse(SkinWidgetStyles.isGlyphIcon(null))
    }

    @Test
    fun dropDownFrameDrawnOnceWithListFill() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images("General/ListBackground", "General/ListFill")) { null }
        assertEquals("General/ListBackground", name(skin.get("select-box-scroll", ScrollPaneStyle::class.java).background))
        assertEquals("General/ListFill", name(skin.get(ListStyle::class.java).background))  // no second frame inside
    }

    @Test
    fun tabButtonTakesTheArtsPadding() {
        // Tab buttons set a fixed 10 px padding; with framed tab art the text must clear the frame instead
        val up = NamedDrawable("General/Tab").apply { leftWidth = 24f; rightWidth = 23f; topHeight = 10f; bottomHeight = 9f }
        val tab = Table().apply { pad(10f) }
        SkinWidgetStyles.padForArt(tab, up)
        assertEquals(listOf(10f, 24f, 9f, 23f), listOf(tab.padTop, tab.padLeft, tab.padBottom, tab.padRight))
    }

    @Test
    fun contentKeptInsideTheWindowFrame() {
        // Owner: content ran under the window frame where a popup padded less than the frame (Options pads 0)
        val frame = NamedDrawable("General/Popup/InnerTable").apply { leftWidth = 20f; rightWidth = 20f; topHeight = 20f; bottomHeight = 20f }
        fun Table.pads() = listOf(padTop, padLeft, padBottom, padRight)
        val options = Table().apply { background = frame; pad(0f) }
        SkinWidgetStyles.keepInsideFrame(options)
        assertEquals(listOf(20f, 20f, 20f, 20f), options.pads())
        val roomy = Table().apply { background = frame; pad(30f, 25f, 30f, 25f) }
        SkinWidgetStyles.keepInsideFrame(roomy)
        assertEquals(listOf(30f, 25f, 30f, 25f), roomy.pads())  // more than the frame needs: kept
        val frameless = Table().apply { pad(0f) }                 // Minimal: no frame, nothing changes
        SkinWidgetStyles.keepInsideFrame(frameless)
        assertEquals(listOf(0f, 0f, 0f, 0f), frameless.pads())
    }

    @Test
    fun rowSelectionUsesSkinArtAndTextColour() {
        val name = Label("Archer", Label.LabelStyle(BitmapFont(), Color.WHITE))
        val row = Table().apply { add(name) }
        val colours = mapOf("Row" to Color.TAN, "RowSelected" to Color.BROWN)
        assertTrue(SkinWidgetStyles.selectRow(row, "Row", true, images("Row", "RowSelected")) { colours[it] })
        assertEquals("RowSelected", name(row.background))
        assertEquals(Color.BROWN, name.color)
        SkinWidgetStyles.selectRow(row, "Row", false, images("Row", "RowSelected")) { colours[it] }
        assertEquals("Row", name(row.background))
        assertEquals(Color.TAN, name.color)
        // without the skin's art the caller keeps today's tint
        assertFalse(SkinWidgetStyles.selectRow(row, "Row", true, images()) { null })
    }

    @Test
    fun skinColorsReplaceTheSharedColoursBeforeLoading() {
        // Skin.json tints drawables with its colours while loading (the split pane's divider, list selection...):
        // a skin's own colours must be in place by then, so they go into the text that is loaded
        val skinJson = """{"com.badlogic.gdx.graphics.Color":{"color":{"r":0.2,"g":0.3,"b":0.5,"a":1},"white":{"r":1,"g":1,"b":1,"a":1}},
            |"com.badlogic.gdx.scenes.scene2d.ui.Skin${'$'}TintedDrawable":{"handle":{"name":"Rectangle","color":"color"}}}""".trimMargin()
        val patched = SkinWidgetStyles.withSkinColors(skinJson, mapOf("color" to Color(0.4f, 0.27f, 0.16f, 1f)))
        val colours = JsonReader().parse(patched).get("com.badlogic.gdx.graphics.Color")
        assertEquals(0.4f, colours.get("color").getFloat("r"), 0.001f)
        assertEquals(0.16f, colours.get("color").getFloat("b"), 0.001f)
        assertEquals(1f, colours.get("white").getFloat("b"), 0.001f)
        assertEquals("color", JsonReader().parse(patched).get("com.badlogic.gdx.scenes.scene2d.ui.Skin${'$'}TintedDrawable").get("handle").getString("color"))
        assertSame(skinJson, SkinWidgetStyles.withSkinColors(skinJson, emptyMap()))  // Minimal: loaded as it is
    }

    @Test
    fun positiveHighlightUsesTheSkinsOwnPositiveArt() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images("General/ButtonPositive"), { null })
        val button = com.badlogic.gdx.scenes.scene2d.ui.Button(skin)
        SkinWidgetStyles.highlightPositive(button, skin, images("General/ButtonPositive"), Color.GREEN)
        assertEquals("General/ButtonPositive", button.style.up.toString())
        assertEquals(Color.WHITE, button.color)  // no tint over the art
    }

    @Test
    fun positiveHighlightTintsWhenTheSkinHasNoPositiveArt() {
        val skin = skinWithTodaysStyles()
        val button = com.badlogic.gdx.scenes.scene2d.ui.Button(skin)
        val before = button.style
        SkinWidgetStyles.highlightPositive(button, skin, images(), Color.GREEN)
        assertSame(before, button.style)
        assertEquals(Color.GREEN, button.color)
    }

    @Test
    fun positiveHighlightIsUndoneToTheStyleItHad() {
        val skin = skinWithTodaysStyles()
        SkinWidgetStyles.apply(skin, images("General/ButtonPositive"), { null })
        val button = com.badlogic.gdx.scenes.scene2d.ui.Button(skin)
        val before = button.style
        SkinWidgetStyles.highlightPositive(button, skin, images("General/ButtonPositive"), Color.GREEN)
        SkinWidgetStyles.highlightPositive(button, skin, images("General/ButtonPositive"), Color.GREEN)  // twice: still one level
        SkinWidgetStyles.highlightPositive(button, skin, images("General/ButtonPositive"), Color.GREEN, on = false)
        assertSame(before, button.style)
    }

    @Test
    fun positiveTintIsUndoneToWhite() {
        val skin = skinWithTodaysStyles()
        val button = com.badlogic.gdx.scenes.scene2d.ui.Button(skin)
        SkinWidgetStyles.highlightPositive(button, skin, images(), Color.GREEN)
        SkinWidgetStyles.highlightPositive(button, skin, images(), Color.GREEN, on = false)
        assertEquals(Color.WHITE, button.color)
    }

    /** Owner 2026-12-13, picked A: a disabled button wears its own metal's disabled art (a green button stays a duller
     *  green), not the one shared grey "disabled" style, and that state's text colour */
    @Test
    fun disabledButtonKeepsItsOwnMetal() {
        val shared = TextButtonStyle(shape, shape, shape, null).apply { fontColor = Color.GRAY }
        val ownOff = NamedDrawable("General/ButtonPositiveDisabled")
        val positive = TextButtonStyle(NamedDrawable("on"), NamedDrawable("down"), null, null).apply {
            over = NamedDrawable("over"); disabled = ownOff; fontColor = Color.WHITE; disabledFontColor = Color.TAN
        }
        val off = SkinWidgetStyles.disabledStyle(positive, shared)
        for (drawable in listOf(off.up, off.down, off.over)) assertSame(ownOff, drawable)
        assertEquals(Color.TAN, off.fontColor)
        assertEquals(Color.TAN, off.overFontColor ?: off.fontColor)
        assertEquals(Color.WHITE, positive.fontColor)   // the button's own style is untouched, to restore later
    }

    @Test
    fun buttonWithoutItsOwnDisabledArtTakesTheSharedStyle() {
        val shared = TextButtonStyle(shape, shape, shape, null).apply { fontColor = Color.GRAY }
        assertSame(shared, SkinWidgetStyles.disabledStyle(ButtonStyle(shape, shape, shape), shared))
        assertSame(shared, SkinWidgetStyles.disabledStyle(TextButtonStyle(shape, shape, shape, null), shared))
    }
}
