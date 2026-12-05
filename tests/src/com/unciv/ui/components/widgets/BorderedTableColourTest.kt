package com.unciv.ui.components.widgets

import com.badlogic.gdx.graphics.Color
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Bordered tables (policy screen, promotions) draw a white border unless the skin colours `<path>Border` */
@RunWith(GdxTestRunner::class)
class BorderedTableColourTest {
    @Test
    fun borderTakesTheSkinColourElseWhite() {
        val bronze = Color(0.59f, 0.42f, 0.24f, 1f)
        val skin = mapOf("PolicyScreen/PolicyButtonBorder" to bronze)
        val uiColor = { path: String, default: Color -> skin[path] ?: default }
        assertEquals(bronze, BorderedTable.borderColorFor("PolicyScreen/PolicyButton", uiColor))
        assertEquals(Color.WHITE, BorderedTable.borderColorFor("PolicyScreen/PolicyBranchHeader", uiColor))
    }
}
