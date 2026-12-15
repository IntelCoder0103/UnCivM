package com.unciv.logic.online.fight

import com.unciv.json.json
import com.unciv.logic.GameInfo
import com.unciv.logic.files.FileConversions
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.mapunit.MapUnit

/**
 * One online fight: a copy of the defender's land ([game]) with the attackers' and helpers' civs and units in it, plus
 * who plays when. The whole fight travels between players and the server as one save string ([toSaveString]).
 * Player IDs are account IDs and are also the civ IDs in [game].
 */
class FightState {
    /** The land's owner */
    var defenderId = ""
    /** In join order */
    var attackerIds = ArrayList<String>()
    /** In join order */
    var helperIds = ArrayList<String>()
    /** Players who joined after the fight began: they get turns from the next round */
    var pendingJoins = HashMap<String, FightRole>()
    /** Players who switched sides this round: their war and peace change at once, their place in the order at the next round */
    var pendingSwitchIds = HashSet<String>()
    /** Where the defender's capital stood when the fight started (the palace moves if it falls) */
    var capitalLocation = HexCoord()
    /** The town attackers arrive near, picked once when the fight starts; null in fights started before this existed */
    var entryTown: HexCoord? = null
    var round = 1
    /** Index into [turnOrder] */
    var turnIndex = 0
    /** Rises with every turn, so a stale copy can be refused */
    var version = 0
    /** The [version] whose turn has begun on the current player's device; a turn begins once, when first opened */
    var begunVersion = -1
    var settings = FightSettings()
    /** Players the computer stands in for */
    var absentIds = HashSet<String>()
    /** For each of [absentIds] marked by an online app: the server time it was marked (the deadline that ran out) */
    var absentSince = HashMap<String, Long>()
    var leftIds = HashSet<String>()
    /** Each player's gold when they entered */
    var goldAtEntry = HashMap<String, Int>()
    /** Each player's gold at the previous ending check */
    var goldAtLastCheck = HashMap<String, Int>()
    /** The defender's towns when the fight started, by city ID */
    var defenderTownIds = ArrayList<String>()
    /** Every player's units when they entered the copy, to tell the lost ones at the end */
    var unitsAtEntry = HashMap<String, ArrayList<EnteredUnit>>()
    /** Who held each defender town at the last check, by city ID: capture gold is taken back whenever it changes */
    var townOwners = HashMap<String, String>()
    /** Results of players who left, made when they left */
    var leftResults = HashMap<String, PlayerFightResult>()
    /** Null while the fight runs */
    var result: FightResult? = null

    @Transient
    lateinit var game: GameInfo

    /** The defender's units as of the last check. The engine destroys a civ's units with its last town, but the
     *  defender's units outside the capital survive the fight; a destroyed unit still knows its last tile. */
    @Transient
    var defenderUnitsSeen: List<MapUnit> = listOf()

    /** Attackers still in the fight in join order, then the land's owner, then helpers in join order */
    fun turnOrder(): List<String> =
        attackerIds.filter { it !in leftIds } + defenderId + helperIds.filter { it !in leftIds }

    /** The player's side now, counting a switch made this round and a join waiting for the next round;
     *  null for the land's owner and for players who left */
    fun sideOf(playerId: String): FightRole? {
        if (playerId == defenderId || playerId in leftIds) return null
        val joined = when (playerId) {
            in attackerIds -> FightRole.Attacker
            in helperIds -> FightRole.Helper
            else -> return pendingJoins[playerId]
        }
        if (playerId !in pendingSwitchIds) return joined
        return if (joined == FightRole.Attacker) FightRole.Helper else FightRole.Attacker
    }

    fun currentPlayerId(): String = turnOrder()[turnIndex]

    fun toSaveString(): String {
        val save = FightSave(json().toJson(this), UncivFiles.gameInfoToString(game, forceZip = false))
        return FileConversions.zip(json().toJson(save))
    }

    companion object {
        fun fromSaveString(saved: String): FightState {
            val save = json().fromJson(FightSave::class.java, FileConversions.unzip(saved.trim()))
            val state = json().fromJson(FightState::class.java, save.fight)
            state.game = UncivFiles.gameInfoFromString(save.land) // sets the game's transients
            FightEnd.noteDefenderUnits(state)
            return state
        }
    }

    /** Everyone in the fight: the land's owner, attackers, helpers, pending joins and players who left */
    fun allPlayerIds(): List<String> = listOf(defenderId) + attackerIds + helperIds + pendingJoins.keys

    /** The save's two parts: the fight's own fields and the land copy, each as JSON text */
    private class FightSave(var fight: String = "", var land: String = "")
}

/** A unit as it entered a fight copy: its ID there and its name */
class EnteredUnit(var id: Int = 0, var name: String = "")
