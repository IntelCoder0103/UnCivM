package com.unciv.ui.screens.civilopediascreen

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-10: "int Civilopedia, left sidebar is overflow as well, so fix it" - entry rows ran under the entry
 *  pane and long names ("Differences from Civilization V") were cut off */
@RunWith(GdxTestRunner::class)
class CivilopediaSidebarTest {
    private val font = BitmapFont()

    @Test
    fun longEntryNamesWrapInsideTheSidebar() {
        val list = Table()
        val row = Table()
        val name = Label("Differences from Civilization V and a few more words", Label.LabelStyle(font, Color.WHITE))
        CivilopediaScreen.addEntryName(row, name)
        list.add(row).minHeight(CivilopediaScreen.entryRowHeight).growX()
        val scroll = CivilopediaScreen.entryListScroll(list)

        scroll.setSize(150f, 400f)
        scroll.validate()
        list.validate()
        row.validate()

        assertTrue("the row is ${row.width} wide in a 150 sidebar", row.width <= 150f)
        assertTrue("the name ends at ${name.x + name.width}, past its row", name.x + name.width <= row.width)
        assertTrue("the long name wraps onto more lines", name.prefHeight > font.lineHeight * 1.5f)
    }

    @Test
    fun theSidebarNeverScrollsSideways() {
        val scroll = CivilopediaScreen.entryListScroll(Table())
        assertTrue(scroll.isScrollingDisabledX)
    }
}
