package com.unciv.ui.screens.online

import com.unciv.logic.online.Player
import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner 2026-12-15 "why can't i see my vassal's land?" and "if i control my self, i should view it anyway" */
class LandAccessTest {
    private val me = Player("Ana", "Rome", 0, 0, id = 1)

    @Test
    fun aLandITookOpensToPlay() {
        assertEquals(LandAccess.Open, LandAccess.of(Player("Land of Bob", "Greece", 1, 0, id = 7, heldBy = 1), me))
    }

    @Test
    fun myVassalsLandOpensToLookAt() {
        assertEquals(LandAccess.Look, LandAccess.of(Player("Vic", "Egypt", 5, 5, id = 3, masterId = 1), me))
    }

    @Test
    fun othersLandsStayClosed() {
        assertEquals(LandAccess.None, LandAccess.of(Player("Sam", "Korea", 9, 0, id = 5), me))
        assertEquals(LandAccess.None, LandAccess.of(Player("Oli", "India", 9, 1, id = 6, masterId = 5), me))
        assertEquals(LandAccess.None, LandAccess.of(Player("Tia", "China", 9, 2, id = 8, heldBy = 5), me))
        // my own land has its own button
        assertEquals(LandAccess.None, LandAccess.of(me, me))
    }
}
