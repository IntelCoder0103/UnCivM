package com.unciv.logic.online.vassal

import com.unciv.logic.automation.civilization.NextTurnAutomation
import com.unciv.logic.online.Choice
import com.unciv.logic.online.ChoiceMade
import com.unciv.logic.online.LandAnswer
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineLandPlay
import com.unciv.logic.online.OnlineLands
import com.unciv.logic.online.OnlineResult
import com.unciv.logic.civilization.Civilization
import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.MyCalendar
import com.unciv.logic.online.SupportRequest
import com.unciv.logic.online.SupportSend
import com.unciv.logic.online.TechGift
import com.unciv.logic.online.Ties
import com.unciv.logic.online.fight.OnlineFightPlay
import com.unciv.logic.online.fight.PlayerFightResult
import com.unciv.logic.online.time.TechGate
import com.unciv.utils.Log

/**
 * The app's side of masters, vassals and taken lands, without a screen. For Deport and Merge this app (the taker's)
 * builds both new lands from the loser's land as the server has it; the server only stores them.
 */
class OnlineVassalPlay(private val client: OnlineClient, private val myId: Long) {
    suspend fun ties(): OnlineResult<Ties> = client.ties()

    /**
     * Makes [what] (Vassal, Deport or Merge) of [choice]; I play [holderNation]. Deport and Merge of a player: the
     * loser's towns go to a taken land of a new land account, and the loser restarts with their techs, a Settler per
     * town and their army. A taken land that lost goes to me as it is.
     */
    suspend fun choose(choice: Choice, what: String, holderNation: String): OnlineResult<Ties> {
        if (what == "Vassal") return client.choose(choice.fightId, ChoiceMade("Vassal"))
        val land = when (val result = client.land(choice.loserId)) {
            is OnlineResult.Ok -> result.value
            is OnlineResult.Refused -> return result
            is OnlineResult.NoConnection -> return result
        }
        if (choice.takenLand) return client.choose(choice.fightId, ChoiceMade(what, land.save, null, land.version))
        val loserId = choice.loserId.toString()
        // read before reserving, so a land no app can read reserves no land account; units away in other fights stay
        // out: they come home to the loser's new land as deliveries
        val game = try { OnlineLands.open(land, withDeliveries = false).also { it.getCivilization(loserId) } }
            catch (e: Exception) { return unreadable(e) }
        val landId = when (val result = client.reserveLand(choice.fightId)) {
            is OnlineResult.Ok -> result.value.landId
            is OnlineResult.Refused -> return result
            is OnlineResult.NoConnection -> return result
        }
        val (taken, restart) = try {
            val nation = game.getCivilization(loserId).civName
            LandTransfer.takenLand(game, loserId, landId.toString(), holderNation) to
                LandTransfer.restartLand(nation, loserId, seed = choice.loserId * 31 + land.version, LandTransfer.restartPackage(game, loserId))
        } catch (e: Exception) { return unreadable(e) }
        return client.choose(choice.fightId, ChoiceMade(what, OnlineLands.save(taken), OnlineLands.save(restart), land.version, landId))
    }

    private fun unreadable(e: Exception): OnlineResult.Refused {
        Log.error("A taken land could not be read", e)
        return OnlineResult.Refused(0, "The taken land cannot be read")
    }

    suspend fun setTribute(vassalId: Long, percent: Int): OnlineResult<Ties> = client.setTribute(vassalId, percent)

    /** The techs I can give [receiverId] (my vassal or taken land) now, from both lands as the server has them */
    suspend fun givable(receiverId: Long): OnlineResult<List<String>> = when (val both = bothLands(receiverId)) {
        is OnlineResult.Ok -> OnlineResult.Ok(both.value.let { (giver, receiver, gate) -> TechTransfer.givable(giver, receiver, gate).map { it.name } })
        is OnlineResult.Refused -> both
        is OnlineResult.NoConnection -> both
    }

    /**
     * Gives [tech] to [receiverId], paying gems: checked first on both lands as the server has them, so a tech the
     * receiver cannot take costs nothing. My calendar after (with my gems).
     */
    suspend fun giveTech(receiverId: Long, tech: String): OnlineResult<MyCalendar> {
        val (giver, receiver, gate) = when (val both = bothLands(receiverId)) {
            is OnlineResult.Ok -> both.value
            is OnlineResult.Refused -> return both
            is OnlineResult.NoConnection -> return both
        }
        val technology = giver.gameInfo.ruleset.technologies[tech] ?: return OnlineResult.Refused(0, "No such tech: [$tech]")
        TechTransfer.problem(technology, giver, receiver, gate)?.let { return OnlineResult.Refused(0, it) }
        return client.giveTech(TechGift(receiverId, tech, OnlineLands.writeResult(PlayerFightResult(techs = arrayListOf(tech)))))
    }

    /** My civ and [receiverId]'s from the lands on the server, and my calendar's era gate */
    private suspend fun bothLands(receiverId: Long): OnlineResult<Triple<Civilization, Civilization, TechGate>> {
        val calendar = when (val result = client.myCalendar()) {
            is OnlineResult.Ok -> result.value
            is OnlineResult.Refused -> return result
            is OnlineResult.NoConnection -> return result
        }
        val civs = ArrayList<Civilization>()
        for (id in listOf(myId, receiverId)) {
            val land = when (val result = client.land(id)) {
                is OnlineResult.Ok -> result.value
                is OnlineResult.Refused -> return result
                is OnlineResult.NoConnection -> return result
            }
            civs += try { OnlineLands.open(land).getCivilization(id.toString()) }
                catch (e: Exception) { return unreadable(e) }
        }
        return OnlineResult.Ok(Triple(civs[0], civs[1], TechGate.of(calendar)))
    }

    suspend fun askSupport(fightId: Long, vassalId: Long): OnlineResult<Ties> = client.askSupport(fightId, vassalId)

    /** Sends [unitIds] of my land to my master's fight, entering from [side] */
    suspend fun sendSupport(request: SupportRequest, unitIds: List<Int>, side: Int): OnlineResult<FightInfo> =
        client.sendSupport(request.fightId, SupportSend(side, unitIds))

    /**
     * For each support I asked that waits past its time: up to the world's support limit of the vassal's military units
     * at home, strongest first, from the side facing the defender. How many were sent.
     */
    suspend fun sendLateSupport(): Int {
        val ties = (client.ties() as? OnlineResult.Ok)?.value ?: return 0
        // the server's time: a device's clock may be off
        val now = (client.myCalendar() as? OnlineResult.Ok)?.value?.now ?: return 0
        val late = ties.supportAsking.filter { it.state == "Waiting" && it.deadline <= now }
        if (late.isEmpty()) return 0
        val most = (client.settings() as? OnlineResult.Ok)?.value?.supportArmies ?: return 0
        val players = (client.players() as? OnlineResult.Ok)?.value?.players ?: return 0
        var sent = 0
        for (request in late) try {
            val vassal = players.firstOrNull { it.id == request.vassalId } ?: continue
            val defender = players.firstOrNull { it.id == request.defenderId } ?: continue
            val land = (client.land(request.vassalId) as? OnlineResult.Ok)?.value ?: continue
            val army = OnlineLands.open(land, withDeliveries = false).getCivilization(request.vassalId.toString()).units.getCivUnits()
                .filter { it.isMilitary() }.sortedByDescending { it.baseUnit.strength }.take(most).map { it.id }.toList()
            if (army.isEmpty()) continue
            val side = OnlineFightPlay(client, myId).entrySide(defender, vassal)
            if (client.sendLateSupport(request.fightId, request.vassalId, SupportSend(side, army)) is OnlineResult.Ok) sent++
        } catch (e: Exception) {
            Log.error("Late support for fight ${request.fightId} could not be sent", e)
        }
        return sent
    }

    /**
     * Plays one computer turn of each taken land I hold with the controller on, with my calendar's era gate, and sends
     * it; how many were stored. Call it after each Next turn of my own land.
     */
    suspend fun runControllers(): Int {
        val held = (client.ties() as? OnlineResult.Ok)?.value?.held.orEmpty().filter { it.controller }
        var stored = 0
        for (land in held) try {
            val play = OnlineLandPlay(client, myId, land.id)
            val open = (play.open() as? OnlineResult.Ok)?.value ?: continue
            val game = open.game
            NextTurnAutomation.automateCivMoves(game.getCivilization(land.id.toString()))
            game.nextTurn()
            if (play.upload(open, game) == LandAnswer.Stored) stored++
        } catch (e: Exception) {
            // one broken land does not stop the others, nor my own land's turn
            Log.error("The controller could not play taken land ${land.id}", e)
        }
        return stored
    }
}
