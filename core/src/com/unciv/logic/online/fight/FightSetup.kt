package com.unciv.logic.online.fight

import com.unciv.logic.online.OnlineBarbarians
import com.unciv.Constants
import com.unciv.logic.GameInfo
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.civilization.diplomacy.DiplomacyManager
import com.unciv.logic.civilization.diplomacy.DiplomaticStatus
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.map.HexMath
import com.unciv.logic.map.tile.Tile
import com.unciv.logic.trade.Trade
import com.unciv.logic.trade.TradeOffer
import com.unciv.logic.trade.TradeOfferType
import com.unciv.models.Counter
import com.unciv.models.ruleset.unique.TemporaryUnique
import com.unciv.models.ruleset.unique.Unique
import com.unciv.models.ruleset.unique.UniqueTarget

/** The units a player sent: [entered] the fight, or [stayedHome] (civilians, ships, no room). IDs as in the player's land. */
class JoinResult(val entered: List<Int>, val stayedHome: List<Int>)

/**
 * Starting a fight on a copy of the defender's land, and players joining it with units from their own lands.
 * Two sides: attackers, and the land's owner with helpers. Same side: peace and open borders; other side: war.
 */
object FightSetup {
    /** Players besides the land's owner */
    const val maxPlayers = 6
    /** A unit with no free tile this close to its side's entry point stays home */
    private const val entryReach = 3
    /** Length of the open-borders agreement between players on one side, and of the resources players bring:
     *  fights never count turns down */
    private const val agreementTurns = 100_000
    private val clockSides = setOf(2, 4, 6, 8, 10, 12)

    fun start(defenderLand: GameInfo, defenderId: String, settings: FightSettings): FightState {
        // a save round trip is a deep copy with every transient rebuilt
        val game = UncivFiles.gameInfoFromString(UncivFiles.gameInfoToString(defenderLand, forceZip = false))
        val defender = game.getCivilization(defenderId)
        // a ruin would pay out in the copy and still stand in the real land
        for (tile in game.tileMap.values.filter { it.tileImprovement?.isAncientRuinsEquivalent() == true }) tile.removeImprovement()
        // a defender's land is clear of barbarians; an older save may not be, and barbarians do not fight in fights
        OnlineBarbarians.removeAll(game)
        return FightState().also {
            it.defenderId = defenderId
            it.settings = settings
            it.capitalLocation = defender.getCapital()!!.location
            it.goldAtEntry[defenderId] = defender.gold
            it.defenderTownIds.addAll(defender.cities.map { city -> city.id })
            for (city in defender.cities) it.townOwners[city.id] = defenderId
            it.unitsAtEntry[defenderId] = defender.units.getCivUnits().mapTo(ArrayList()) { unit -> EnteredUnit(unit.id, unit.name) }
            it.game = game
            FightEnd.noteDefenderUnits(it)
        }
    }

    /**
     * [playerId] joins on [role]'s side with the units [unitIds] of their [playerLand], entering from [side]: the clock
     * position 2, 4, ... 12 of their hex as seen from the defender's hex. After the first turn the player waits in
     * [FightState.pendingJoins] for the next round, but is already in the copy and at war with the other side.
     */
    fun join(state: FightState, playerLand: GameInfo, playerId: String, unitIds: List<Int>, side: Int, role: FightRole): JoinResult {
        check(state.result == null) { "The fight is over" }
        check(playerId != state.defenderId && playerId !in state.attackerIds && playerId !in state.helperIds
            && playerId !in state.pendingJoins) { "$playerId is already in this fight" }
        check(playersIn(state) < maxPlayers) { "The fight is full" }
        require(side in clockSides) { "Side must be a clock position 2, 4, ... 12" }

        val home = playerLand.getCivilization(playerId)
        val civ = addPlayerCiv(state.game, home)
        if (state.round > 1 || state.version > 0) state.pendingJoins[playerId] = role
        else if (role == FightRole.Attacker) state.attackerIds += playerId
        else state.helperIds += playerId
        state.goldAtEntry[playerId] = civ.gold
        setSides(state)
        val result = placeUnits(state.game, home, civ, unitIds, side)
        bringResources(home, civ, result.entered)
        state.unitsAtEntry[playerId] = civ.units.getCivUnits().mapTo(ArrayList()) { EnteredUnit(it.id, it.name) }
        return result
    }

    /** Takes the units that [entered] a fight out of [playerId]'s real land */
    fun removeSentUnits(playerLand: GameInfo, playerId: String, entered: List<Int>) {
        for (unit in playerLand.getCivilization(playerId).units.getCivUnits().filter { it.id in entered }.toList())
            unit.destroy()
    }

    /**
     * War, peace and open borders between every two players in the fight, from [FightState.sideOf]. Set directly on
     * both sides: the engine's peace would teleport units out of the other's land. Open borders come from an
     * agreement, since the engine rebuilds them from agreements on every load.
     */
    fun setSides(state: FightState) {
        val civs = state.game.civilizations.filter { it.civID == state.defenderId || state.sideOf(it.civID) != null }
        for (civ in civs) for (other in civs) {
            if (civ == other) continue
            val diplomacy = civ.diplomacy.getOrPut(other.civID) { DiplomacyManager(civ, other.civID) }
            val sameSide = sideOf(state, civ) == sideOf(state, other)
            diplomacy.diplomaticStatus = if (sameSide) DiplomaticStatus.Peace else DiplomaticStatus.War
            diplomacy.trades.removeAll { it.isFightAgreement() }
            if (sameSide) diplomacy.trades += fightAgreement()
            diplomacy.hasOpenBorders = sameSide // not updateHasOpenBorders(): closing would move units out
        }
    }

    /** Where units from [side] arrive: the land tile of the capital's landmass farthest from the map's centre in the
     *  [side] direction (a starter map's own edge is all ocean) */
    fun entryTarget(game: GameInfo, side: Int): Tile {
        val direction = HexMath.getClockPositionToWorldVector(side)
        val continent = game.civilizations.first { it.getCapital() != null }.getCapital()!!.getCenterTile().getContinent()
        return game.tileMap.values.filter { it.isLand && !it.isImpassible() && it.getContinent() == continent }
            .maxBy { HexMath.hex2WorldCoords(it.position).dot(direction) }
    }

    private fun sideOf(state: FightState, civ: Civilization) =
        if (civ.civID == state.defenderId) FightRole.Helper else state.sideOf(civ.civID)

    private fun playersIn(state: FightState) =
        (state.attackerIds + state.helperIds).count { it !in state.leftIds } + state.pendingJoins.size

    /** The player's civ in the copy: no cities, so it is defeated only when it has no units left */
    private fun addPlayerCiv(game: GameInfo, home: Civilization): Civilization {
        val civ = home.clone()
        civ.cities = listOf()
        civ.hasEverOwnedOriginalCapital = false
        civ.diplomacy.clear()
        civ.proximity.clear()
        civ.popupAlerts.clear()
        // news from the home land ("Gained gold from the ruins") means nothing in the fight
        civ.notifications.clear()
        civ.notificationsLog.clear()
        // seeing a natural wonder first pays gold (El Dorado 500): in a fight every wonder counts as already seen
        for (tile in game.tileMap.values) tile.naturalWonder?.let { if (it !in civ.naturalWonders) civ.naturalWonders += it }
        civ.gameInfo = game
        game.civilizations.add(civ)
        civ.setNationTransient()
        civ.cache.updateState()
        civ.setTransients()
        return civ
    }

    private fun placeUnits(game: GameInfo, home: Civilization, civ: Civilization, unitIds: List<Int>, side: Int): JoinResult {
        val target = entryTarget(game, side)
        val entered = ArrayList<Int>()
        val stayedHome = ArrayList<Int>()
        for (id in unitIds) {
            val unit = home.units.getCivUnits().firstOrNull { it.id == id }
            val tile = if (unit != null && unit.isMilitary() && unit.baseUnit.isLandUnit) freeEntryTile(game, target) else null
            val placed = tile?.let { civ.units.placeUnitNearTile(it.position, game.ruleset.units[unit!!.name]!!, copiedFrom = unit) }
            if (placed == null) stayedHome += id else entered += id
        }
        civ.cache.updateViewableTiles()
        return JoinResult(entered, stayedHome)
    }

    /**
     * The strategic resources the units that [entered] use, as the copy's own supply. A player's civ in the copy has
     * no towns, so without this its Horsemen and Swordsmen would fight short of Horses and Iron. The supply mirrors the
     * home land: what the units use there plus what was left over. A rule that lasts "for N turns", since a fight
     * never runs the next turn that counts such rules down.
     */
    private fun bringResources(home: Civilization, civ: Civilization, entered: List<Int>) {
        val used = Counter<String>()
        for (unit in home.units.getCivUnits().filter { it.id in entered }) used.add(unit.getResourceRequirementsPerTurn())
        val left = home.getCivResourcesByName()
        for ((name, amount) in used) {
            val supply = (amount + (left[name] ?: 0)).coerceAtLeast(0)
            if (supply == 0) continue
            val unique = Unique("Provides [$supply] [$name] <for [$agreementTurns] turns>", UniqueTarget.Global, "Home land")
            civ.temporaryUniques += TemporaryUnique(unique, agreementTurns)
        }
        civ.cache.updateCivResources()
    }

    private fun freeEntryTile(game: GameInfo, target: Tile): Tile? =
        game.tileMap.values
            .filter { it.aerialDistanceTo(target) <= entryReach && it.isLand && !it.isImpassible()
                && it.militaryUnit == null && !it.isCityCenter() }
            .minByOrNull { it.aerialDistanceTo(target) }

    private fun fightAgreement() = Trade().apply {
        theirOffers.add(TradeOffer(Constants.openBorders, TradeOfferType.Agreement, duration = agreementTurns))
    }

    private fun Trade.isFightAgreement() =
        theirOffers.any { it.name == Constants.openBorders && it.duration == agreementTurns }
}
