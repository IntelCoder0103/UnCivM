package com.unciv.ui.components.widgets

import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-11 picked minimap concept M3: the tile info box is a dark plate with a gold rim and leaf corners. Its
 *  text kept today's 5 px padding and ran over the rim; the plate's own padding must win when it is larger */
@RunWith(GdxTestRunner::class)
class BasicTileInfoPadTest {
    @Test
    fun aFramedPlateKeepsItsOwnPadding() {
        val table = Table().apply { background = BaseDrawable().apply { leftWidth = 12f; rightWidth = 12f; topHeight = 8f; bottomHeight = 8f } }
        BasicTileInfo.padInside(table, 5f)
        assertEquals(listOf(8f, 12f, 8f, 12f), listOf(table.padTop, table.padLeft, table.padBottom, table.padRight))
    }

    @Test
    fun aPlainBackgroundGetsTheMinimum() {
        val table = Table().apply { background = BaseDrawable() }
        BasicTileInfo.padInside(table, 5f)
        assertEquals(listOf(5f, 5f, 5f, 5f), listOf(table.padTop, table.padLeft, table.padBottom, table.padRight))
    }
}
