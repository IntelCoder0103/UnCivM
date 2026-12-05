package com.unciv.ui.components

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.unciv.testing.GdxTestRunner
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.widgets.SeparatorImage
import com.unciv.ui.components.widgets.ScalingTableWrapper
import com.unciv.ui.images.ImageGetter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Text on a skin's sand windows turns into dark ink; buttons and panels with their own background keep theirs */
@RunWith(GdxTestRunner::class)
class PaperInkActionTest {
    private val paper = Color.valueOf("e8caa1ff")
    private val ink = Color.valueOf("342418ff")
    private val font = BitmapFont()

    private lateinit var table: Table
    private lateinit var white: Label
    private lateinit var gold: Label
    private lateinit var charcoal: Label
    private lateinit var button: TextButton
    private lateinit var panel: Table
    private lateinit var onPanel: Label
    private lateinit var checkBox: CheckBox

    private fun label(colour: Color) = Label("x", Label.LabelStyle(font, colour))
    private fun effective(l: Label) = Color(l.style.fontColor).mul(l.color)

    @Before
    fun setUp() {
        white = label(Color.WHITE)
        gold = label(Color.GOLD)
        charcoal = label(ImageGetter.CHARCOAL)
        button = TextButton("b", TextButton.TextButtonStyle(null, null, null, font).apply { fontColor = Color.WHITE })
        onPanel = label(Color.WHITE)
        panel = Table().apply { background = object : BaseDrawable() {}; add(onPanel) }
        checkBox = CheckBox("c", CheckBox.CheckBoxStyle(null, null, font, Color.WHITE))
        table = Table().apply {
            add(white); add(gold); add(charcoal); add(button); add(panel); add(checkBox)
        }
        table.applyInk(ink, paper)
        table.act(0f)
    }

    @Test
    fun whiteLabelGetsInk() {
        assertEquals(ink, effective(white))
    }

    @Test
    fun goldLabelDarkened() {
        assertTrue(PaperInk.contrast(effective(gold), paper) >= 4.5f)
    }

    @Test
    fun charcoalLabelUntouched() {
        val before = label(ImageGetter.CHARCOAL)
        val style = before.style
        Table().apply { add(before); applyInk(ink, paper); act(0f) }
        assertSame(style, before.style)
    }

    @Test
    fun buttonAndBackgroundedSubtablesSkipped() {
        assertEquals(Color.WHITE, button.style.fontColor)
        assertEquals(Color.WHITE, effective(onPanel))
    }

    @Test
    fun checkBoxOnPaperGetsInk() {
        assertEquals(ink, checkBox.style.fontColor)
    }

    @Test
    fun seeThroughBackgroundIsNotAPanel() {
        val label = label(Color.WHITE)
        val region = TextureRegion(Texture(Pixmap(8, 8, Pixmap.Format.RGBA8888)))
        val clear = NinePatchDrawable(NinePatch(region, 2, 2, 2, 2)).tint(Color.CLEAR)
        val pager = Table().apply { background = clear; add(label) }
        Table().apply { add(pager); applyInk(ink, paper); act(0f) }
        assertEquals(ink, effective(label))
    }

    @Test
    fun secondActChangesNothing() {
        val styles = listOf(white.style, gold.style, charcoal.style, checkBox.style)
        table.act(0f)
        assertEquals(styles, listOf(white.style, gold.style, charcoal.style, checkBox.style))
        for ((a, b) in styles.zip(listOf(white.style, gold.style, charcoal.style, checkBox.style))) assertSame(a, b)
    }

    @Test
    fun removingTheInkRestoresTheColours() {
        // A list row that was the selected (sand) one goes back to bronze: its text must be light again
        val cost = label(Color.WHITE).apply { setText("31${Fonts.production}") }
        val line = SeparatorImage(null, Color.WHITE)
        val row = Table().apply { add(cost); add(line) }
        table.add(row)
        table.act(0f)
        assertEquals(ink, effective(white))
        table.applyInk(null, paper)
        assertEquals(Color.WHITE, effective(white))
        assertEquals(Color.GOLD, effective(gold))
        assertEquals("31${Fonts.production}", cost.text.toString())
        assertEquals(Color.WHITE, effective(cost))
        assertEquals(Color.WHITE, line.color)
        assertEquals(Color.WHITE, checkBox.style.fontColor)
    }

    @Test
    fun relinksLabelWhoseStyleChangedLater() {
        white.style = Label.LabelStyle(font, Color.WHITE)
        table.act(0f)
        assertEquals(ink, effective(white))
    }

    @Test
    fun applyInkNullRemovesTheAction() {
        table.applyInk(ink, paper)
        assertEquals(1, table.actions.count { it is PaperInkAction })  // never two
        table.applyInk(null, paper)
        assertEquals(0, table.actions.count { it is PaperInkAction })
        val fresh = label(Color.WHITE)
        table.add(fresh)
        table.act(0f)
        assertNotSame(ink, fresh.style.fontColor)
        assertEquals(Color.WHITE, effective(fresh))
    }

    @Test
    fun iconsInTextKeepTheirColours() {
        // Icons in text are font glyphs tinted by the text colour: dark ink would turn them into dark blobs.
        // So the words get the ink through markup, the icons stay untinted
        val words = label(Color.WHITE).apply { setText("Granary (+2 ${Fonts.food}Food)") }
        val table = Table().apply { add(words); applyInk(ink, paper); act(0f) }
        val hex = "[#${ink}]"
        assertEquals("${hex}Granary (+2 []${Fonts.food}${hex}Food)", words.text.toString())
        assertEquals(Color.WHITE, effective(words))
        table.act(0f)  // already inked: unchanged
        assertEquals("${hex}Granary (+2 []${Fonts.food}${hex}Food)", words.text.toString())
        words.setText("Shrine ${Fonts.faith}")  // new text from the game: inked again
        table.act(0f)
        assertEquals("${hex}Shrine []${Fonts.faith}${hex}", words.text.toString())
    }

    @Test
    fun textWithItsOwnMarkupLeftAlone() {
        val marked = label(Color.WHITE).apply { setText("[RED]Danger${Fonts.strength}[]") }
        val style = marked.style
        Table().apply { add(marked); applyInk(ink, paper); act(0f) }
        assertEquals("[RED]Danger${Fonts.strength}[]", marked.text.toString())
        assertSame(style, marked.style)
    }

    @Test
    fun iconsArrivingInAnInkedLabelKeepTheirColours() {
        // The tech picker's description starts empty (inked through its style), then gets text with icons
        val description = label(Color.WHITE)
        val table = Table().apply { add(description); applyInk(ink, paper); act(0f) }
        assertEquals(ink, effective(description))
        description.setText("Granary ${Fonts.food}")
        table.act(0f)
        assertEquals("[#${ink}]Granary []${Fonts.food}[#${ink}]", description.text.toString())
        assertEquals(Color.WHITE, effective(description))  // icons untinted
    }

    @Test
    fun whiteGlyphIconsTakeTheInkLikeWords() {
        // White glyphs (turns, movement, strength...) would be white on sand untinted; coloured ones keep their colour
        val cost = label(Color.WHITE).apply { setText("31${Fonts.production}7${Fonts.turn}") }
        val moves = label(Color.WHITE).apply { setText("2${Fonts.movement}") }
        Table().apply { add(cost); add(moves); applyInk(ink, paper); act(0f) }
        assertEquals("[#${ink}]31[]${Fonts.production}[#${ink}]7${Fonts.turn}", cost.text.toString())
        assertEquals("2${Fonts.movement}", moves.text.toString())  // no coloured icon: plain ink, glyph included
        assertEquals(ink, effective(moves))
    }

    @Test
    fun scalingWrapperInksTheTextOnItsBackground() {
        // The world screen's top bar rows keep their background on the wrapper's inner table, which the walker would
        // otherwise take for a panel of its own
        val label = label(Color.WHITE)
        val wrapper = ScalingTableWrapper().apply { background = object : BaseDrawable() {}; add(label) }
        wrapper.applyInk(ink, paper)
        wrapper.act(0f)
        assertEquals(ink, effective(label))
    }

    @Test
    fun separatorsOnPaperTakeTheInk() {
        // A white line between sections vanishes on sand; a dark one already reads and keeps its colour
        val light = SeparatorImage(null, Color.WHITE)
        val dark = SeparatorImage(null, ImageGetter.CHARCOAL)
        Table().apply { add(light); add(dark); applyInk(ink, paper); act(0f) }
        assertTrue(PaperInk.contrast(light.color, paper) >= PaperInk.minContrast)
        assertEquals(ImageGetter.CHARCOAL, dark.color)
    }

    private fun glyph(name: String) = com.badlogic.gdx.scenes.scene2d.ui.Image(
        com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(
            com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion(TextureRegion(Texture(Pixmap(4, 4, Pixmap.Format.RGBA8888)))).apply { this.name = name }
        )
    )

    @Test
    fun whiteGlyphImagesOnPaperTakeTheInk() {
        // White glyph icons (links, arrows) vanish on sand; full-colour images (flags, logos) keep their colours
        val link = glyph("OtherIcons/Link")
        val flag = glyph("FlagIcons/UK")
        Table().apply { add(link); add(flag); applyInk(ink, paper); act(0f) }
        assertTrue(PaperInk.contrast(link.color, paper) >= PaperInk.minContrast)
        assertEquals(Color.WHITE, flag.color)
    }

    @Test
    fun roundIconsKeepTheirOwnColours() {
        // A round icon (IconCircleGroup, Portrait) has its own disc behind its glyph or label - the slider's -/+
        // buttons - so its content is not on the paper
        val sign = label(Color.WHITE)
        val round = object : com.badlogic.gdx.scenes.scene2d.Group(), HasOwnBackground {}.apply { addActor(sign) }
        Table().apply { add(round); applyInk(ink, paper); act(0f) }
        assertEquals(Color.WHITE, effective(sign))
    }
}
