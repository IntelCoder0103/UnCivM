package com.unciv.ui.images

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Buttons with a label show today's flat symbol in the skin's disc (owner, 2026-12-05: on a metal button the raw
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
    fun discIsLargerThanAPlainIcon() {
        // owner, 2026-12-05: Cycle and Next unit set their icon later; it gets the same disc as other buttons
        assertEquals(30f, ButtonIcons.cellSize(disc = true, base = 20f))
        assertEquals(20f, ButtonIcons.cellSize(disc = false, base = 20f))
    }

    @Test
    fun mapYieldsUseTodaysColouredIcon() {
        // owner, 2026-12-05: on the map, food, production and gold must differ by colour at 12 px
        val redrawn = Image(FullColourDrawable(plain, name = "StatIcons/Food"))
        assertEquals("FlatIcons/StatIcons/Food", ButtonIcons.todaysName(redrawn) { true })
        assertNull(ButtonIcons.todaysName(redrawn) { false })  // no saved copy: keep the new icon
        assertNull(ButtonIcons.todaysName(Image(plain)) { true })  // a mod's own icon stays
    }
}
