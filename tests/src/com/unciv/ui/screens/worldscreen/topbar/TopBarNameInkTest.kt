package com.unciv.ui.screens.worldscreen.topbar

import com.badlogic.gdx.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TopBarNameInkTest {
    private val ink = Color.valueOf("3b2a1aff")

    @Test
    fun nameTakesTheInkOnTheStatsRow() {
        assertEquals(ink, WorldScreenTopBar.civNameInk(inFight = false, statsInk = ink))
    }

    @Test
    fun nameStaysWhiteInAFightWhereTheStatsRowIsHidden() {
        // in a fight the stats row is hidden, so the name sits on the dark map
        assertNull(WorldScreenTopBar.civNameInk(inFight = true, statsInk = ink))
    }
}
