package com.unciv.logic.online.fight

import com.unciv.logic.civilization.AlertType
import com.unciv.logic.civilization.Civilization

/**
 * How a fight ends. Checked in this order after every order and every turn:
 * 1. the capital is taken: the attackers win, and the player who took it later chooses Vassal, Deport or Merge;
 * 2. another town changes hands: no ending, the capture gold is taken back, and at the end the town goes back to the
 *    defender, at half health if someone else holds it;
 * 3. no attacker has units left: the defence wins;
 * 4. the round limit has passed: the defence wins.
 */
object FightEnd {
    fun checkAfterOrder(state: FightState): FightResult? {
        state.result?.let { return it }
        settleConquestPopups(state)
        val capitalOwner = state.game.tileMap[state.capitalLocation].getCity()?.civ
        if (capitalOwner != null && capitalOwner.civID != state.defenderId) finish(state, FightOutcome.AttackersWon, capitalOwner.civID)
        else {
            takeBackTownGold(state)
            if (noAttackerLeft(state) || state.round > state.settings.rounds) finish(state, FightOutcome.DefenceWon, null)
        }
        for (id in state.allPlayerIds()) state.goldAtLastCheck[id] = state.game.getCivilization(id).gold
        noteDefenderUnits(state)
        return state.result
    }

    /** Records the defender's units for [FightState.defenderUnitsSeen]; once the defender has lost its last town the
     *  record is kept as it was */
    internal fun noteDefenderUnits(state: FightState) {
        val defender = state.game.getCivilization(state.defenderId)
        if (defender.cities.isEmpty()) return
        state.defenderUnitsSeen = defender.units.getCivUnits().toList()
    }

    /** [playerId] leaves on their own turn, with the units they have left; never the land's owner */
    fun leave(state: FightState, playerId: String) {
        check(state.result == null) { "The fight is over" }
        check(playerId != state.defenderId) { "The land's owner cannot leave" }
        check(state.currentPlayerId() == playerId) { "$playerId can leave only on their own turn" }
        val civ = state.game.getCivilization(playerId)
        state.leftResults[playerId] = playerResult(state, civ)
        for (unit in civ.units.getCivUnits().toList()) {
            unit.removeFromTile()
            civ.units.removeUnit(unit)
        }
        civ.cache.updateViewableTiles()
        state.leftIds += playerId
        FightTurns.passTurn(state, nextIndex = false)
        checkAfterOrder(state)
    }

    /**
     * A human taking a town with a world screen open gets the Liberate/Annex/Puppet/Raze popup, and the town stays
     * with its owner until they choose; without one the computer chooses. In a fight there is no choice: the town is
     * puppeted at once, which pays the capture gold, so the copy is the same on every device.
     */
    private fun settleConquestPopups(state: FightState) {
        for (civ in state.game.civilizations) {
            val alerts = civ.popupAlerts.filter { it.type == AlertType.CityConquered }
            for (alert in alerts) {
                civ.popupAlerts.remove(alert)
                val city = state.game.getCities().firstOrNull { it.id == alert.value } ?: continue
                if (city.civ != civ) city.puppetCity(civ)
            }
        }
    }

    private fun takeBackTownGold(state: FightState) {
        for (city in state.game.getCities().filter { it.id in state.defenderTownIds }.toList()) {
            val capturer = city.civ
            if (state.townOwners[city.id] == capturer.civID) continue
            val goldBefore = state.goldAtLastCheck[capturer.civID] ?: state.goldAtEntry[capturer.civID] ?: capturer.gold
            if (capturer.gold > goldBefore) capturer.addGold(goldBefore - capturer.gold)
            state.townOwners[city.id] = capturer.civID
        }
    }

    private fun noAttackerLeft(state: FightState) = state.allPlayerIds()
        .filter { state.sideOf(it) == FightRole.Attacker }
        .none { state.game.getCivilization(it).units.getCivUnits().any() }

    private fun finish(state: FightState, outcome: FightOutcome, capturerId: String?) {
        val game = state.game
        val result = FightResult(outcome, capturerId, capitalTaken = outcome == FightOutcome.AttackersWon)
        for (id in state.allPlayerIds())
            result.players[id] = state.leftResults[id] ?: playerResult(state, game.getCivilization(id))
        for (city in game.getCities().filter { it.id in state.defenderTownIds })
            result.townHealth[city.id] = if (city.civ.civID == state.defenderId) city.health else city.getMaxHealth() / 2
        for (tile in game.tileMap.values.filter { it.improvementIsPillaged || it.roadIsPillaged })
            result.pillaged += PillageMark(tile.position, tile.improvementIsPillaged, tile.roadIsPillaged)
        state.result = result
    }

    private fun playerResult(state: FightState, civ: Civilization): PlayerFightResult {
        // a defender that lost its last town was destroyed with its units: those that stood outside the capital live
        val standing = if (civ.civID == state.defenderId && civ.cities.isEmpty())
            state.defenderUnitsSeen.filter { it.health > 0 && it.getTile().position != state.capitalLocation }
        else civ.units.getCivUnits().toList()
        val ids = standing.map { it.id }.toSet()
        return PlayerFightResult(
            survivors = ArrayList(standing),
            positions = standing.mapTo(ArrayList()) { it.getTile().position },
            lostUnitNames = state.unitsAtEntry[civ.civID].orEmpty().filter { it.id !in ids }.mapTo(ArrayList()) { it.name },
            goldGained = civ.gold - (state.goldAtEntry[civ.civID] ?: civ.gold),
            enteredIds = state.unitsAtEntry[civ.civID].orEmpty().mapTo(ArrayList()) { it.id },
        )
    }
}
