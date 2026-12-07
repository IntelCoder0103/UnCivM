package com.unciv.ui.screens.online.land

import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.WorldSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class LandTurnAlertTest {
    private fun fight(id: Long, state: String = "Running", current: Long = 2) =
        FightInfo(id, 3, state, 1, current, 0, 1, emptyList(), WorldSettings())

    @Test
    fun anAlertGoesWhenItsFightEnds() {
        assertEquals(listOf(2L), LandMode.staleTurnAlerts(listOf(2L), listOf(fight(2, "Ended")), myId = 2))
    }

    @Test
    fun anAlertGoesWhenTheTurnPassedToSomeoneElse() {
        assertEquals(listOf(2L), LandMode.staleTurnAlerts(listOf(2L), listOf(fight(2, current = 1)), myId = 2))
    }

    @Test
    fun anAlertStaysWhileItIsStillMyTurn() {
        assertEquals(emptyList<Long>(), LandMode.staleTurnAlerts(listOf(2L), listOf(fight(2)), myId = 2))
    }
}
