package com.unciv.models.skins

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.unciv.Constants
import com.unciv.json.fromJsonFile
import com.unciv.json.json
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The built-in Modern skin's config, as written by tools/ui-skin */
@RunWith(GdxTestRunner::class)
class ModernSkinConfigTest {
    private val config = json().fromJsonFile(SkinConfig::class.java, Gdx.files.internal("jsons/Skins/Modern.json"))

    @Test
    fun modernConfigLoads() {
        assertEquals("Minimal", config.fallbackSkin)
        assertEquals(0.5f, config.ninePatchScale)
        assertEquals(Color.WHITE, config.skinVariants["General/Button"]!!.tint)
        assertNotNull(config.paperColor)
    }

    @Test
    fun sandWindowsCarryInk() {
        for (slot in listOf("General/Popup/InnerTable", "General/AnimatedMenu"))
            assertNotNull(slot, config.skinVariants[slot]!!.inkColor)
        assertNull(config.skinVariants["General/Button"]!!.inkColor)
    }

    @Test
    fun modernIsTheDefaultSkin() {
        assertEquals("Modern", Constants.defaultSkin)
        assertEquals("Minimal", Constants.defaultFallbackSkin)
    }
}
