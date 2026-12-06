package com.unciv.ui.screens.online.fight

import org.junit.Assert.assertEquals
import org.junit.Test

class ChooseUnitsPopupTest {
    @Test
    fun aTickedUnitGoes() = assertEquals("Warrior (100%): goes", ChooseUnitsPopup.rowText("Warrior", 100, ticked = true))

    @Test
    fun anUntickedUnitStaysHome() = assertEquals("Archer (60%): stays home", ChooseUnitsPopup.rowText("Archer", 60, ticked = false))
}
