package com.unciv.ui.screens.worldscreen.bottombar

import com.unciv.ui.components.ButtonPurpose
import org.junit.Assert.assertEquals
import org.junit.Test

/** Owner 2026-12-11, "also fix this button": "Bombard" was dark red text on a dark red plate, the whole bronze button
 *  tinted red. Attack, Bombard, Nuke and Air Sweep wear the skin's crimson danger style instead of a tint */
class AttackButtonTest {
    @Test
    fun attackButtonsAreDangerButtons() {
        assertEquals(ButtonPurpose.Danger, BattleTable.attackPurpose)
    }
}
