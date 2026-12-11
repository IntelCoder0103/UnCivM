package com.unciv.ui.components

import com.badlogic.gdx.graphics.Color
import com.unciv.json.json
import com.unciv.models.skins.SkinConfig
import com.unciv.ui.components.widgets.IconCircleButton
import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner 2026-12-10: "review all screens which doesn't have newer button style": the close plate is light cast silver,
 *  so the game's X takes the skin's dark iconColor; skins without one keep the white X */
class CloseButtonIconTest {
    @Test
    fun theXTakesTheSkinsIconColour() {
        val config = json().fromJson(SkinConfig::class.java,
            """{"skinVariants":{"General/CloseButton":{"iconColor":{"r":0.1,"g":0.2,"b":0.3,"a":1}}}}""")
        assertEquals(Color(0.1f, 0.2f, 0.3f, 1f), IconCircleButton.closeIconColor(config))
    }

    @Test
    fun withoutOneTheXStaysWhite() {
        assertEquals(Color.WHITE, IconCircleButton.closeIconColor(SkinConfig()))
    }
}
