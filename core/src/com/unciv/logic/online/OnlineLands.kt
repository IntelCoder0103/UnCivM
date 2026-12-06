package com.unciv.logic.online

import com.unciv.logic.GameInfo
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.online.fight.FightSetup
import com.unciv.logic.online.fight.StarterLand

/**
 * Players' lands as the server keeps them. A land save is rewritten only when a fight ends; units sent to a fight
 * meanwhile are listed by the server as away, and every opening of a land leaves them out.
 */
object OnlineLands {
    fun open(land: Land): GameInfo {
        val game = UncivFiles.gameInfoFromString(land.save)
        if (land.away.isNotEmpty()) FightSetup.removeSentUnits(game, land.playerId.toString(), land.away)
        return game
    }

    fun save(game: GameInfo): String = UncivFiles.gameInfoToString(game, forceZip = true)

    /** [me]'s land, made as a starter land and uploaded the first time (right after choosing a country) */
    suspend fun ensureMyLand(client: OnlineClient, me: Me): OnlineResult<Land> {
        val stored = client.land(me.id)
        if (stored !is OnlineResult.Refused || stored.status != 404) return stored
        val nation = me.nation ?: return OnlineResult.Refused(409, "Choose a country first")
        val starter = StarterLand.create(nation, me.id.toString(), seed = me.id)
        val uploaded = client.putLand(save(starter), basedOn = 0)
        // another of my devices made it first: use that one
        return if (uploaded is OnlineResult.Refused && uploaded.status == 409) client.land(me.id) else uploaded
    }
}
