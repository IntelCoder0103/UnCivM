package com.unciv.ui.screens.online.fight

import com.unciv.logic.online.fight.FightState
import org.junit.Assert.assertEquals
import org.junit.Test

class FightBarTextTest {
    private val names = mapOf("1" to "Ana", "2" to "Bob")

    /** Bob attacks Ana's land, round 2 of 10, Bob's turn */
    private fun state() = FightState().apply {
        defenderId = "1"
        attackerIds += "2"
        round = 2
    }

    @Test
    fun roundText() = assertEquals("Round 2 of 10", FightBarText.round(state()))

    @Test
    fun yourTurn() = assertEquals("Your turn", FightBarText.turn(state(), 2, names))

    @Test
    fun othersTurnShowsTheirName() = assertEquals("Bob's turn", FightBarText.turn(state(), 1, names))

    @Test
    fun timeLeftShowsMinutesAndSeconds() = assertEquals("1:05", FightBarText.timeLeft(deadline = 100_000, now = 35_000))

    @Test
    fun timeLeftNeverNegative() = assertEquals("0:00", FightBarText.timeLeft(deadline = 100_000, now = 160_000))
}
