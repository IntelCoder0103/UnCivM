package com.unciv.ui.screens.online.land

import org.junit.Assert.assertEquals
import org.junit.Test

class LandNameTest {
    private val names = mapOf(2L to "Bob", 3L to "Carl")

    @Test
    fun aPlayersCivShowsTheirUsername() {
        // a land's civ ID is the player's ID, which means nothing to the player
        assertEquals("Bob", LandMode.nameOf(names, "2"))
    }

    @Test
    fun anUnknownCivKeepsItsID() {
        assertEquals("Barbarians", LandMode.nameOf(names, "Barbarians"))
        assertEquals("9", LandMode.nameOf(names, "9"))
    }
}
