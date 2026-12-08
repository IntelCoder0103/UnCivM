package com.unciv.logic.online.vassal

import com.unciv.logic.GameInfo
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.online.OnlineBarbarians
import com.unciv.logic.online.fight.StarterLand
import com.unciv.models.ruleset.unique.UniqueType

/** What a deported player takes to their new land: their techs, a Settler per town, and their army and generals */
class RestartPackage(val techs: List<String>, val settlers: Int, val units: List<MapUnit>)

/**
 * Deport and Merge, on the lands. The loser's land becomes a taken land: its towns move as they are to a new civ whose ID
 * is the land account's, of the holder's nation. The loser starts again on a new land with no town.
 */
object LandTransfer {
    /** [loserLand] (not changed) as a taken land of civ [landId] */
    fun takenLand(loserLand: GameInfo, loserId: String, landId: String, holderNation: String): GameInfo {
        val game = copyOf(loserLand)
        val loser = game.getCivilization(loserId)
        val civ = Civilization(holderNation, landId).apply { playerType = PlayerType.Human }
        civ.gameInfo = game
        game.civilizations.add(civ)
        civ.setNationTransient()
        civ.setTransients()
        for (tech in loser.tech.techsResearched.toList()) civ.tech.addTechnology(tech, showNotification = false)
        civ.addGold(loser.gold)
        for (tile in game.tileMap.values) if (tile.isExplored(loser)) tile.setExplored(civ, true)

        for (city in loser.cities.toList()) city.moveToCiv(civ)
        // a civ that never founded its capital is defeated when it has no units, even with towns
        civ.hasEverOwnedOriginalCapital = true
        for (unit in loser.units.getCivUnits().toList()) {
            if (!isArmy(unit)) game.ruleset.units[unit.name]?.let { civ.units.placeUnitNearTile(unit.getTile().position, it) }?.let { copyState(it, unit) }
            unit.destroy()
        }
        // saved fields that still name the loser would be looked up when the land is loaded again
        for (tile in game.tileMap.values) if (roadOwner.get(tile) == loserId) roadOwner.set(tile, landId)
        for (city in civ.cities) {
            if (foundingCiv.get(city) == loserId) foundingCiv.set(city, landId)
            city.previousOwner = ""
        }
        game.civilizations.remove(loser)
        for (other in game.civilizations) other.diplomacy.remove(loserId)
        game.currentPlayer = landId
        civ.popupAlerts.clear()
        civ.notifications.clear()
        return copyOf(game)
    }

    fun restartPackage(loserLand: GameInfo, loserId: String): RestartPackage {
        val loser = loserLand.getCivilization(loserId)
        return RestartPackage(loser.tech.techsResearched.toList(), loser.cities.size,
            loser.units.getCivUnits().filter { isArmy(it) }.toList())
    }

    /** A new land for [playerId] with no town: the package's settlers and units near where a starter town would be */
    fun restartLand(nation: String, playerId: String, seed: Long, pack: RestartPackage): GameInfo {
        val (game, civ) = StarterLand.startGame(nation, playerId, seed)
        val start = civ.units.getCivUnits().first { it.hasUnique(UniqueType.FoundCity) }.getTile().position
        for (unit in civ.units.getCivUnits().toList()) unit.destroy()
        repeat(pack.settlers) { civ.units.placeUnitNearTile(start, "Settler") }
        for (unit in pack.units)
            game.ruleset.units[unit.name]?.let { civ.units.placeUnitNearTile(start, it) }?.let { copyState(it, unit) }
        for (tech in pack.techs) civ.tech.addTechnology(tech, showNotification = false)
        OnlineBarbarians.placeStartingCamps(game, game.tileMap[start])
        civ.popupAlerts.clear()
        civ.notifications.clear()
        return copyOf(game)
    }

    private val roadOwner = com.unciv.logic.map.tile.Tile::class.java.getDeclaredField("roadOwner").apply { isAccessible = true }
    private val foundingCiv = com.unciv.logic.city.City::class.java.getDeclaredField("foundingCiv").apply { isAccessible = true }

    /** Military units and Great Generals go with their player; everything else stays with the land */
    private fun isArmy(unit: MapUnit) = unit.isMilitary() || unit.isGreatPersonOfType("War")

    private fun copyState(unit: MapUnit, from: MapUnit) {
        unit.health = from.health
        unit.instanceName = from.instanceName
        unit.promotions = from.promotions.clone(unit)
        unit.updateUniques()
    }

    /** A save round trip: a deep copy with every transient rebuilt */
    private fun copyOf(game: GameInfo): GameInfo = UncivFiles.gameInfoFromString(UncivFiles.gameInfoToString(game, forceZip = true))
}
