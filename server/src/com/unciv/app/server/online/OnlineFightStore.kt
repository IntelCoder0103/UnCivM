package com.unciv.app.server.online

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.sql.ResultSet
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** What a fight call gives: the answer, or a refusal with its HTTP status and message */
sealed class FightAnswer<out T> {
    class Done<T>(val value: T) : FightAnswer<T>()
    class Refused(val status: Int, val message: String) : FightAnswer<Nothing>()
}

/**
 * Fights in the online store's database. The server never reads a fight's save: it keeps whose turn it is, the
 * version, the deadline, the players and their sides, pending joins, and which units are away from their lands.
 * Every call is one transaction, alone, so two uploads for one version cannot both count.
 */
class OnlineFightStore(private val store: OnlineStore, private val world: OnlineWorld, private val vassals: OnlineVassalStore) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val connection get() = store.connection

    init {
        connection.createStatement().use {
            it.executeUpdate("CREATE TABLE IF NOT EXISTS fights (id INTEGER PRIMARY KEY, defender_id INTEGER NOT NULL, " +
                "state TEXT NOT NULL, version INTEGER NOT NULL, current_player INTEGER NOT NULL, deadline INTEGER NOT NULL, " +
                "round INTEGER NOT NULL, save TEXT NOT NULL, settings TEXT NOT NULL, result TEXT)")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS fight_players (fight_id INTEGER NOT NULL, account_id INTEGER NOT NULL, " +
                "role TEXT NOT NULL, left_fight INTEGER NOT NULL, ord INTEGER NOT NULL, PRIMARY KEY(fight_id, account_id))")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS pending_joins (fight_id INTEGER NOT NULL, account_id INTEGER NOT NULL, " +
                "role TEXT NOT NULL, side INTEGER NOT NULL, unit_ids TEXT NOT NULL, PRIMARY KEY(fight_id, account_id))")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS fight_seen (fight_id INTEGER NOT NULL, account_id INTEGER NOT NULL, " +
                "seen_at INTEGER NOT NULL, PRIMARY KEY(fight_id, account_id))")
        }
    }

    fun start(attacker: Account, request: StartFight, now: Long): FightAnswer<FightInfo> = store.transaction {
        val defender = store.player(request.defenderId) ?: return@transaction FightAnswer.Refused(404, "Unknown player")
        val me = store.player(attacker.id) ?: return@transaction FightAnswer.Refused(400, "Choose a country first")
        if (defender.id == me.id) return@transaction FightAnswer.Refused(400, "You cannot attack yourself")
        if (!isSide(request.side)) return@transaction FightAnswer.Refused(400, "A side is a clock position: 2, 4, 6, 8, 10 or 12")
        if (!reaches(me, defender)) return@transaction FightAnswer.Refused(400, "You can only attack a neighbour")
        clearProblem(me)?.let { return@transaction it }
        if (defender.clearing) return@transaction FightAnswer.Refused(403, "${defender.username} is still clearing their land of barbarians")
        if (store.isImmune(defender.id, now))
            return@transaction FightAnswer.Refused(403, "${defender.username} is protected until ${dateOf(defender.immuneUntil)}")
        if (runningFightOn(defender.id) != null) return@transaction FightAnswer.Refused(409, "Already under attack: join that fight")
        vassals.waitingFor(defender.id, now)?.let {
            return@transaction FightAnswer.Refused(409, "${defender.username} waits for ${nameOf(it.takerId)} to choose")
        }
        vassals.waitingFor(me.id, now)?.let { return@transaction FightAnswer.Refused(423, "Wait for ${nameOf(it.takerId)} to choose") }
        unitProblem(me.id, request.unitIds)?.let { return@transaction it }
        vassals.fightProblem(me, defender.id, "Attacker")?.let { return@transaction it }
        vassals.usePermission(me.id, defender.id)
        cancelJoins(defender.id)
        vassals.supportCancelled(defender.id)
        val settings = store.settings()
        val id = connection.prepareStatement("INSERT INTO fights (defender_id, state, version, current_player, deadline, round, " +
            "save, settings) VALUES (?, 'Running', 1, ?, ?, ?, ?, ?)").use {
            it.setLong(1, defender.id)
            it.setLong(2, request.currentPlayer)
            it.setLong(3, now + settings.turnSeconds * 1000L)
            it.setInt(4, request.round)
            it.setString(5, request.save)
            it.setString(6, json.encodeToString(WorldSettings.serializer(), settings))
            it.executeUpdate()
            it.generatedKeys.use { keys -> keys.next(); keys.getLong(1) }
        }
        writePlayers(id, listOf(FightPlayer(defender.id, "Defender"), FightPlayer(me.id, "Attacker")))
        markAway(me.id, request.unitIds, id)
        store.touchLand(me.id)
        if (settings.immuneEndsOnAttack) store.endImmunity(me.id)
        FightAnswer.Done(info(id)!!)
    }

    fun join(account: Account, fightId: Long, request: JoinFight, now: Long): FightAnswer<FightInfo> = store.transaction {
        val info = info(fightId) ?: return@transaction FightAnswer.Refused(404, "No such fight")
        if (info.state != "Running") return@transaction FightAnswer.Refused(409, "The fight is over")
        if (request.role !in setOf("Attacker", "Helper")) return@transaction FightAnswer.Refused(400, "Join as Attacker or Helper")
        if (!isSide(request.side)) return@transaction FightAnswer.Refused(400, "A side is a clock position: 2, 4, 6, 8, 10 or 12")
        if (account.id == info.defenderId) return@transaction FightAnswer.Refused(400, "It is your own land")
        val pending = pendingJoins(fightId)
        if (info.players.any { it.id == account.id } || pending.any { it.playerId == account.id })
            return@transaction FightAnswer.Refused(409, "You are already in this fight")
        val inFight = info.players.count { it.role != "Defender" && !it.left } + pending.size
        if (inFight >= maxPlayers) return@transaction FightAnswer.Refused(409, "The fight is full")
        val me = store.player(account.id) ?: return@transaction FightAnswer.Refused(400, "Choose a country first")
        clearProblem(me)?.let { return@transaction it }
        val defender = store.player(info.defenderId)!!
        // a master helps their vassal from afar
        val fromAfar = request.role == "Helper" && vassals.isMasterOf(me.id, defender.id)
        if (!reaches(me, defender) && !fromAfar) return@transaction FightAnswer.Refused(400, "You can only join a neighbour's fight")
        vassals.waitingFor(me.id, now)?.let { return@transaction FightAnswer.Refused(423, "Wait for ${nameOf(it.takerId)} to choose") }
        unitProblem(me.id, request.unitIds)?.let { return@transaction it }
        vassals.fightProblem(me, defender.id, request.role)?.let { return@transaction it }
        vassals.usePermission(me.id, defender.id)
        addPendingJoin(fightId, account.id, request.role, request.side, request.unitIds)
        // the units stay in the land until the join is applied: only then are they away
        if (request.role == "Attacker" && store.settings().immuneEndsOnAttack) store.endImmunity(me.id)
        FightAnswer.Done(info(fightId)!!)
    }

    /** A master attacking in fight [fightId] asks their vassal [vassalId] for units, to send within the support time */
    fun askSupport(account: Account, fightId: Long, vassalId: Long, now: Long): FightAnswer<Ties> = store.transaction {
        val info = info(fightId) ?: return@transaction FightAnswer.Refused(404, "No such fight")
        if (info.state != "Running") return@transaction FightAnswer.Refused(409, "The fight is over")
        if (info.players.none { it.id == account.id && it.role == "Attacker" && !it.left })
            return@transaction FightAnswer.Refused(403, "You do not attack in this fight")
        if (!vassals.isMasterOf(account.id, vassalId)) return@transaction FightAnswer.Refused(403, "It is not your vassal")
        if (vassalId == info.defenderId) return@transaction FightAnswer.Refused(400, "That is the defender")
        if (vassals.support(fightId, vassalId) != null) return@transaction FightAnswer.Refused(409, "Asked already")
        vassals.addSupport(SupportRequest(fightId, account.id, vassalId, info.defenderId,
            now + store.settings().supportMinutes * 60_000L, "Waiting"))
        FightAnswer.Done(vassals.tiesNow(account.id))
    }

    /** The vassal sends the support their master asked for: their units join as attackers, from afar too */
    fun sendSupport(account: Account, fightId: Long, send: SupportSend): FightAnswer<FightInfo> = store.transaction {
        val request = vassals.support(fightId, account.id) ?: return@transaction FightAnswer.Refused(404, "No support was asked of you")
        supportJoin(request, send)
    }

    /** The master sends their vassal's support once the vassal let the time pass: the units their app picked */
    fun sendLateSupport(account: Account, fightId: Long, vassalId: Long, send: SupportSend, now: Long): FightAnswer<FightInfo> = store.transaction {
        val request = vassals.support(fightId, vassalId) ?: return@transaction FightAnswer.Refused(404, "No such support request")
        if (request.masterId != account.id) return@transaction FightAnswer.Refused(403, "It is not your request")
        if (request.state == "Waiting" && now < request.deadline)
            return@transaction FightAnswer.Refused(409, "${nameOf(vassalId)} can still send it")
        supportJoin(request, send)
    }

    private fun supportJoin(request: SupportRequest, send: SupportSend): FightAnswer<FightInfo> {
        if (request.state != "Waiting") return FightAnswer.Refused(409, "This support was ${request.state.lowercase()}")
        val most = store.settings().supportArmies
        if (send.unitIds.size !in 1..most) return FightAnswer.Refused(400, "Send 1 to [$most] units")
        if (!isSide(send.side)) return FightAnswer.Refused(400, "A side is a clock position: 2, 4, 6, 8, 10 or 12")
        val info = info(request.fightId)!!
        val pending = pendingJoins(request.fightId)
        if (info.players.any { it.id == request.vassalId } || pending.any { it.playerId == request.vassalId })
            return FightAnswer.Refused(409, "Already in this fight")
        if (info.players.count { it.role != "Defender" && !it.left } + pending.size >= maxPlayers) return FightAnswer.Refused(409, "The fight is full")
        store.player(request.vassalId)?.let { vassal -> clearProblem(vassal)?.let { return it } }
        unitProblem(request.vassalId, send.unitIds)?.let { return it }
        addPendingJoin(request.fightId, request.vassalId, "Attacker", send.side, send.unitIds)
        vassals.setSupportState(request.fightId, request.vassalId, "Sent")
        if (store.settings().immuneEndsOnAttack) store.endImmunity(request.vassalId)
        return FightAnswer.Done(info(request.fightId)!!)
    }

    /** A player whose home land still has barbarians stays out of world fights */
    private fun clearProblem(player: Player): FightAnswer.Refused? =
        if (player.clearing) FightAnswer.Refused(403, "Clear your land of barbarians first") else null

    private fun addPendingJoin(fightId: Long, accountId: Long, role: String, side: Int, unitIds: List<Int>) {
        connection.prepareStatement("INSERT INTO pending_joins (fight_id, account_id, role, side, unit_ids) VALUES (?, ?, ?, ?, ?)").use {
            it.setLong(1, fightId)
            it.setLong(2, accountId)
            it.setString(3, role)
            it.setInt(4, side)
            it.setString(5, json.encodeToString(intList, unitIds))
            it.executeUpdate()
        }
    }

    /** Fight [fightId] with its save; [viewer] looked at it at [now] (the stand-in tells absent players by that) */
    fun fight(fightId: Long, viewer: Long? = null, now: Long = 0): Fight? = store.transaction {
        if (info(fightId) == null) return@transaction null
        if (viewer != null)
            connection.prepareStatement("INSERT OR REPLACE INTO fight_seen (fight_id, account_id, seen_at) VALUES (?, ?, ?)").use {
                it.setLong(1, fightId)
                it.setLong(2, viewer)
                it.setLong(3, now)
                it.executeUpdate()
            }
        val info = info(fightId)!!
        val save = connection.prepareStatement("SELECT save FROM fights WHERE id = ?").use {
            it.setLong(1, fightId)
            it.executeQuery().use { row -> row.next(); row.getString(1) }
        }
        Fight(info, save, pendingJoins(fightId))
    }

    /** Running fights [accountId] is in (pending joins too), then the last ten that ended */
    fun fightsOf(accountId: Long): List<FightInfo> = store.transaction {
        val ids = connection.prepareStatement("SELECT f.id FROM fights f WHERE f.id IN " +
            "(SELECT fight_id FROM fight_players WHERE account_id = ? UNION SELECT fight_id FROM pending_joins WHERE account_id = ?) " +
            "ORDER BY f.state = 'Running' DESC, f.id DESC").use {
            it.setLong(1, accountId)
            it.setLong(2, accountId)
            it.executeQuery().use { row -> buildList { while (row.next()) add(row.getLong(1)) } }
        }
        val infos = ids.mapNotNull { info(it) }
        infos.filter { it.state == "Running" } + infos.filter { it.state != "Running" }.take(10)
    }

    /** Every running fight, so each player can see which lands are under attack */
    fun running(): List<FightInfo> = store.transaction {
        val ids = connection.prepareStatement("SELECT id FROM fights WHERE state = 'Running' ORDER BY id").use {
            it.executeQuery().use { row -> buildList { while (row.next()) add(row.getLong(1)) } }
        }
        ids.mapNotNull { info(it) }
    }

    fun turn(account: Account, fightId: Long, upload: TurnUpload, now: Long): FightAnswer<FightInfo> = store.transaction {
        val info = info(fightId) ?: return@transaction FightAnswer.Refused(404, "No such fight")
        if (info.state != "Running") return@transaction FightAnswer.Refused(409, "The fight is over")
        if (upload.basedOn != info.version) return@transaction FightAnswer.Refused(409, "The fight moved on, reload it")
        // a player waiting to join counts too: when nobody else is there, an absent player must not block them
        val inFight = info.players.any { it.id == account.id } || pendingJoins(fightId).any { it.playerId == account.id }
        // a taken land never plays its own turns: anyone in the fight plays them at once
        val nobodyPlays = vassals.holderOf(info.currentPlayer) != null
        if (account.id != info.currentPlayer && !(inFight && (now > info.deadline || nobodyPlays)))
            return@transaction FightAnswer.Refused(403, "It is not your turn")
        uploadProblem(info, pendingJoins(fightId), upload)?.let { return@transaction it }
        val ending = upload.ending
        if (ending != null && ending.lands.any { (store.land(it.playerId)?.version ?: 0) != it.basedOn })
            return@transaction FightAnswer.Refused(409, "A land changed, reload it")

        val deadline = if (upload.currentPlayer != info.currentPlayer) now + info.settings.turnSeconds * 1000L else info.deadline
        connection.prepareStatement("UPDATE fights SET version = ?, save = ?, current_player = ?, round = ?, deadline = ? WHERE id = ?").use {
            it.setInt(1, info.version + 1)
            it.setString(2, upload.save)
            it.setLong(3, upload.currentPlayer)
            it.setInt(4, upload.round)
            it.setLong(5, deadline)
            it.setLong(6, fightId)
            it.executeUpdate()
        }
        writePlayers(fightId, upload.players)
        val waiting = pendingJoins(fightId)
        for (applied in upload.appliedJoins) {
            connection.prepareStatement("DELETE FROM pending_joins WHERE fight_id = ? AND account_id = ?").use {
                it.setLong(1, fightId)
                it.setLong(2, applied.playerId)
                it.executeUpdate()
            }
            val join = waiting.firstOrNull { it.playerId == applied.playerId }
            // the units left the land now: a copy of the land opened before must not be stored again
            if (join != null) markAway(applied.playerId, join.unitIds - applied.stayedHome.toSet(), fightId)
            store.touchLand(applied.playerId)
        }
        if (ending != null) {
            for (land in ending.lands) store.writeLand(land.playerId, land.save, land.basedOn + 1)
            for (delivery in ending.deliveries) store.addDelivery(delivery.playerId, fightId, delivery.result)
            // units of a player with a delivery stay listed as away until their app settles it: their land save still
            // holds them. Everyone else's sent units (joins never applied) are free again.
            val delivered = ending.deliveries.map { it.playerId }
            connection.prepareStatement("DELETE FROM away_units WHERE fight_id = ? AND account_id NOT IN " +
                "(${delivered.joinToString(",").ifEmpty { "-1" }})").use {
                it.setLong(1, fightId)
                it.executeUpdate()
            }
            connection.prepareStatement("DELETE FROM pending_joins WHERE fight_id = ?").use {
                it.setLong(1, fightId)
                it.executeUpdate()
            }
            connection.prepareStatement("UPDATE fights SET state = 'Ended', result = ? WHERE id = ?").use {
                it.setString(1, ending.result)
                it.setLong(2, fightId)
                it.executeUpdate()
            }
            ending.capitalTakerId?.let { vassals.capitalTaken(fightId, it, info.defenderId, now) }
        }
        FightAnswer.Done(info(fightId)!!)
    }

    /**
     * A refusal when [upload] names someone it may not: the server runs no fight rules, but an app may only list the
     * fight's players and its waiting joiners, apply joins that are waiting, write the defender's land and deliver to
     * the others
     */
    private fun uploadProblem(info: FightInfo, pending: List<PendingJoin>, upload: TurnUpload): FightAnswer.Refused? {
        val known = info.players.map { it.id }.toSet() + pending.map { it.playerId }
        val listed = upload.players.map { it.id }
        val owner = upload.players.firstOrNull()
        val endingLands = upload.ending?.lands.orEmpty().map { it.playerId }
        val deliveredTo = upload.ending?.deliveries.orEmpty().map { it.playerId }
        return when {
            owner == null || owner.id != info.defenderId || owner.role != "Defender" ->
                FightAnswer.Refused(400, "The turn must list the land's owner first")
            upload.players.drop(1).any { it.role !in setOf("Attacker", "Helper") } ->
                FightAnswer.Refused(400, "Players fight as Attacker or Helper")
            listed.any { it !in known } || listed.size != listed.toSet().size ->
                FightAnswer.Refused(400, "The turn lists a player who is not in the fight")
            upload.currentPlayer !in listed -> FightAnswer.Refused(400, "The next player is not in the fight")
            upload.appliedJoins.any { applied -> pending.none { it.playerId == applied.playerId } } ->
                FightAnswer.Refused(400, "The turn applies a join that is not waiting")
            endingLands.any { it != info.defenderId } || endingLands.size > 1 ->
                FightAnswer.Refused(400, "An ending writes only the defender's land")
            deliveredTo.any { it !in known || it == info.defenderId } || deliveredTo.size != deliveredTo.toSet().size ->
                FightAnswer.Refused(400, "The ending delivers to a player outside the fight")
            upload.ending?.capitalTakerId?.let { taker -> upload.players.none { it.id == taker && it.role == "Attacker" } } == true ->
                FightAnswer.Refused(400, "Only an attacker takes the capital")
            else -> null
        }
    }

    private fun info(fightId: Long): FightInfo? =
        connection.prepareStatement("SELECT id, defender_id, state, version, current_player, deadline, round, settings, result " +
            "FROM fights WHERE id = ?").use {
            it.setLong(1, fightId)
            it.executeQuery().use { row -> if (row.next()) infoFrom(row) else null }
        }

    private fun infoFrom(row: ResultSet): FightInfo {
        val id = row.getLong(1)
        return FightInfo(id, row.getLong(2), row.getString(3), row.getInt(4), row.getLong(5), row.getLong(6), row.getInt(7),
            players(id), json.decodeFromString(WorldSettings.serializer(), row.getString(8)), row.getString(9), lastSeen(id))
    }

    private fun lastSeen(fightId: Long): Map<Long, Long> =
        connection.prepareStatement("SELECT account_id, seen_at FROM fight_seen WHERE fight_id = ?").use {
            it.setLong(1, fightId)
            it.executeQuery().use { row -> buildMap { while (row.next()) put(row.getLong(1), row.getLong(2)) } }
        }

    private fun players(fightId: Long): List<FightPlayer> =
        connection.prepareStatement("SELECT account_id, role, left_fight FROM fight_players WHERE fight_id = ? ORDER BY ord").use {
            it.setLong(1, fightId)
            it.executeQuery().use { row -> buildList { while (row.next()) add(FightPlayer(row.getLong(1), row.getString(2), row.getInt(3) != 0)) } }
        }

    private fun writePlayers(fightId: Long, players: List<FightPlayer>) {
        connection.prepareStatement("DELETE FROM fight_players WHERE fight_id = ?").use {
            it.setLong(1, fightId)
            it.executeUpdate()
        }
        for ((ord, player) in players.withIndex())
            connection.prepareStatement("INSERT INTO fight_players (fight_id, account_id, role, left_fight, ord) VALUES (?, ?, ?, ?, ?)").use {
                it.setLong(1, fightId)
                it.setLong(2, player.id)
                it.setString(3, player.role)
                it.setInt(4, if (player.left) 1 else 0)
                it.setInt(5, ord)
                it.executeUpdate()
            }
    }

    private fun pendingJoins(fightId: Long): List<PendingJoin> =
        connection.prepareStatement("SELECT account_id, role, side, unit_ids FROM pending_joins WHERE fight_id = ? ORDER BY rowid").use {
            it.setLong(1, fightId)
            it.executeQuery().use { row ->
                buildList { while (row.next()) add(PendingJoin(row.getLong(1), row.getString(2), row.getInt(3), json.decodeFromString(intList, row.getString(4)))) }
            }
        }

    /**
     * [account]'s own land upload: refused while a fight runs on the land (it is frozen: the fight started from the land
     * as stored) or while the taker of its capital chooses, when the land moved on, or when it settles a delivery that
     * is not theirs
     */
    /** My home land's upload; a vassal's [LandUpload.tribute] becomes a delivery for their master with the stored turn */
    fun putLand(account: Account, upload: LandUpload, now: Long): FightAnswer<Land> = store.transaction {
        val master = vassals.masterOf(account.id)
        when {
            upload.tribute < 0 -> return@transaction FightAnswer.Refused(400, "A tribute cannot be negative")
            upload.tribute > 0 && master == null -> return@transaction FightAnswer.Refused(400, "You have no master")
            upload.tribute > 0 && upload.tributeResult == null -> return@transaction FightAnswer.Refused(400, "A tribute needs its delivery")
        }
        val written = writeLand(account.id, upload, now, "Your land")
        if (written is FightAnswer.Done) {
            if (upload.tribute > 0) store.addDelivery(master!!, 0, upload.tributeResult!!)
            if (upload.era >= 0) store.setEra(account.id, upload.era)
            if (upload.campsLeft >= 0 && upload.barbarianUnits >= 0) store.setBarbarians(account.id, upload.campsLeft, upload.barbarianUnits)
        }
        written
    }

    /** A taken land's upload by its holder, with the same checks as their own land's */
    fun putHeldLand(account: Account, landId: Long, upload: LandUpload, now: Long): FightAnswer<Land> = store.transaction {
        if (vassals.holderOf(landId) != account.id) return@transaction FightAnswer.Refused(403, "It is not your land")
        if (upload.tribute != 0) return@transaction FightAnswer.Refused(400, "A taken land pays no tribute")
        writeLand(landId, upload, now, "That land")
    }

    private fun writeLand(landId: Long, upload: LandUpload, now: Long, theLand: String): FightAnswer<Land> {
        if (runningFightOn(landId) != null) return FightAnswer.Refused(423, "$theLand is under attack")
        vassals.waitingFor(landId, now)?.let { return FightAnswer.Refused(423, "Waiting for ${nameOf(it.takerId)} to choose") }
        val current = store.land(landId)
        if ((current?.version ?: 0) != upload.basedOn) return FightAnswer.Refused(409, "$theLand changed, reload it")
        val mine = current?.deliveries.orEmpty().map { it.id }
        if (upload.settled.any { it !in mine }) return FightAnswer.Refused(400, "No such delivery for you")
        store.writeLand(landId, upload.save, upload.basedOn + 1)
        store.settle(landId, upload.settled)
        return FightAnswer.Done(store.land(landId)!!)
    }

    private fun nameOf(accountId: Long) = store.player(accountId)?.username ?: "?"

    private fun runningFightOn(defenderId: Long): Long? =
        connection.prepareStatement("SELECT id FROM fights WHERE defender_id = ? AND state = 'Running'").use {
            it.setLong(1, defenderId)
            it.executeQuery().use { row -> if (row.next()) row.getLong(1) else null }
        }

    private fun isSide(side: Int) = side in 2..12 && side % 2 == 0

    /** A refusal when the units cannot be sent: none chosen, some already away, or the sender's own land under attack */
    private fun unitProblem(accountId: Long, unitIds: List<Int>): FightAnswer.Refused? = when {
        unitIds.isEmpty() -> FightAnswer.Refused(400, "Choose at least one unit")
        runningFightOn(accountId) != null -> FightAnswer.Refused(409, "Your land is under attack: its units stay home")
        unitIds.any { it in store.awayUnits(accountId) || it in waitingToJoin(accountId) } ->
            FightAnswer.Refused(409, "Some of these units are already in a fight")
        else -> null
    }

    /**
     * [accountId]'s land is attacked: their units stay home to defend it, so their joins not applied yet are dropped.
     * Those fights move on a version, so a turn played before (which may apply such a join) is refused and reloaded.
     */
    private fun cancelJoins(accountId: Long) {
        val fights = connection.prepareStatement("SELECT fight_id FROM pending_joins WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> buildList { while (row.next()) add(row.getLong(1)) } }
        }
        connection.prepareStatement("DELETE FROM pending_joins WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeUpdate()
        }
        for (fightId in fights)
            connection.prepareStatement("UPDATE fights SET version = version + 1 WHERE id = ?").use {
                it.setLong(1, fightId)
                it.executeUpdate()
            }
    }

    /** Units of [accountId] in joins not applied yet */
    private fun waitingToJoin(accountId: Long): Set<Int> =
        connection.prepareStatement("SELECT unit_ids FROM pending_joins WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> buildSet { while (row.next()) addAll(json.decodeFromString(intList, row.getString(1))) } }
        }

    private fun markAway(accountId: Long, unitIds: List<Int>, fightId: Long) {
        for (unit in unitIds.distinct())
            connection.prepareStatement("INSERT INTO away_units (account_id, unit_id, fight_id) VALUES (?, ?, ?)").use {
                it.setLong(1, accountId)
                it.setInt(2, unit)
                it.setLong(3, fightId)
                it.executeUpdate()
            }
    }

    private fun touching(a: Player, b: Player) = world.distance(Slot(a.x, a.y), Slot(b.x, b.y)) == 1

    /** [me]'s home touches [defender], or a land [me] took does (its army attacks from that side, owner 2026-12-15) */
    private fun reaches(me: Player, defender: Player) = touching(me, defender) ||
        vassals.heldLandIds(me.id).any { id -> id != defender.id && store.player(id)?.let { touching(it, defender) } == true }

    private fun dateOf(millis: Long) = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(millis))

    companion object {
        /** Players besides the land's owner: a hex has six neighbours */
        const val maxPlayers = 6
        private val intList = ListSerializer(Int.serializer())
    }
}
