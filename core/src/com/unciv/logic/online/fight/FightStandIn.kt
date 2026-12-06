package com.unciv.logic.online.fight

import com.unciv.logic.automation.civilization.NextTurnAutomation
import com.unciv.logic.automation.unit.UnitAutomation
import com.unciv.logic.battle.Battle
import com.unciv.logic.battle.MapUnitCombatant
import com.unciv.logic.battle.TargetHelper
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.view.GameView

/**
 * The computer playing a fight turn for a player who is away. Defenders hold until an enemy comes close; attackers
 * attack what they can and head for the capital. It only moves and fights: gold, production, research and policies
 * stay as they are. Units go in ID order: a loaded fight lists them in another order, and a turn must play the same
 * whether the fight was just loaded or not.
 */
object FightStandIn {
    /** Each attacker unit tries this many orders in a turn (attack, or move then attack) */
    private const val ordersPerUnit = 2

    fun markAbsent(state: FightState, playerId: String) { state.absentIds += playerId }
    fun markPresent(state: FightState, playerId: String) { state.absentIds -= playerId }

    /** Plays the turns of absent players until a present player's turn comes or the fight ends */
    fun advance(state: FightState) {
        while (state.result == null && state.currentPlayerId() in state.absentIds) playTurn(state)
    }

    /** Plays the current player's whole turn */
    fun playTurn(state: FightState) {
        FightTurns.beginTurn(state)
        val civ = state.game.getCivilization(state.currentPlayerId())
        // For a human's units the engine's unit automation also promotes and upgrades them, spending gold, depending
        // on a device setting. Played as a computer player it only moves and fights.
        val playerType = civ.playerType
        civ.playerType = PlayerType.AI
        try {
            if (state.sideOf(civ.civID) == FightRole.Attacker) attack(state, civ) else defend(state, civ)
        } finally {
            civ.playerType = playerType
        }
        FightTurns.endTurn(state)
    }

    private fun defend(state: FightState, civ: Civilization) {
        val view = GameView(state.game, civ)
        if (civ.civID == state.defenderId) NextTurnAutomation.automateCityBombardment(view.civView)
        if (FightEnd.checkAfterOrder(state) != null) return
        val enemies = state.game.civilizations.filter { it.isAtWarWith(civ) }.flatMap { it.units.getCivUnits().toList() }
        // civilians never wake: a Settler could found a town, a Great General build a Citadel
        for (unit in civ.units.getCivUnits().filter { it.isMilitary() }.sortedBy { it.id }) {
            if (unit.isDestroyed) continue
            val woken = enemies.any { !it.isDestroyed && it.getTile().aerialDistanceTo(unit.getTile()) <= state.settings.wakeDistance }
            if (woken) UnitAutomation.automateUnitMoves(view.getMapUnitView(unit))
            if (FightEnd.checkAfterOrder(state) != null) return
        }
    }

    private fun attack(state: FightState, civ: Civilization) {
        val capitalTile = state.game.tileMap[state.capitalLocation]
        for (unit in civ.units.getCivUnits().sortedBy { it.id }) repeat(ordersPerUnit) {
            if (unit.isDestroyed || state.result != null) return@repeat
            if (attackWeakest(unit)) { FightEnd.checkAfterOrder(state); return@repeat }
            if (unit.hasMovement() && unit.movement.canReach(capitalTile)) unit.movement.headTowards(capitalTile)
            FightEnd.checkAfterOrder(state)
        }
    }

    /** Attacks the weakest enemy the unit can reach this turn; false when there is none */
    private fun attackWeakest(unit: MapUnit): Boolean {
        if (!unit.canAttack()) return false
        val target = TargetHelper.getAttackableEnemies(unit, unit.movement.getDistanceToTiles())
            .filter { it.combatant != null }
            .minByOrNull { it.combatant!!.getHealth() } ?: return false
        val attacker = MapUnitCombatant(unit)
        if (!Battle.movePreparingAttack(attacker, target)) return false
        Battle.attackOrNuke(attacker, target)
        return true
    }
}
