package com.unciv.ui.screens.online.land

import com.unciv.logic.online.Me
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BarbarianTextTest {
    @Test
    fun myLandTellsWhatIsLeft() {
        assertEquals("Clear your land of barbarians to fight on the world map: [3] camps and [2] units left",
            BarbarianText.mine(Me("Ana", clearing = true, campsLeft = 3, barbarianUnits = 2)))
        // nothing told yet: the land has no town
        assertEquals("Found your capital and clear your land of barbarians to fight on the world map",
            BarbarianText.mine(Me("Ana", clearing = true)))
        assertNull(BarbarianText.mine(Me("Ana", clearing = false, campsLeft = 0, barbarianUnits = 0)))
    }

    @Test
    fun othersStillClearingCannotBeAttacked() {
        assertEquals("Still clearing their land of barbarians: cannot be attacked yet", BarbarianText.theirs)
    }

    @Test
    fun aClearLandIsToldOnce() {
        assertEquals("Your land is clear of barbarians", BarbarianText.cleared)
    }
}
