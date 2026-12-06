package com.unciv.ui.screens.online

import org.junit.Assert.assertEquals
import org.junit.Test

class OnlineWorldOverlayTest {
    @Test
    fun longNamesAreShortenedOnBadges() {
        assertEquals("Ana", OnlineWorldOverlay.badgeName("Ana"))
        assertEquals("Exactly8", OnlineWorldOverlay.badgeName("Exactly8"))
        assertEquals("Bartho...", OnlineWorldOverlay.badgeName("Bartholomew_Long_20"))
    }
}
