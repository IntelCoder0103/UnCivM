package com.unciv.logic.online.fight

/** Anyone in a fight except the land's owner may change sides, on their own turn. */
object FightSides {
    /**
     * [playerId] goes over to the other side: war and peace change at once, their units stay where they are, and they
     * take their place at the end of their new side's turns from the next round. Switching ends their turn.
     */
    fun switchSide(state: FightState, playerId: String) {
        check(state.result == null) { "The fight is over" }
        check(playerId != state.defenderId) { "The land's owner cannot switch sides" }
        check(state.currentPlayerId() == playerId) { "$playerId can switch sides only on their own turn" }
        if (!state.pendingSwitchIds.remove(playerId)) state.pendingSwitchIds += playerId
        FightSetup.setSides(state)
        if (FightEnd.checkAfterOrder(state) == null) FightTurns.endTurn(state)
    }
}
