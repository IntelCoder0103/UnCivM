package com.unciv.ui.images

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.unciv.json.json
import com.unciv.models.skins.SkinConfig.SkinElement
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Buttons with a label show today's flat symbol, without a disc since 2026-12-14 (owner, 2026-12-05: on a metal button the raw
 *  metal icon doesn't fit); the redrawn metal icons stay everywhere else */
@RunWith(GdxTestRunner::class)
class ButtonIconsTest {
    private val plain = TextureRegionDrawable(TextureRegion())

    @Test
    fun flatSymbolIsUsedWhenTheGameHasIt() {
        assertEquals("FlatIcons/OtherIcons/Options",
            ButtonIcons.flatName("OtherIcons/Options") { it == "FlatIcons/OtherIcons/Options" })
        assertEquals("OtherIcons/Options", ButtonIcons.flatName("OtherIcons/Options") { false })
    }

    @Test
    fun onlyRedrawnIconsAreSwapped() {
        assertEquals("UnitActionIcons/Fortify",
            ButtonIcons.redrawnName(Image(FullColourDrawable(plain, name = "UnitActionIcons/Fortify"))))
        assertNull(ButtonIcons.redrawnName(Image(plain)))
        assertNull(ButtonIcons.redrawnName(null))
    }

    @Test
    fun tintedCopyKeepsItsName() {
        val tinted = FullColourDrawable(plain, name = "OtherIcons/Close").tint(ImageGetter.CHARCOAL)
        assertEquals("OtherIcons/Close", (tinted as FullColourDrawable).name)
    }

    @Test
    fun skinSymbolIsLargerThanAPlainIcon() {
        // owner, 2026-12-14: "use icon itself without circle, so it looks better to identify" - the symbol alone,
        // larger than the text, where the skin colours its button symbols; a skin without (Minimal) keeps today's size
        assertEquals(25f, ButtonIcons.cellSize(skinSymbol = true, base = 20f))
        assertEquals(20f, ButtonIcons.cellSize(skinSymbol = false, base = 20f))
    }

    @Test
    fun mapYieldsUseTodaysColouredIcon() {
        // owner, 2026-12-05: on the map, food, production and gold must differ by colour at 12 px
        val redrawn = Image(FullColourDrawable(plain, name = "StatIcons/Food"))
        assertEquals("FlatIcons/StatIcons/Food", ButtonIcons.todaysName(redrawn) { true })
        assertNull(ButtonIcons.todaysName(redrawn) { false })  // no saved copy: keep the new icon
        assertNull(ButtonIcons.todaysName(Image(plain)) { true })  // a mod's own icon stays
    }

    /** Owner 2026-12-09, main menu: "use dark plain icon, rather than current brown metalic icon" - a skin that gives
     *  the menu buttons an icon colour gets the plain symbol in it; without one, the disc as before */
    @Test
    fun plainSymbolOnlyWhereTheSkinGivesAnIconColour() {
        val withColour = json().fromJson(SkinElement::class.java, "{iconColor: {r: 0.1, g: 0.2, b: 0.3, a: 1}}")
        assertEquals(0.2f, ButtonIcons.plainColour(withColour)!!.g, 0.001f)
        assertNull(ButtonIcons.plainColour(json().fromJson(SkinElement::class.java, "{foregroundColor: {r: 1, g: 1, b: 1, a: 1}}")))
        assertNull(ButtonIcons.plainColour(null))
    }
}
