package com.unciv.logic.online.fight

import com.unciv.logic.GameInfo
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import com.unciv.logic.online.AppliedJoin
import com.unciv.logic.online.EndingLand
import com.unciv.logic.online.FightEnding
import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.FightPlayer
import com.unciv.logic.online.JoinFight
import com.unciv.logic.online.NewDelivery
import com.unciv.logic.online.Land
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineLands
import com.unciv.logic.online.OnlineResult
import com.unciv.logic.online.PendingJoin
import com.unciv.logic.online.Player
import com.unciv.logic.online.StartFight
import com.unciv.logic.online.TurnUpload

/** A fight as the app has it open: the server's record, the fight itself, and joins waiting to be applied */
class OpenFight(val info: FightInfo, val state: FightState, val pendingJoins: List<PendingJoin>,
                /** Players whose land was taken: nobody opens their fights, so the computer plays their turns at once */
                val computerRun: Set<Long> = emptySet()) {
    /** The turn was played here and only needs sending: sending again after no answer never plays it twice */
    internal var played: List<AppliedJoin>? = null
    /** When each player last opened the fight, read again just before a turn is played */
    internal var lastSeen: Map<Long, Long> = info.lastSeen

    /** The turn waiting now is a taken land's: any app in the fight plays it without waiting for the deadline */
    fun answersAtOnce() = info.currentPlayer in computerRun
}

/**
 * The app's side of an online fight, without a screen: starting and joining fights, opening one, and sending a turn.
 * The server keeps the fight's save and refuses a turn sent for an old version; the app plays the rules.
 * [myId] is this player's account ID, which is also their civ ID in every land and fight.
 */
class OnlineFightPlay(internal val client: OnlineClient, private val myId: Long) {

    /**
     * Starts a fight on [defender]'s land with [unitIds] of [me]'s land; units that cannot fight there stay home. They
     * enter from the side of [from]: my hex, or a land I took that touches [defender].
     */
    suspend fun attack(defender: Player, me: Player, unitIds: List<Int>, from: Player = me): OnlineResult<FightInfo> {
        val settings = when (val result = client.settings()) {
            is OnlineResult.Ok -> result.value
            is OnlineResult.Refused -> return result
            is OnlineResult.NoConnection -> return result
        }
        // a defender's deliveries are still on their way home: not in this fight
        val defenderLand = openLand(defender.id, withDeliveries = false) { return it }
        // a land with only its Settler has nothing to take yet
        if (defenderLand.getCivilization(defender.id.toString()).getCapital() == null)
            return OnlineResult.Refused(409, "[${defender.username}] has not founded a capital yet")
        // my deliveries first: the units I send must have their lasting IDs
        val myLand = when (val settled = OnlineLands.settle(client, me.id)) {
            is OnlineResult.Ok -> OnlineLands.open(settled.value)
            is OnlineResult.Refused -> return settled
            is OnlineResult.NoConnection -> return settled
        }
        val state = FightSetup.start(defenderLand, defender.id.toString(),
            FightSettings(settings.rounds, settings.turnSeconds, settings.wakeDistance, settings.entryDistance))
        val side = entrySide(defender, from)
        val joined = FightSetup.join(state, myLand, me.id.toString(), unitIds, side, FightRole.Attacker)
        if (joined.entered.isEmpty()) return OnlineResult.Refused(400, "None of these units can fight there")
        return client.startFight(StartFight(defender.id, joined.entered, side, state.toSaveString(),
            state.currentPlayerId().toLong(), state.round))
    }

    /** [me] joins a running fight on [defender]'s land, from the side of [from]; the next player to end a turn brings the units in */
    suspend fun join(info: FightInfo, defender: Player, me: Player, role: FightRole, unitIds: List<Int>, from: Player = me): OnlineResult<FightInfo> {
        when (val settled = OnlineLands.settle(client, me.id)) {
            is OnlineResult.Ok -> Unit
            is OnlineResult.Refused -> return settled
            is OnlineResult.NoConnection -> return settled
        }
        return client.joinFight(info.id, JoinFight(role.name, entrySide(defender, from), unitIds))
    }

    /** The fight as the server has it; when it is my turn, the turn begins here (units get their moves) */
    suspend fun open(id: Long): OnlineResult<OpenFight> {
        val fight = when (val result = client.fight(id)) {
            is OnlineResult.Ok -> result.value
            is OnlineResult.Refused -> return result
            is OnlineResult.NoConnection -> return result
        }
        val state = FightState.fromSaveString(fight.save)
        // whose turn the copy shows: the save keeps the player who last began a turn
        if (state.result == null) state.game.getCivilization(state.currentPlayerId()).let {
            state.game.currentPlayer = it.civID
            state.game.currentPlayerCiv = it
        }
        if (fight.info.state == "Running" && state.result == null && state.currentPlayerId() == myId.toString()
            && state.begunVersion != state.version) {
            FightTurns.beginTurn(state)
            state.begunVersion = state.version
        }
        // taken lands, as the player list has them; without an answer their turns wait for the deadline as before
        val computerRun = (client.players() as? OnlineResult.Ok)?.value?.players
            ?.filter { it.heldBy != 0L }?.map { it.id }?.toSet() ?: emptySet()
        return OnlineResult.Ok(OpenFight(fight.info, state, fight.pendingJoins, computerRun))
    }

    /** The server's record of fight [id], lighter than [open]: no save */
    suspend fun latest(id: Long): OnlineResult<FightInfo> = when (val result = client.myFights()) {
        is OnlineResult.Ok -> result.value.firstOrNull { it.id == id }?.let { OnlineResult.Ok(it) }
            ?: OnlineResult.Refused(404, "No such fight")
        is OnlineResult.Refused -> result
        is OnlineResult.NoConnection -> result
    }

    /**
     * A copy of [fight] to play a turn on and send, so the state on screen is never changed off the screen's thread.
     * Send the same copy again after no answer: its turn is played once.
     */
    fun forSending(fight: OpenFight): OpenFight =
        OpenFight(fight.info, FightState.fromSaveString(fight.state.toSaveString()), fight.pendingJoins, fight.computerRun)

    /** Ends my turn: brings in waiting joins, passes the turn and sends it; when the fight ended, also every land */
    suspend fun endTurn(fight: OpenFight) = playAndSend(fight) { FightTurns.endTurn(it) }

    /**
     * After the deadline: the computer plays the current player's turn, as its stand-in, and sends it. A player who did
     * not even open the fight during that turn is marked absent: from then on their turns are played at once, in the
     * same upload as the turn before, until they open the fight again.
     */
    suspend fun playLateTurn(fight: OpenFight) = playAndSend(fight) { state ->
        val late = state.currentPlayerId()
        FightStandIn.playTurn(state)
        val turnBegan = fight.info.deadline - fight.info.settings.turnSeconds * 1000L
        if (seen(fight, late) < turnBegan) {
            FightStandIn.markAbsent(state, late)
            state.absentSince[late] = fight.info.deadline
        }
    }

    /** I go over to the other side; it ends my turn */
    suspend fun switchSide(fight: OpenFight) = playAndSend(fight) { FightSides.switchSide(it, myId.toString()) }

    /** I leave with the units I have left; they come home when the fight ends */
    suspend fun leave(fight: OpenFight) = playAndSend(fight) { FightEnd.leave(it, myId.toString()) }

    private suspend fun playAndSend(fight: OpenFight, turn: (FightState) -> Unit): OnlineResult<FightInfo> {
        val applied = fight.played ?: applyJoins(fight) { return it }.also {
            // who looked at the fight lately, as fresh as the server has it
            (latest(fight.info.id) as? OnlineResult.Ok)?.value?.let { info -> fight.lastSeen = info.lastSeen }
            val state = fight.state
            FightStandIn.markPresent(state, myId.toString())
            for (id in state.absentIds.toList())
                if (seen(fight, id) > (state.absentSince[id] ?: Long.MAX_VALUE)) FightStandIn.markPresent(state, id)
            state.absentSince.keys.retainAll(state.absentIds)
            for (player in fight.info.players)
                if (player.id in fight.computerRun) FightStandIn.markAbsent(state, player.id.toString())
            turn(state)
            FightStandIn.advance(state)
            fight.played = it
        }
        return upload(fight, applied)
    }

    /** When player [id] last opened the fight, on the server's clock; 0 for never */
    private fun seen(fight: OpenFight, id: String) = fight.lastSeen[id.toLong()] ?: 0L

    /** The clock position (2, 4, ... 12) of [me]'s hex as seen from [defender]'s, as [FightSetup.entryTarget] reads it */
    fun entrySide(defender: Player, me: Player): Int {
        val towards = HexMath.hex2WorldCoords(HexCoord.of(me.x - defender.x, me.y - defender.y))
        return (2..12 step 2).maxBy { HexMath.getClockPositionToWorldVector(it).nor().dot(towards) }
    }

    /** The short text everyone sees once the fight ended. [names]: player names by player ID. */
    fun resultText(result: FightResult, names: Map<String, String>): String {
        val lines = ArrayList<String>()
        lines += if (result.outcome == FightOutcome.AttackersWon) "The attackers won." else "The defence won."
        for ((id, player) in result.players) {
            val name = names[id] ?: id
            val lost = if (player.lostUnitNames.isEmpty()) "lost no units"
                else "lost ${player.lostUnitNames.size} (${player.lostUnitNames.joinToString(", ")})"
            val gold = when {
                player.goldGained > 0 -> ", gained ${player.goldGained} gold"
                player.goldGained < 0 -> ", spent ${-player.goldGained} gold"
                else -> ""
            }
            lines += "$name $lost$gold."
        }
        if (result.capitalTaken)
            lines += "The capital fell to ${result.capturerId?.let { names[it] ?: it } ?: "?"}, who chooses: vassal, deport or merge."
        return lines.joinToString("\n")
    }

    /**
     * Brings the joins the server holds into the fight; each joiner's land is opened with the units they sent. Every
     * land is read first, so a land that cannot be read leaves the fight as it was and the turn can be sent again.
     */
    private suspend inline fun applyJoins(fight: OpenFight, refused: (OnlineResult<Nothing>) -> Nothing): List<AppliedJoin> {
        val lands = fight.pendingJoins.map { join ->
            when (val result = client.land(join.playerId)) {
                is OnlineResult.Ok -> result.value
                is OnlineResult.Refused -> refused(result)
                is OnlineResult.NoConnection -> refused(result)
            }
        }
        val applied = ArrayList<AppliedJoin>()
        for ((join, land) in fight.pendingJoins.zip(lands)) {
            // a waiting join's units are still in the land; what comes home meanwhile is not part of the join
            val game = OnlineLands.open(land, withDeliveries = false)
            val role = if (join.role == FightRole.Helper.name) FightRole.Helper else FightRole.Attacker
            val stayedHome = try {
                FightSetup.join(fight.state, game, join.playerId.toString(), join.unitIds, join.side, role).stayedHome
            } catch (_: IllegalStateException) {
                join.unitIds // full, over, or already in: everything stays home
            }
            applied += AppliedJoin(join.playerId, stayedHome)
        }
        return applied
    }

    /** Sends the turn; a fight that ended takes every land with it, read again and retried when one changed meanwhile */
    private suspend fun upload(fight: OpenFight, applied: List<AppliedJoin>): OnlineResult<FightInfo> {
        val state = fight.state
        val save = state.toSaveString()
        val players = playersOf(state)
        val currentPlayer = state.currentPlayerId().toLong()
        val result = state.result
        if (result == null)
            return client.uploadTurn(fight.info.id, TurnUpload(fight.info.version, save, currentPlayer, state.round, players, applied))
        var answer: OnlineResult<FightInfo> = OnlineResult.NoConnection("not sent")
        repeat(endingTries) {
            val ending = ending(fight.info.id, state, result) { return it }
            answer = client.uploadTurn(fight.info.id,
                TurnUpload(fight.info.version, save, currentPlayer, state.round, players, applied, ending))
            val refused = answer as? OnlineResult.Refused
            if (refused == null || refused.status != 409 || !refused.message.startsWith("A land changed")) return answer
        }
        return answer
    }

    /**
     * Every player's land as the server has it now, with the fight's result written in. Only this fight's units are
     * left out: units away in other fights stay in the save, still listed as away there.
     */
    private suspend inline fun ending(fightId: Long, state: FightState, result: FightResult,
                                      refused: (OnlineResult<Nothing>) -> Nothing): FightEnding {
        // only the defender's land is written (it is frozen); everyone else gets a delivery, even with nothing in it,
        // since settling it is what frees their sent units on the server
        val defenderId = state.defenderId.toLong()
        val land = when (val answer = client.land(defenderId)) {
            is OnlineResult.Ok -> answer.value
            is OnlineResult.Refused -> refused(answer)
            is OnlineResult.NoConnection -> refused(answer)
        }
        val game = OnlineLands.open(land.copy(away = land.awayIn.filter { it.fightId == fightId }.map { it.unitId }), withDeliveries = false)
        FightResultApplier.applyToDefender(result, game, state.defenderId)
        val deliveries = result.players.filterKeys { it != state.defenderId }
            .map { (id, playerResult) -> NewDelivery(id.toLong(), OnlineLands.writeResult(playerResult)) }
        val names = (client.players() as? OnlineResult.Ok)?.value?.players.orEmpty().associate { it.id.toString() to it.username }
        return FightEnding(resultText(result, names), listOf(EndingLand(defenderId, OnlineLands.save(game), land.version)), deliveries,
            capitalTakerId = result.capturerId?.takeIf { result.capitalTaken }?.toLong())
    }

    /** Everyone in the fight for the server: the land's owner, attackers, helpers, then joins waiting for the next round */
    private fun playersOf(state: FightState): List<FightPlayer> {
        fun role(id: String) = (state.sideOf(id) ?: if (id in state.attackerIds) FightRole.Attacker else FightRole.Helper).name
        return listOf(FightPlayer(state.defenderId.toLong(), "Defender")) +
            (state.attackerIds + state.helperIds + state.pendingJoins.keys).distinct()
                .map { FightPlayer(it.toLong(), role(it), it in state.leftIds) }
    }

    private suspend inline fun openLand(playerId: Long, withDeliveries: Boolean = true, refused: (OnlineResult<Nothing>) -> Nothing): GameInfo =
        when (val result = client.land(playerId)) {
            is OnlineResult.Ok -> OnlineLands.open(result.value, withDeliveries)
            is OnlineResult.Refused -> refused(result)
            is OnlineResult.NoConnection -> refused(result)
        }

    companion object {
        /** Sending an ending again after a land changed meanwhile */
        private const val endingTries = 3
    }
}
