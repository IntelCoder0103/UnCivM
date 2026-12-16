package com.unciv.ui.images

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.unciv.dev.FontDesktop
import com.unciv.testing.GdxTestRunner
import com.unciv.ui.components.fonts.Fonts
import com.unciv.ui.components.widgets.RingImage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class ButtonIconColourTest {
    @Before
    fun setUp() {
        ImageGetter.resetAtlases()
        Fonts.fontImplementation = FontDesktop()   // run alone, nothing else has set it
        ImageGetter.setNewRuleset(com.unciv.testing.TestGame().ruleset)
    }

    @Test
    fun tintingTheIconTintsItsSymbol() {
        // review, 2026-12-05: the chat button flashes its icon orange through icon.color
        val icon = ButtonIcon("OtherIcons/Chat")
        icon.color = Color.ORANGE
        assertEquals(Color.ORANGE, icon.symbolColor)
        icon.color = Color.WHITE
        assertEquals(Color.WHITE, icon.symbolColor)  // no skin: the plain white symbol
    }

    @Test
    fun ringFollowsItsCirclesAlpha() {
        // review, 2026-12-05: hidden or dimmed circles (Color.CLEAR spacers, deselected civs, disabled buttons)
        val circle = Image()
        val ring = RingImage(ImageGetter.getWhiteDotDrawable(), circle)
        circle.color.a = 0f
        assertEquals(0f, ring.alphaFor(1f), 0.001f)
        circle.color.a = 0.5f
        assertEquals(0.4f, ring.alphaFor(0.8f), 0.001f)
    }
}
