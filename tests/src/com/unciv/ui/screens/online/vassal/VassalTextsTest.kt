package com.unciv.ui.screens.online.vassal

import com.unciv.logic.online.Choice
import com.unciv.logic.online.Decided
import com.unciv.logic.online.Permission
import com.unciv.logic.online.SupportRequest
import com.unciv.logic.online.fight.PlayerFightResult
import com.unciv.logic.online.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class VassalTextsTest {
    private val now = 1_000_000_000L
    private val minute = 60_000L
    private val names = mapOf(1L to "Ana", 2L to "Bob", 3L to "Cid")

    @Test
    fun lockCountsDown() {
        assertEquals("You can revolt in [7] minutes", VassalTexts.lockText(now + 7 * minute - 1, now))
        assertEquals("You can revolt in [1] minutes", VassalTexts.lockText(now + 1, now))
        assertEquals("You can revolt in [3] hours", VassalTexts.lockText(now + 150 * minute, now))
        assertEquals("You can revolt now", VassalTexts.lockText(now, now))
    }

    @Test
    fun timeLeftToChoose() {
        val choice = Choice(9, 2, 1, now + 1440 * minute)
        assertEquals("[24] hours left to choose", VassalTexts.timeLeftText(choice, now))
        assertEquals("[5] minutes left to choose", VassalTexts.timeLeftText(choice, choice.deadline - 5 * minute))
        assertEquals("You took [Ana]'s capital", VassalTexts.choiceText(choice, names))
        assertEquals("[Bob] took your capital and chooses what happens to your land", VassalTexts.waitingText(choice, names))
    }

    @Test
    fun theLoserIsToldTheOutcome() {
        val choice = Choice(9, 2, 1, now)
        assertEquals("[Bob] made you their vassal", VassalTexts.decidedText(Decided(choice, "Vassal"), names))
        assertEquals("[Bob] took your land: you start again elsewhere with your techs, settlers and army",
            VassalTexts.decidedText(Decided(choice, "Deport"), names))
        assertEquals("[Bob] took your land: you start again elsewhere with your techs, settlers and army",
            VassalTexts.decidedText(Decided(choice, "Merge"), names))
        assertEquals("[Bob] lost their own capital before choosing: you are free",
            VassalTexts.decidedText(Decided(choice, "Freed"), names))
    }

    @Test
    fun tribute() {
        assertEquals("Tribute: [20]%", VassalTexts.tributeText(20))
        assertEquals("Tribute to [Bob]: [20]%", VassalTexts.myTributeText(20, 2, names))
    }

    @Test
    fun support() {
        val asked = SupportRequest(9, 2, 1, 3, now + 7 * minute, "Waiting")
        assertEquals("[Bob] asks for units against [Cid]: [7] minutes left", VassalTexts.supportText(asked, names, now))
        assertEquals("[Bob] asks for units against [Cid]: late, [Bob] picks them", VassalTexts.supportText(asked, names, asked.deadline))
        assertEquals("Units sent against [Cid]", VassalTexts.supportText(asked.copy(state = "Sent"), names, now))
        assertEquals("Support against [Cid] was dropped", VassalTexts.supportText(asked.copy(state = "Dropped"), names, now))
        assertEquals("[Ana] against [Cid]: [Waiting]", VassalTexts.askingText(asked, names))
    }

    @Test
    fun deliveries() {
        assertEquals("Tribute arrived: [12] gold", VassalTexts.deliveryText(PlayerFightResult(goldGained = 12)))
        assertEquals("[Pottery, Writing] arrived", VassalTexts.deliveryText(PlayerFightResult(techs = arrayListOf("Pottery", "Writing"))))
        assertEquals("Your units came home from the fight", VassalTexts.deliveryText(PlayerFightResult(goldGained = 12, lostUnitNames = arrayListOf("Warrior"))))
        assertEquals("Your units came home from the fight", VassalTexts.deliveryText(PlayerFightResult()))
    }

    @Test
    fun gemsAndFreeItems() {
        assertEquals("Each tech costs [10] gems. You have [25].", VassalTexts.techCostText(10, 25))
        assertEquals("[2] free, from your master's lead", VassalTexts.freeText(2))
    }

    @Test
    fun requests() {
        assertEquals("Wants to attack [Cid]", VassalTexts.requestText(Permission(4, 1, 3, "Waiting"), names))
        assertEquals("Attack [Cid]: [Approved]", VassalTexts.myRequestText(Permission(4, 1, 3, "Approved"), names))
    }

    @Test
    fun heldLandNames() {
        val held = Player("Land of Ana", "Greece", 0, 0, id = 7, heldBy = 2)
        assertEquals("Land of Ana · Bob", VassalTexts.heldLabel(held, names))
        assertEquals("Bob", VassalTexts.badgeText(held, names))
        assertEquals("Cid", VassalTexts.badgeText(Player("Cid", "Egypt", 1, 1, id = 3), names))
        assertEquals("Ana", VassalTexts.heldLabel(Player("Ana", "Rome", 0, 0, id = 1), names))
    }
}
