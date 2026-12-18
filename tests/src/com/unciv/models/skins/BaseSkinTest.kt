package com.unciv.models.skins

import com.badlogic.gdx.graphics.Color
import com.unciv.json.json
import com.unciv.testing.GdxTestRunner
import com.unciv.ui.images.ImageGetter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A skin built on another (owner 2026-12-18: the Realistic skin starts from Modern and redraws the main menu
 *  first): it takes every setting and picture of its base skin that it does not set itself */
@RunWith(GdxTestRunner::class)
class BaseSkinTest {
    private fun parse(text: String) = json().fromJson(SkinConfig::class.java, text)

    private val base = parse("""{
        "fallbackSkin": "Minimal", "ninePatchScale": 0.5, "font": "SkinFonts/A.ttf",
        "clearColor": {"r": 0.1, "g": 0.2, "b": 0.3, "a": 1},
        "skinColors": {"topBarText": {"r": 1, "g": 0.9, "b": 0.7, "a": 1}},
        "skinVariants": {"General/Button": {"band": "General/ButtonBand"},
                         "MainMenuScreen/MenuButton": {"band": "MainMenuScreen/MenuButtonBand"}}
    }""")

    @Test
    fun aBasedSkinTakesItsBaseSkinsSettings() {
        val own = parse("""{"baseSkin": "Modern",
            "skinVariants": {"MainMenuScreen/MenuButton": {"band": "Gold", "frame": true}}}""")
        val skin = own.inheritFrom(base)
        assertEquals("SkinFonts/A.ttf", skin.font)
        assertEquals(0.5f, skin.ninePatchScale)
        assertEquals("Minimal", skin.fallbackSkin)
        assertEquals(Color(0.1f, 0.2f, 0.3f, 1f), skin.clearColor)
        assertEquals(Color(1f, 0.9f, 0.7f, 1f), skin.skinColors["topBarText"])
        assertEquals("General/ButtonBand", skin.skinVariants["General/Button"]!!.band)
        assertEquals("Gold", skin.skinVariants["MainMenuScreen/MenuButton"]!!.band)
        assertEquals("Modern", skin.baseSkin)
    }

    @Test
    fun aBasedSkinsOwnSettingsWin() {
        val own = parse("""{"baseSkin": "Modern", "font": "SkinFonts/B.ttf", "ninePatchScale": 0.75,
            "skinColors": {"topBarText": {"r": 0, "g": 0, "b": 0, "a": 1}}}""")
        val skin = own.inheritFrom(base)
        assertEquals("SkinFonts/B.ttf", skin.font)
        assertEquals(0.75f, skin.ninePatchScale)
        assertEquals(Color.BLACK, skin.skinColors["topBarText"])
    }

    @Test
    fun inheritingLeavesTheBaseSkinAsItWas() {
        parse("""{"baseSkin": "Modern", "skinVariants": {"MainMenuScreen/MenuButton": {"band": "Gold"}}}""")
            .inheritFrom(base)
        assertEquals("MainMenuScreen/MenuButtonBand", base.skinVariants["MainMenuScreen/MenuButton"]!!.band)
    }

    @Test
    fun aBasedSkinUsesItsBaseSkinsPicturesItHasNoneOf() {
        val names = listOf("Skins/Modern/General/Button", "Skins/Modern/MainMenuScreen/MenuButton",
            "Skins/Realistic/MainMenuScreen/MenuButton", "Skins/Minimal/General/Button", "OtherIcons/Options")
        val borrowed = ImageGetter.borrowedSkinImages(names, "Realistic", "Modern")
        assertEquals("Skins/Modern/General/Button", borrowed["Skins/Realistic/General/Button"])
        assertFalse("its own picture stays", "Skins/Realistic/MainMenuScreen/MenuButton" in borrowed)
        assertEquals(1, borrowed.size)
    }

    @Test
    fun theRealisticSkinIsBuiltOnModern() {
        val realistic = json().fromJson(SkinConfig::class.java,
            com.badlogic.gdx.Gdx.files.internal("jsons/Skins/Realistic.json"))
        assertEquals("Modern", realistic.baseSkin)
        val menuButton = realistic.skinVariants["MainMenuScreen/MenuButton"]!!
        assertTrue(menuButton.frame == true)   // one whole painted picture, scaled to each button
        assertNull(menuButton.band)
    }
}
