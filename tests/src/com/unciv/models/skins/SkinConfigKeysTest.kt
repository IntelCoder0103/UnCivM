package com.unciv.models.skins

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.unciv.ui.images.ImageGetter
import com.unciv.json.json
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The skin-config keys added for the Classic skin: all optional, and a mod config that leaves them out keeps them. */
@RunWith(GdxTestRunner::class)
class SkinConfigKeysTest {
    private val testSkins = listOf("ScaleTest", "InkTest")

    @After
    fun removeTestSkins() { testSkins.forEach { SkinCache.remove(it) } }

    private fun parse(text: String) = json().fromJson(SkinConfig::class.java, text)

    @Test
    fun newKeysDefaultToNull() {
        val c = SkinConfig()
        assertNull(c.ninePatchScale)
        assertNull(c.font)
        assertNull(c.titleFont)
        assertNull(c.paperColor)
    }

    @Test
    fun updateConfigKeepsUnsetNewKeys() {
        val base = SkinConfig().apply {
            ninePatchScale = 0.5f
            font = "fonts/A.ttf"
            titleFont = "fonts/B.ttf"
            paperColor = Color.TAN.cpy()
        }
        base.updateConfig(SkinConfig())  // a mod config that sets none of them
        assertEquals(0.5f, base.ninePatchScale)
        assertEquals("fonts/A.ttf", base.font)
        assertEquals("fonts/B.ttf", base.titleFont)
        assertEquals(Color.TAN, base.paperColor)
    }

    @Test
    fun updateConfigOverridesSetNewKeys() {
        val base = SkinConfig().apply { ninePatchScale = 0.5f; font = "fonts/A.ttf" }
        base.updateConfig(SkinConfig().apply { ninePatchScale = 0.75f; font = "fonts/C.ttf" })
        assertEquals(0.75f, base.ninePatchScale)
        assertEquals("fonts/C.ttf", base.font)
    }

    @Test
    fun cloneKeepsNewKeys() {
        val c = SkinConfig().apply { ninePatchScale = 0.5f; titleFont = "fonts/B.ttf" }.clone()
        assertEquals(0.5f, c.ninePatchScale)
        assertEquals("fonts/B.ttf", c.titleFont)
    }

    @Test
    fun skinColorsParsedMergedAndCloned() {
        // A skin's own shared colours (Skin.json's "color", "highlight", ...): a mod adds or replaces single ones
        val base = parse("""{"skinColors":{"color":{"r":0.3,"g":0.2,"b":0.1,"a":1},"pressed":{"r":0.2,"g":0.1,"b":0,"a":1}}}""")
        assertEquals(Color(0.3f, 0.2f, 0.1f, 1f), base.skinColors["color"])
        base.updateConfig(parse("""{"skinColors":{"color":{"r":1,"g":0,"b":0,"a":1}}}"""))
        assertEquals(Color.RED, base.skinColors["color"])
        assertEquals(Color(0.2f, 0.1f, 0f, 1f), base.clone().skinColors["pressed"])
        assertEquals(0, SkinConfig().skinColors.size)
    }

    @Test
    fun scalePrecedence() {  // variant scale > skin scale > 1
        SkinCache["ScaleTest"] = parse("""{"ninePatchScale":0.5,"skinVariants":{"A/B":{"scale":0.25}}}""")
        val s = SkinStrings("ScaleTest")
        assertEquals(0.25f, s.ninePatchScaleFor("A/B"))
        assertEquals(0.5f, s.ninePatchScaleFor("C/D"))
        SkinCache["ScaleTest"] = SkinConfig()
        assertEquals(1f, SkinStrings("ScaleTest").ninePatchScaleFor("C/D"))
    }

    @Test
    fun inkColorParsed() {
        SkinCache["InkTest"] = parse("""{"skinVariants":{"P/Q":{"inkColor":{"r":0.15,"g":0.09,"b":0.05,"a":1}}}}""")
        val s = SkinStrings("InkTest")
        assertEquals(Color(0.15f, 0.09f, 0.05f, 1f), s.getInkColor("P/Q"))
        assertNull(s.getInkColor("X/Y"))
    }

    @Test
    fun scaledNinePatchHalvesMinSizeAndPadding() {
        val region = TextureRegion(Texture(Pixmap(64, 48, Pixmap.Format.RGBA8888)))
        val patch = NinePatch(region, 12, 14, 8, 10).apply { setPadding(16f, 18f, 6f, 4f) }
        val original = NinePatchDrawable(patch)
        val half = ImageGetter.scaledNinePatch(original, 0.5f)
        assertEquals(original.minWidth / 2, half.minWidth, 0.001f)
        assertEquals(original.minHeight / 2, half.minHeight, 0.001f)
        assertEquals(8f, half.leftWidth, 0.001f)
        assertEquals(9f, half.rightWidth, 0.001f)
        assertEquals(3f, half.topHeight, 0.001f)
        assertEquals(2f, half.bottomHeight, 0.001f)
        assertEquals(16f, original.leftWidth, 0.001f)  // the original is left alone
    }
}
