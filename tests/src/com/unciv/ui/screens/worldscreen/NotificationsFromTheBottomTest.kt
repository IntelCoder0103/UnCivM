package com.unciv.ui.screens.worldscreen

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Table
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import com.unciv.testing.GdxTestRunner

/** Owner 2026-12-15: notifications start at the bottom, just above the zoom buttons, and grow upward */
@RunWith(GdxTestRunner::class)
class NotificationsFromTheBottomTest {
    /** A list laid out as [NotificationsScroll] does: spacers for the covered top and bottom, the items between,
     *  stretched to the screen's height as the scroll pane stretches a shorter list */
    private fun list(items: Int, height: Float = 1000f, coveredTop: Float = 100f, coveredBottom: Float = 80f): List<Actor> {
        val table = Table()
        NotificationsScroll.topSpacer(table, coveredTop)
        val actors = (1..items).map { Actor().apply { setSize(200f, 50f) } }
        for (actor in actors) table.add(actor).size(200f, 50f).row()
        NotificationsScroll.bottomSpacer(table, coveredBottom)
        table.setSize(200f, maxOf(height, table.prefHeight))
        table.layout()
        return actors
    }

    @Test
    fun aShortListEndsJustAboveTheCoveredBottom() {
        val items = list(3)
        assertEquals(80f, items.last().y, 0.01f)
        assertEquals(180f, items.first().y, 0.01f)
    }

    @Test
    fun aLongListStillStartsBelowTheCoveredTop() {
        val items = list(30)
        val tableHeight = 100f + 30 * 50f + 80f
        assertEquals(tableHeight - 100f - 50f, items.first().y, 0.01f)
        assertEquals(80f, items.last().y, 0.01f)
    }
}
