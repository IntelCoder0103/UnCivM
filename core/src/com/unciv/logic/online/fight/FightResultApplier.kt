package com.unciv.logic.online.fight

import com.unciv.logic.GameInfo
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.civilization.Notification.NotificationCategory
import com.unciv.logic.civilization.NotificationIcon
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.map.tile.Tile

/**
 * Writes a fight's result back to the real lands. The defender's land keeps its towns as they were (owner, people,
 * buildings) with the health they ended at; its units that fought stand where they ended with their health and
 * promotions, keeping their orders, and those lost are gone; pillaged tiles stay pillaged. Everyone gets the gold they
 * gained or spent, and attackers and helpers get their survivors back next to their capital, on top of anything they
 * did in their own land during the fight.
 */
object FightResultApplier {
    /** [otherLands]: the current lands of the attackers and helpers, by player ID. Changes the lands in place. */
    fun apply(result: FightResult, defenderLand: GameInfo, otherLands: Map<String, GameInfo>) {
        val defender = defenderLand.civilizations.first { it.civID in result.players && it.civID !in otherLands }
        applyToDefender(result, defender)
        for ((id, land) in otherLands) deliver(land.getCivilization(id), result.players[id] ?: continue)
    }

    /** The defender's part of [result], on their land [defenderLand] */
    fun applyToDefender(result: FightResult, defenderLand: GameInfo, defenderId: String) =
        applyToDefender(result, defenderLand.getCivilization(defenderId))

    /** An attacker's or helper's [result] coming home to [civ]: survivors next to the capital, and the gold */
    fun deliver(civ: Civilization, result: PlayerFightResult) {
        // a player who restarted after a Deport has no town yet: their survivors go to their units
        val home = (civ.getCapital() ?: civ.cities.firstOrNull())?.location ?: civ.units.getCivUnits().firstOrNull()?.getTile()?.position
        if (home != null) for (survivor in result.survivors) placeSurvivor(civ, survivor, home)
        civ.addGold(result.goldGained)
        val newTechs = result.techs.filter { it in civ.gameInfo.ruleset.technologies && !civ.tech.isResearched(it) }
        for (tech in newTechs) civ.tech.addTechnology(tech, showNotification = false)
        if (newTechs.isNotEmpty())
            civ.addNotification("Given to you: [${newTechs.joinToString(", ")}]", NotificationCategory.General, NotificationIcon.Science)
    }

    private fun applyToDefender(result: FightResult, defender: Civilization) {
        val land = defender.gameInfo
        for (city in defender.cities) result.townHealth[city.id]?.let { city.health = it }
        val own = result.players[defender.civID] ?: PlayerFightResult()
        val standing = own.survivors.zip(own.positions).associateBy { it.first.id }
        // units made at home during the fight are not in the result and stay as they are
        for (unit in defender.units.getCivUnits().filter { it.id in own.enteredIds }.toList()) {
            val (survivor, position) = standing[unit.id] ?: run { unit.destroy(); null } ?: continue
            update(unit, survivor, land.tileMap[position])
        }
        // a unit the defender got in the fight takes a new ID: the copy's IDs may be in use at home by now
        for ((survivor, position) in standing.values) if (survivor.id !in own.enteredIds) placeSurvivor(defender, survivor, position)
        defender.addGold(own.goldGained)
        for (mark in result.pillaged) {
            val tile = land.tileMap[mark.position]
            if (mark.improvementIsPillaged && tile.improvement != null) tile.improvementIsPillaged = true
            if (mark.roadIsPillaged) tile.roadIsPillaged = true
        }
        for (city in defender.cities) city.cityStats.update()
        defender.cache.updateViewableTiles()
    }

    /** A new unit of the survivor's kind with its health, name, promotions and experience. Copied here rather than with
     *  MapUnit.copyStatisticsTo, which needs the survivor's game links that a unit read from a save does not have. */
    private fun placeSurvivor(civ: Civilization, survivor: MapUnit, near: HexCoord) {
        val baseUnit = civ.gameInfo.ruleset.units[survivor.name] ?: return
        val unit = civ.units.placeUnitNearTile(near, baseUnit) ?: return
        copyState(unit, survivor)
    }

    /** The defender's own [unit] as its [survivor] ended the fight, on [tile] unless a unit made at home took it */
    private fun update(unit: MapUnit, survivor: MapUnit, tile: Tile) {
        val taken = if (unit.isCivilian()) tile.civilianUnit else tile.militaryUnit
        if (unit.getTile() != tile && (taken == null || taken == unit) && unit.movement.canMoveTo(tile)) {
            unit.removeFromTile()
            unit.putInTile(tile)
        }
        copyState(unit, survivor)
        unit.action = survivor.action
    }

    private fun copyState(unit: MapUnit, survivor: MapUnit) {
        unit.health = survivor.health
        unit.instanceName = survivor.instanceName
        unit.promotions = survivor.promotions.clone(unit)
        unit.updateUniques()
    }
}
