package com.unciv.logic.online.fight

import com.unciv.Constants
import com.unciv.logic.GameInfo
import com.unciv.logic.GameStarter
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.map.MapParameters
import com.unciv.logic.online.OnlineBarbarians
import com.unciv.logic.map.MapSize
import com.unciv.models.metadata.BaseRuleset
import com.unciv.models.metadata.GameParameters
import com.unciv.models.metadata.GameSetupInfo
import com.unciv.models.metadata.Player
import com.unciv.models.ruleset.unique.UniqueType

/**
 * A new online player's land: the engine's Small map with Vanilla rules, one human civ whose ID is the player's
 * account ID (so two players may share a nation), a Settler (the player founds their capital), 2 Warriors and 1 Archer,
 * and barbarian camps placed once around the Settler's start.
 */
object StarterLand {
    private val startingUnits = listOf("Warrior", "Warrior", "Archer")

    fun create(nationName: String, playerId: String, seed: Long): GameInfo {
        val (game, civ) = startGame(nationName, playerId, seed)
        val settler = civ.units.getCivUnits().first { it.hasUnique(UniqueType.FoundCity) }
        val start = settler.getTile()
        // the engine's other starting units go: every land starts with the same army
        for (unit in civ.units.getCivUnits().toList()) if (unit !== settler) unit.destroy()
        for (name in startingUnits) civ.units.placeUnitNearTile(start.position, name)
        OnlineBarbarians.placeStartingCamps(game, start)
        civ.popupAlerts.clear()
        // a round trip rebuilds every transient field from the saved IDs
        return UncivFiles.gameInfoFromString(UncivFiles.gameInfoToString(game, forceZip = true))
    }

    /** The engine's new game for a starter land, its civ already called [playerId], before any town */
    internal fun startGame(nationName: String, playerId: String, seed: Long): Pair<GameInfo, Civilization> {
        val parameters = GameParameters().apply {
            baseRuleset = BaseRuleset.Civ_V_Vanilla.fullName
            numberOfCityStates = 0
            // barbarians as offline, but only the camps placed with the land (OnlineBarbarians)
            barbarianCampsAtStartOnly = true
            players.clear()
            players.add(Player(nationName, PlayerType.Human))
        }
        val mapParameters = MapParameters().apply {
            baseRuleset = BaseRuleset.Civ_V_Vanilla.fullName
            mapSize = MapSize.Small
            this.seed = seed
        }
        val game = GameStarter.startNewGame(GameSetupInfo(parameters, mapParameters))
        val civ = game.civilizations.first { it.isMajorCiv }
        renameCiv(game, civ, playerId)
        return game to civ
    }

    /** The admin's reset: a fresh land, the same as [create] */
    fun reset(nationName: String, playerId: String, seed: Long): GameInfo = create(nationName, playerId, seed)

    /** [playerId]'s Settler founds the capital where it stands, as the player would on their first turn (tests' lands) */
    fun foundCapital(game: GameInfo, playerId: String) {
        val civ = game.getCivilization(playerId)
        val settler = civ.units.getCivUnits().first { it.hasUnique(UniqueType.FoundCity) }
        val tile = settler.getTile()
        settler.destroy()
        civ.addCity(tile.position)
        if (tile.ruleset.tileImprovements.containsKey(Constants.cityCenter))
            tile.setImprovement(Constants.cityCenter)
    }

    /** [GameStarter] makes the civ ID the nation's name; every place that stores it gets [newId] instead. Runs before
     *  any city exists, so only units, the current player and explored tiles hold the old ID. */
    private fun renameCiv(game: GameInfo, civ: Civilization, newId: String) {
        val oldId = civ.civID
        val explored = game.tileMap.values.filter { it.isExplored(civ) }
        for (tile in explored) tile.setExplored(civ, false)
        civ.civID = newId
        for (tile in explored) tile.setExplored(civ, true)
        for (unit in civ.units.getCivUnits()) {
            unit.owner = newId
            if (unit.originalOwner == oldId) unit.originalOwner = newId
        }
        if (game.currentPlayer == oldId) game.currentPlayer = newId
        // no city-states and no barbarians: no other civ has met this one, so no diplomacy holds the old ID
        check(game.civilizations.none { it != civ && it.isAlive() && oldId in it.diplomacy })
    }
}
