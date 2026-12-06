package com.unciv.logic.online.fight

import com.unciv.logic.map.mapunit.UnitTurnManager

/**
 * The fight's own turn loop: one player at a time, in [FightState.turnOrder]. Built from the offline unit turn parts
 * and the city's +20 healing only; it never runs the economy (no GameInfo.nextTurn, TurnManager or CityTurnManager).
 */
object FightTurns {
    /** Health a town gets back at the end of its owner's turn, as offline (CityTurnManager.endTurn) */
    private const val townHealing = 20

    fun beginTurn(state: FightState) {
        val game = state.game
        val civ = game.getCivilization(state.currentPlayerId())
        game.currentPlayer = civ.civID
        game.currentPlayerCiv = civ
        for (unit in civ.units.getCivUnits().toList()) UnitTurnManager(unit).startTurn()
        for (city in civ.cities) city.attackedThisTurn = false
        civ.cache.updateViewableTiles()
    }

    fun endTurn(state: FightState) {
        val id = state.currentPlayerId()
        val civ = state.game.getCivilization(id)
        for (unit in civ.units.getCivUnits().toList()) UnitTurnManager(unit).endTurn()
        if (id == state.defenderId)
            for (city in civ.cities) city.health = (city.health + townHealing).coerceAtMost(city.getMaxHealth())
        passTurn(state)
        FightEnd.checkAfterOrder(state)
    }

    /** The next player's turn; after the last player a new round, where joins and side switches take their place.
     *  [nextIndex] is false when the current player just left the order, so the next one already has their place.
     *  A player with no units left has nothing to play and is passed over; the land's owner always plays (its towns
     *  can still fire). */
    internal fun passTurn(state: FightState, nextIndex: Boolean = true) {
        state.version++
        if (nextIndex) state.turnIndex++
        if (state.turnIndex < state.turnOrder().size) return skipPlayersWithNoUnits(state)
        state.turnIndex = 0
        state.round++
        state.game.turns++
        for ((id, role) in state.pendingJoins) if (role == FightRole.Attacker) state.attackerIds += id else state.helperIds += id
        state.pendingJoins.clear()
        for (id in state.pendingSwitchIds) {
            if (state.attackerIds.remove(id)) state.helperIds += id
            else if (state.helperIds.remove(id)) state.attackerIds += id
        }
        state.pendingSwitchIds.clear()
        skipPlayersWithNoUnits(state)
    }

    private fun skipPlayersWithNoUnits(state: FightState) {
        while (true) {
            val id = state.currentPlayerId()
            if (id == state.defenderId || state.game.getCivilization(id).units.getCivUnits().any()) return
            state.turnIndex++
            if (state.turnIndex >= state.turnOrder().size) return passTurn(state, nextIndex = false) // a new round
        }
    }
}
