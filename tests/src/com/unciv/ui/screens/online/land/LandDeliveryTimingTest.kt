package com.unciv.ui.screens.online.land

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LandDeliveryTimingTest {
    @Test
    fun noDeliveryLandsWhileANextTurnIsPlayed() {
        // the turn is played on a copy of the game: survivors added to the shown game would be thrown away with it
        assertFalse(LandMode.deliveriesMayLand(isPlayersTurn = false, nextTurnRunning = true))
        assertFalse(LandMode.deliveriesMayLand(isPlayersTurn = true, nextTurnRunning = true))
        assertFalse(LandMode.deliveriesMayLand(isPlayersTurn = false, nextTurnRunning = false))
    }

    @Test
    fun aDeliveryLandsBetweenTurns() {
        assertTrue(LandMode.deliveriesMayLand(isPlayersTurn = true, nextTurnRunning = false))
    }
}
