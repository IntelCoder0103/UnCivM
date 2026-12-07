package com.unciv.ui.screens.online.fight

import org.junit.Assert.assertEquals
import org.junit.Test

class ChooseUnitsPopupTest {
    @Test
    fun aTickedUnitGoes() = assertEquals("Warrior (100%): goes", ChooseUnitsPopup.rowText("Warrior", 100, ticked = true))

    @Test
    fun anUntickedUnitStaysHome() = assertEquals("Archer (60%): stays home", ChooseUnitsPopup.rowText("Archer", 60, ticked = false))

    @Test
    fun aLimitKeepsTheStrongest() {
        assertEquals(listOf(3, 1), ChooseUnitsPopup.startChosen(listOf(1 to 8, 2 to 5, 3 to 11), most = 2))
        assertEquals(listOf(1, 2, 3), ChooseUnitsPopup.startChosen(listOf(1 to 8, 2 to 5, 3 to 11), most = 10).sorted())
    }

    @Test
    fun sendNeedsOneUpToTheLimit() {
        assertEquals(false, ChooseUnitsPopup.canSend(0, 10))
        assertEquals(true, ChooseUnitsPopup.canSend(10, 10))
        assertEquals(false, ChooseUnitsPopup.canSend(11, 10))
    }
}
