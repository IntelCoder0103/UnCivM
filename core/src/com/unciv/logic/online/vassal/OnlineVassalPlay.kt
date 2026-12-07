package com.unciv.logic.online.vassal

import com.unciv.logic.automation.civilization.NextTurnAutomation
import com.unciv.logic.online.Choice
import com.unciv.logic.online.ChoiceMade
import com.unciv.logic.online.LandAnswer
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineLandPlay
import com.unciv.logic.online.OnlineLands
import com.unciv.logic.online.OnlineResult
import com.unciv.logic.online.Ties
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
