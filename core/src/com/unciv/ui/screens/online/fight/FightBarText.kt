package com.unciv.ui.screens.online.fight

import com.unciv.logic.online.fight.FightState

/** The fight bar's texts, apart from the screen so they can be checked alone. [names]: player names by player ID. */
object FightBarText {
    fun round(state: FightState) = "Round ${state.round} of ${state.settings.rounds}"

    fun turn(state: FightState, myId: Long, names: Map<String, String>): String {
        val current = state.currentPlayerId()
        return if (current == myId.toString()) "Your turn" else "${names[current] ?: current}'s turn"
    }

    /** "m:ss" until [deadline], never below 0:00 */
    fun timeLeft(deadline: Long, now: Long): String {
        val seconds = ((deadline - now).coerceAtLeast(0) + 999) / 1000
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }
}
