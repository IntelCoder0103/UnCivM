package com.unciv.ui.screens.worldscreen

import com.badlogic.gdx.scenes.scene2d.Actor
import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner 2026-12-14, phone: notifications were hidden behind the tile info. They now stand left of the right-hand column. */
class NotificationsBesideColumnTest {
    private fun panel(x: Float, width: Float, visible: Boolean = true) = Actor().apply {
        setBounds(x, 0f, width, 100f)
        isVisible = visible
    }

    @Test
    fun theListEndsWhereTheWidestPanelOfTheColumnStarts() {
        val plate = panel(850f, 145f)
        val tileInfo = panel(800f, 200f)
        val minimap = panel(780f, 220f)
        assertEquals(780f, NotificationsScroll.rightEdgeBeside(1000f, listOf(plate, tileInfo, minimap)), 0.01f)
    }

    @Test
    fun hiddenOrEmptyPanelsDoNotPushTheListAside() {
        val plate = panel(850f, 145f)
        val emptyTileInfo = panel(1000f, 0f)
        val hiddenMinimap = panel(700f, 300f, visible = false)
        assertEquals(850f, NotificationsScroll.rightEdgeBeside(1000f, listOf(plate, emptyTileInfo, hiddenMinimap)), 0.01f)
    }

    @Test
    fun withNoPanelTheListKeepsTheScreenEdge() {
        assertEquals(1000f, NotificationsScroll.rightEdgeBeside(1000f, listOf(panel(500f, 0f), panel(400f, 50f, false))), 0.01f)
    }
}
