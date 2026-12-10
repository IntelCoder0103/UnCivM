package com.unciv.logic.online

import com.unciv.json.json
import com.unciv.logic.GameInfo
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.online.fight.FightResultApplier
import com.unciv.logic.online.fight.FightSetup
import com.unciv.logic.online.fight.PlayerFightResult
import com.unciv.logic.online.fight.StarterLand

/**
 * Players' lands as the server keeps them. Only the land's owner's app writes a land, except the defender's land at
 * the end of a fight on it. Units sent to a fight are listed by the server as away, and every opening of a land leaves
 * them out; what comes home from a fight waits on the server as a delivery until the owner's app adds it to the land
 * and uploads it ([settle]).
 */
object OnlineLands {
    /** The land as a game: away units left out and, [withDeliveries], what came home from fights added */
    fun open(land: Land, withDeliveries: Boolean = true): GameInfo {
        val game = UncivFiles.gameInfoFromString(land.save)
        val playerId = land.playerId.toString()
        if (land.away.isNotEmpty()) FightSetup.removeSentUnits(game, playerId, land.away)
        if (withDeliveries) for (delivery in land.deliveries)
            FightResultApplier.deliver(game.getCivilization(playerId), readResult(delivery.result))
        if (needsNation(game, land)) {
            // after the deliveries, so units that come home are converted too; opened again for fresh transients
            NationChange.convert(game, game.getCivilization(playerId), land.nation!!)
            return UncivFiles.gameInfoFromString(save(game))
        }
        // units home from a fight fought under an earlier nation take this one's version
        if (withDeliveries && land.deliveries.isNotEmpty() && NationChange.fit(game, game.getCivilization(playerId)))
            return UncivFiles.gameInfoFromString(save(game))
        return game
    }

    /** [land]'s save is of another nation than the server holds for it: the player changed country */
    private fun needsNation(game: GameInfo, land: Land): Boolean {
        val nation = land.nation ?: return false
        val civ = game.civilizations.firstOrNull { it.civID == land.playerId.toString() } ?: return false
        return civ.civName != nation && nation in game.ruleset.nations
    }

    /** [land]'s save is of another nation than the server holds: opening it converts it, so it wants uploading */
    fun changedNation(land: Land): Boolean =
        land.nation != null && runCatching { needsNation(UncivFiles.gameInfoFromString(land.save), land) }.getOrDefault(false)

    /** The deliveries [open] added to [land]: an upload of it settles them */
    fun settled(land: Land): List<Long> = land.deliveries.map { it.id }

    /** The server's answer to an upload of a land under attack: it is frozen until the fight ends */
    const val underAttack = 423

    fun save(game: GameInfo): String = UncivFiles.gameInfoToString(game, forceZip = true)

    fun writeResult(result: PlayerFightResult): String = json().toJson(result)

    fun readResult(text: String): PlayerFightResult = json().fromJson(PlayerFightResult::class.java, text)

    /** [me]'s land, made as a starter land and uploaded the first time (right after choosing a country) */
    suspend fun ensureMyLand(client: OnlineClient, me: Me): OnlineResult<Land> {
        val stored = client.land(me.id)
        if (stored !is OnlineResult.Refused || stored.status != 404) return stored
        val nation = me.nation ?: return OnlineResult.Refused(409, "Choose a country first")
        val starter = StarterLand.create(nation, me.id.toString(), seed = me.id)
        val uploaded = client.putLand(save(starter), basedOn = 0, barbarians = OnlineBarbarians.report(starter))
        // another of my devices made it first: use that one
        return if (uploaded is OnlineResult.Refused && uploaded.status == 409) client.land(me.id) else uploaded
    }

    /**
     * My land with its deliveries added and stored, so the units in it have their lasting IDs. Tried twice when the
     * land moved on meanwhile; a land under attack cannot be written and comes back as it is.
     */
    suspend fun settle(client: OnlineClient, myId: Long): OnlineResult<Land> {
        repeat(2) {
            val land = client.land(myId)
            if (land !is OnlineResult.Ok || land.value.deliveries.isEmpty() && !changedNation(land.value)) return land
            val game = open(land.value)
            val uploaded = client.putLand(save(game), land.value.version, settled(land.value), barbarians = OnlineBarbarians.report(game))
            if (uploaded is OnlineResult.Refused && uploaded.status == underAttack) return land
            if (uploaded !is OnlineResult.Refused || uploaded.status != 409) return uploaded
        }
        return client.land(myId)
    }
}
