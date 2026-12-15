package com.unciv.ui.screens.worldscreen

import com.unciv.ui.popups.Popup
import com.unciv.ui.screens.worldscreen.minimap.MinimapHolder
import com.unciv.ui.screens.worldscreen.status.NextTurnButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-11, after playing on the phone */
class OwnerSizesTest {
    @Test
    fun theNextTurnButtonIsSmaller() {
        // "pick a tech/pick construction button is too big": the button that shows those actions
        assertTrue(NextTurnButton.fontSize <= 22)       // was 30
        assertTrue(NextTurnButton.iconSize <= 24f)      // was 30
        assertTrue(NextTurnButton.padding <= 10f)       // was 15
    }

    @Test
    fun aNextTurnButtonWithoutSubTextKeepsNoGapForIt() {
        // owner 2026-12-14 "fix vertical align of buttons": Next turn's text sat high, over an empty second line's gap
        assertEquals(0f, NextTurnButton.subTextGap(hasSubText = false), 0.01f)
        assertEquals(6f, NextTurnButton.subTextGap(hasSubText = true), 0.01f)
    }

    @Test
    fun thePickTechButtonIsSmaller() {
        assertTrue(TechPolicyDiplomacyButtons.pickTechFontSize <= 22)   // was 30
        assertTrue(TechPolicyDiplomacyButtons.pickTechPadding <= 12f)   // was 20
    }

    @Test
    fun theMapTogglesAreLarger() {
        // "make these buttons bit larger": bigger buttons, and the column may rise above a small minimap
        assertTrue(MinimapHolder.toggleIconSize >= 38f)   // was 30
        assertEquals(200f, MinimapHolder.toggleColumnHeight(minimapHeight = 175f, natural = 200f), 0.01f)
        assertEquals(175f * MinimapHolder.toggleColumnRise, MinimapHolder.toggleColumnHeight(175f, 400f), 0.01f)
        assertEquals(300f, MinimapHolder.toggleColumnHeight(300f, 200f), 0.01f)   // a big minimap: as tall as it
    }

    @Test
    fun aShortWaitingMessageIsNotHalfTheScreenWide() {
        // "improve these kind of loading modal (too big)": "Sending your land..." sized to its text
        assertEquals(180f, Popup.goodLabelWidth(natural = 180f, stageWidth = 1600f), 0.01f)
        assertEquals(800f, Popup.goodLabelWidth(natural = 2000f, stageWidth = 1600f), 0.01f)
    }
}
