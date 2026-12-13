package com.unciv.ui.screens.online

import com.unciv.logic.online.OnlineWorldView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineWorldOverlayTest {
    @Test
    fun longNamesAreShortenedOnBadges() {
        assertEquals("Ana", OnlineWorldOverlay.badgeName("Ana"))
        assertEquals("Exactly8", OnlineWorldOverlay.badgeName("Exactly8"))
        assertEquals("Bartho...", OnlineWorldOverlay.badgeName("Bartholomew_Long_20"))
    }

    /** Owner 2026-12-11, world map look 1: my hex holds the castle, the others one of three villages, always the same one */
    @Test
    fun myHexHoldsTheCastleOthersAVillage() {
        assertEquals("Castle", OnlineWorldOverlay.settlement(isMe = true, playerId = 4))
        assertEquals(setOf("Village1", "Village2", "Village3"),
            (1L..9L).map { OnlineWorldOverlay.settlement(isMe = false, playerId = it) }.toSet())
        assertEquals(OnlineWorldOverlay.settlement(false, 7), OnlineWorldOverlay.settlement(false, 7))
    }

    /** One border colour per index [OnlineWorldView.colours] hands out, none of them my gold */
    @Test
    fun everyBorderIndexHasItsOwnColourButNotGold() {
        val palette = OnlineWorldOverlay.borderColours
        assertEquals(OnlineWorldView.colourCount, palette.size)
        assertEquals(palette.size, palette.map { it.toString() }.toSet().size)
        for (colour in palette) {
            assertNotEquals(OnlineWorldOverlay.myColor.toString(), colour.toString())
            assertTrue(colour.a == 1f)
        }
    }

    /** The thin border runs along the flat-topped hexagon's six sides, a little inside it */
    @Test
    fun borderCornersFollowTheHexagon() {
        val corners = OnlineWorldOverlay.hexCorners(100f, 50f, 80f, 70f, inset = 0.5f)
        assertEquals(6, corners.size)
        val expected = listOf(80f to 50f, 90f to 32.5f, 110f to 32.5f, 120f to 50f, 110f to 67.5f, 90f to 67.5f)
        for ((corner, want) in corners.zip(expected)) {
            assertEquals(want.first, corner.x, 0.01f)
            assertEquals(want.second, corner.y, 0.01f)
        }
    }

}
