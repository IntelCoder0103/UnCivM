package com.unciv.app.server.online

/**
 * Masters, vassals and taken lands in the online store's database. When a fight ends with the defender's capital taken,
 * the taker chooses: Vassal (a tie), or Deport or Merge (the loser restarts on a new hex, and the taker holds the old
 * land as a land account's land). A choice not made by its deadline is Vassal, settled lazily on the next call.
 * The server reads no save: the taker's app builds the taken land and the restart land.
 */
class OnlineVassalStore(private val store: OnlineStore, private val world: OnlineWorld, private val clocks: OnlineClockStore) {
    private val connection get() = store.connection

    init {
        connection.createStatement().use {
            // ties and held_lands are made by OnlineStore, whose player list reads them
            it.executeUpdate("CREATE TABLE IF NOT EXISTS choices (fight_id INTEGER PRIMARY KEY, taker_id INTEGER NOT NULL, " +
                "loser_id INTEGER NOT NULL, deadline INTEGER NOT NULL, made TEXT, land_id INTEGER)")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS permissions (id INTEGER PRIMARY KEY, vassal_id INTEGER NOT NULL, " +
                "target_id INTEGER NOT NULL, state TEXT NOT NULL)")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS supports (fight_id INTEGER NOT NULL, master_id INTEGER NOT NULL, " +
                "vassal_id INTEGER NOT NULL, defender_id INTEGER NOT NULL, deadline INTEGER NOT NULL, state TEXT NOT NULL, " +
                "PRIMARY KEY(fight_id, vassal_id))")
        }
    }

    /** A choice with the land account reserved for it ([landId]) and what was chosen ([made], null while it waits) */
    private class Row(val choice: Choice, val landId: Long?, val made: String?)

    fun ties(accountId: Long, now: Long): Ties = store.transaction {
        settleLate(now)
        clocks.grantFreeItems(now)
        tiesOf(accountId)
    }

    /** [ties] inside a caller's transaction */
    internal fun tiesNow(accountId: Long): Ties = tiesOf(accountId)

    private fun tiesOf(accountId: Long): Ties {
        val tie = tieOf(accountId)
        return Ties(
            choicesToMake = rows("taker_id = ? AND made IS NULL", accountId).map { it.choice },
            waitingFor = rows("loser_id = ? AND made IS NULL", accountId).firstOrNull()?.choice,
            masterId = tie?.first ?: 0, lockUntil = tie?.second ?: 0,
            vassals = longs("SELECT vassal_id FROM ties WHERE master_id = ? ORDER BY vassal_id", accountId),
            held = held(accountId),
            requests = permissions("vassal_id IN (SELECT vassal_id FROM ties WHERE master_id = ?) AND state = 'Waiting'", accountId),
            myRequests = permissions("vassal_id = ?", accountId),
            decided = rows("loser_id = ? AND made IS NOT NULL", accountId).map { Decided(it.choice, it.made!!) },
            tribute = connection.prepareStatement("SELECT vassal_id, tribute FROM ties WHERE master_id = ? ORDER BY vassal_id").use {
                it.setLong(1, accountId)
                it.executeQuery().use { row -> buildMap { while (row.next()) put(row.getLong(1), row.getInt(2)) } }
            },
            myTribute = connection.prepareStatement("SELECT tribute FROM ties WHERE vassal_id = ?").use {
                it.setLong(1, accountId)
                it.executeQuery().use { row -> if (row.next()) row.getInt(1) else 0 }
            },
            supportAsked = supports("vassal_id = ?", accountId),
            supportAsking = supports("master_id = ?", accountId))
    }

    /** The master sets [vassalId]'s tribute, in percent of their gold income, up to the admin's maximum */
    fun setTribute(account: Account, vassalId: Long, percent: Int): FightAnswer<Ties> = store.transaction {
        if (!isMasterOf(account.id, vassalId)) return@transaction FightAnswer.Refused(403, "It is not your vassal")
        val most = store.settings().maxTributePercent
        if (percent !in 0..most) return@transaction FightAnswer.Refused(400, "Tribute: 0 to $most%")
        update("UPDATE ties SET tribute = ? WHERE vassal_id = ?", percent, vassalId)
        FightAnswer.Done(tiesOf(account.id))
    }

    /** A tech for my vassal or taken land: the gems go and the delivery is added together */
    fun giveTech(account: Account, gift: TechGift, now: Long): FightAnswer<MyCalendar> = store.transaction {
        if (!isMasterOf(account.id, gift.receiverId) && holderOf(gift.receiverId) != account.id)
            return@transaction FightAnswer.Refused(403, "You give techs only to your vassals and taken lands")
        val cost = store.settings().techGemCost
        if (!clocks.spendGems(account.id, cost)) return@transaction FightAnswer.Refused(409, "You need [$cost] gems")
        store.addDelivery(gift.receiverId, 0, gift.result)
        FightAnswer.Done(clocks.calendarNow(account.id, now)!!)
    }

    /** Support requests in running fights, by [where] on the supports table */
    private fun supports(where: String, accountId: Long): List<SupportRequest> =
        connection.prepareStatement("SELECT s.fight_id, s.master_id, s.vassal_id, s.defender_id, s.deadline, s.state FROM supports s " +
            "JOIN fights f ON f.id = s.fight_id WHERE f.state = 'Running' AND s.$where ORDER BY s.fight_id, s.vassal_id").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> buildList {
                while (row.next()) add(SupportRequest(row.getLong(1), row.getLong(2), row.getLong(3), row.getLong(4), row.getLong(5), row.getString(6)))
            } }
        }

    /** The support asked of [vassalId] in fight [fightId], if any (inside a caller's transaction) */
    internal fun support(fightId: Long, vassalId: Long): SupportRequest? =
        supports("vassal_id = ?", vassalId).firstOrNull { it.fightId == fightId }

    internal fun addSupport(request: SupportRequest) = update("INSERT INTO supports (fight_id, master_id, vassal_id, defender_id, " +
        "deadline, state) VALUES (?, ?, ?, ?, ?, ?)", request.fightId, request.masterId, request.vassalId, request.defenderId,
        request.deadline, request.state)

    internal fun setSupportState(fightId: Long, vassalId: Long, state: String) =
        update("UPDATE supports SET state = ? WHERE fight_id = ? AND vassal_id = ?", state, fightId, vassalId)

    /**
     * Support of [vassalId] ends (a revolt, or a capital falling): requests still waiting are dropped, and so are sent
     * units not in the fight yet (their join waits): those fights move on a version, as when a join is cancelled
     */
    private fun dropSupport(vassalId: Long) {
        for (request in supports("vassal_id = ?", vassalId).filter { it.state != "Dropped" }) {
            val waitingJoin = connection.prepareStatement("SELECT 1 FROM pending_joins WHERE fight_id = ? AND account_id = ?").use {
                it.setLong(1, request.fightId)
                it.setLong(2, vassalId)
                it.executeQuery().use { row -> row.next() }
            }
            if (request.state == "Sent" && !waitingJoin) continue
            if (waitingJoin) {
                update("DELETE FROM pending_joins WHERE fight_id = ? AND account_id = ?", request.fightId, vassalId)
                update("UPDATE fights SET version = version + 1 WHERE id = ?", request.fightId)
            }
            setSupportState(request.fightId, vassalId, "Dropped")
        }
    }

    /** [vassalId]'s waiting joins were cancelled (their land is attacked): their sent support is dropped */
    internal fun supportCancelled(vassalId: Long) {
        for (request in supports("vassal_id = ?", vassalId).filter { it.state == "Sent" }) {
            val inFight = connection.prepareStatement("SELECT 1 FROM fight_players WHERE fight_id = ? AND account_id = ?").use {
                it.setLong(1, request.fightId)
                it.setLong(2, vassalId)
                it.executeQuery().use { row -> row.next() }
            }
            if (!inFight) setSupportState(request.fightId, vassalId, "Dropped")
        }
    }

    /** [accountId]'s master, if they are a vassal (inside a caller's transaction) */
    internal fun masterOf(accountId: Long): Long? = tieOf(accountId)?.first

    /**
     * [takerId] took [loserId]'s capital in fight [fightId] (inside the fight's transaction): the loser's own tie ends,
     * their vassals are free, and the taker has a choice to make
     */
    internal fun capitalTaken(fightId: Long, takerId: Long, loserId: Long, now: Long) {
        update("DELETE FROM permissions WHERE state IN ('Waiting', 'Approved') AND " +
            "(vassal_id = ? OR vassal_id IN (SELECT vassal_id FROM ties WHERE master_id = ?))", loserId, loserId)
        dropSupport(loserId)
        for (vassal in longs("SELECT vassal_id FROM ties WHERE master_id = ?", loserId)) dropSupport(vassal)
        update("DELETE FROM ties WHERE vassal_id = ? OR master_id = ?", loserId, loserId)
        // a taker who falls before choosing loses the choice: their losers are free
        update("UPDATE choices SET made = 'Freed' WHERE taker_id = ? AND made IS NULL", loserId)
        update("INSERT INTO choices (fight_id, taker_id, loser_id, deadline) VALUES (?, ?, ?, ?)",
            fightId, takerId, loserId, now + store.settings().choiceMinutes * 60_000L)
    }

    /** The choice [loserId]'s land waits for, if any (inside a caller's transaction) */
    internal fun waitingFor(loserId: Long, now: Long): Choice? {
        settleLate(now)
        return rows("loser_id = ? AND made IS NULL", loserId).firstOrNull()?.choice
    }

    /** Who holds taken land [landId], or null when it is not one */
    internal fun holderOf(landId: Long): Long? =
        longs("SELECT holder_id FROM held_lands WHERE land_id = ?", landId).firstOrNull()

    /** The land account a Deport or Merge of a player makes; asking again gives the same one */
    fun reserve(account: Account, fightId: Long, now: Long): FightAnswer<Reserved> = store.transaction {
        settleLate(now)
        val row = when (val open = open(account, fightId)) {
            is FightAnswer.Refused -> return@transaction open
            is FightAnswer.Done -> open.value
        }
        if (row.choice.takenLand) return@transaction FightAnswer.Refused(400, "A taken land keeps its account")
        val landId = row.landId ?: store.createLandAccount("Land of ${store.player(row.choice.loserId)!!.username}").also {
            update("UPDATE choices SET land_id = ? WHERE fight_id = ?", it, fightId)
        }
        FightAnswer.Done(Reserved(landId))
    }

    fun choose(account: Account, fightId: Long, made: ChoiceMade, now: Long): FightAnswer<Ties> = store.transaction {
        settleLate(now)
        val row = when (val open = open(account, fightId)) {
            is FightAnswer.Refused -> return@transaction open
            is FightAnswer.Done -> open.value
        }
        val choice = row.choice
        when (made.choice) {
            "Vassal" -> {
                if (choice.takenLand) return@transaction FightAnswer.Refused(400, "A taken land cannot be a vassal")
                makeVassal(choice, now)
            }
            "Deport", "Merge" -> {
                val merge = made.choice == "Merge"
                val takenSave = made.takenSave ?: return@transaction FightAnswer.Refused(400, "Send the taken land")
                val version = store.land(choice.loserId)?.version ?: 0
                if (choice.takenLand) {
                    if (made.basedOn != version) return@transaction FightAnswer.Refused(409, "The land changed, reload it")
                    store.writeLand(choice.loserId, takenSave, version + 1)
                    hold(choice, merge)
                } else {
                    val restartSave = made.restartSave ?: return@transaction FightAnswer.Refused(400, "Send the new land")
                    if (made.landId == null || made.landId != row.landId)
                        return@transaction FightAnswer.Refused(400, "Reserve the taken land first")
                    if (made.basedOn != version) return@transaction FightAnswer.Refused(409, "The land changed, reload it")
                    deport(choice, made.landId, takenSave, restartSave, version, merge, now)?.let { return@transaction it }
                }
            }
            else -> return@transaction FightAnswer.Refused(400, "Choose Vassal, Deport or Merge")
        }
        FightAnswer.Done(tiesOf(account.id))
    }

    /** The holder switches the computer controller of taken land [landId] on or off */
    fun setController(account: Account, landId: Long, on: Boolean): FightAnswer<Ties> = store.transaction {
        if (holderOf(landId) != account.id) return@transaction FightAnswer.Refused(403, "It is not your land")
        update("UPDATE held_lands SET controller = ? WHERE land_id = ?", if (on) 1 else 0, landId)
        FightAnswer.Done(tiesOf(account.id))
    }

    /** A vassal asks their master to attack [targetId] */
    fun ask(account: Account, targetId: Long): FightAnswer<Ties> = store.transaction {
        val master = tieOf(account.id)?.first ?: return@transaction FightAnswer.Refused(403, "Only a vassal asks to attack")
        store.player(targetId) ?: return@transaction FightAnswer.Refused(404, "Unknown player")
        if (targetId == master || targetId == account.id) return@transaction FightAnswer.Refused(400, "Ask to attack someone else")
        if (permissions("vassal_id = ? AND state IN ('Waiting', 'Approved')", account.id).any { it.targetId == targetId })
            return@transaction FightAnswer.Refused(409, "You asked already")
        update("INSERT INTO permissions (vassal_id, target_id, state) VALUES (?, ?, 'Waiting')", account.id, targetId)
        FightAnswer.Done(tiesOf(account.id))
    }

    /** The master approves or denies a waiting request of their vassal */
    fun decide(account: Account, permissionId: Long, approve: Boolean): FightAnswer<Ties> = store.transaction {
        val permission = permissionsWhere("id = ?", permissionId).firstOrNull()
            ?: return@transaction FightAnswer.Refused(404, "No such request")
        if (tieOf(permission.vassalId)?.first != account.id) return@transaction FightAnswer.Refused(403, "It is not your vassal")
        if (permission.state != "Waiting") return@transaction FightAnswer.Refused(409, "Already answered: ${permission.state}")
        update("UPDATE permissions SET state = ? WHERE id = ?", if (approve) "Approved" else "Denied", permissionId)
        FightAnswer.Done(tiesOf(account.id))
    }

    /** A vassal frees themselves, once the lock time is over */
    fun revolt(account: Account, now: Long): FightAnswer<Ties> = store.transaction {
        val (_, lockUntil) = tieOf(account.id) ?: return@transaction FightAnswer.Refused(409, "You have no master")
        if (now < lockUntil) return@transaction FightAnswer.Refused(409, "You can revolt from ${dateOf(lockUntil)}")
        dropSupport(account.id)
        update("DELETE FROM ties WHERE vassal_id = ?", account.id)
        update("DELETE FROM permissions WHERE vassal_id = ? AND state IN ('Waiting', 'Approved')", account.id)
        FightAnswer.Done(tiesOf(account.id))
    }

    /**
     * Why [attacker] may not fight [defenderId] in [role] (Attacker or Helper; starting a fight is Attacker), inside the
     * fight call's transaction: a master never attacks their own vassal or taken land, and a vassal attacks only with
     * an approved request and never helps. Call [usePermission] once the fight call cannot be refused any more.
     */
    internal fun fightProblem(attacker: Player, defenderId: Long, role: String): FightAnswer.Refused? {
        if (role == "Attacker" && tieOf(defenderId)?.first == attacker.id)
            return FightAnswer.Refused(403, "You do not attack your own vassal")
        if (role == "Attacker" && holderOf(defenderId) == attacker.id) return FightAnswer.Refused(403, "It is your own land")
        val master = tieOf(attacker.id)?.first ?: return null
        if (role == "Helper") return FightAnswer.Refused(403, "A vassal does not join other fights")
        if (approved(attacker.id, defenderId) == null)
            return FightAnswer.Refused(403, "Ask ${store.player(master)?.username ?: "your master"} first")
        return null
    }

    /** A vassal's approved request to attack [defenderId] is used up (nothing for anyone else) */
    internal fun usePermission(attackerId: Long, defenderId: Long) {
        approved(attackerId, defenderId)?.let { update("UPDATE permissions SET state = 'Used' WHERE id = ?", it) }
    }

    /** Whether [helperId] is the master of [defenderId]: they help from afar */
    internal fun isMasterOf(helperId: Long, defenderId: Long) = tieOf(defenderId)?.first == helperId

    private fun approved(vassalId: Long, targetId: Long): Long? =
        permissionsWhere("vassal_id = ? AND state = 'Approved'", vassalId).firstOrNull { it.targetId == targetId }?.id

    /** [account]'s choice [fightId] while it waits, or why it cannot be made */
    private fun open(account: Account, fightId: Long): FightAnswer<Row> {
        val row = rows("fight_id = ?", fightId).firstOrNull() ?: return FightAnswer.Refused(404, "No such choice")
        if (row.choice.takerId != account.id) return FightAnswer.Refused(403, "It is not your choice")
        if (row.made != null) return FightAnswer.Refused(409, "Already chosen: ${row.made}")
        return FightAnswer.Done(row)
    }

    /** Choices whose deadline passed: a player becomes a vassal; a taken land goes to the taker as it stands, controlled */
    private fun settleLate(now: Long) {
        for (row in rows("made IS NULL AND deadline <= ?", now))
            if (row.choice.takenLand) hold(row.choice, merge = true) else makeVassal(row.choice, row.choice.deadline)
    }

    private fun makeVassal(choice: Choice, since: Long) {
        update("INSERT OR REPLACE INTO ties (vassal_id, master_id, since, lock_until) VALUES (?, ?, ?, ?)",
            choice.loserId, choice.takerId, since, since + store.settings().vassalLockMinutes * 60_000L)
        update("UPDATE choices SET made = 'Vassal' WHERE fight_id = ?", choice.fightId)
    }

    /** The taker holds the taken land that lost: its old holder loses it */
    private fun hold(choice: Choice, merge: Boolean) {
        update("INSERT OR REPLACE INTO held_lands (land_id, holder_id, controller) VALUES (?, ?, ?)",
            choice.loserId, choice.takerId, if (merge) 1 else 0)
        update("UPDATE choices SET made = ? WHERE fight_id = ?", if (merge) "Merge" else "Deport", choice.fightId)
    }

    /**
     * The loser's old land becomes land account [landId]'s on the old hex, held by the taker; the loser gets a free hex,
     * a new immune period and [restartSave], and keeps their calendar. Their units away and waiting joins are forgotten:
     * the new land's unit IDs start again.
     */
    private fun deport(choice: Choice, landId: Long, takenSave: String, restartSave: String, version: Int, merge: Boolean,
                       now: Long): FightAnswer.Refused? {
        val loser = store.player(choice.loserId)!!
        val taker = store.player(choice.takerId)!!
        val slot = world.nextSlot(store.players().map { Slot(it.x, it.y) }.toSet())
            ?: return FightAnswer.Refused(503, "The world is full")
        // made now, counting from the old start, before the start moves
        clocks.ensureClock(loser.id)
        // the restart land has its own barbarians to clear; the taken land is clear (its holder fights for it)
        update("UPDATE countries SET x = ?, y = ?, chosen_at = ?, immune_ended = 0, cleared = 0, camps_left = -1, barbarian_units = -1 " +
            "WHERE account_id = ?", slot.x, slot.y, now, loser.id)
        update("INSERT INTO countries (account_id, nation, x, y, chosen_at, immune_ended, cleared) VALUES (?, ?, ?, ?, ?, 1, 1)",
            landId, taker.nation, loser.x, loser.y, now)
        store.writeLand(landId, takenSave, 1)
        store.writeLand(loser.id, restartSave, version + 1)
        update("DELETE FROM away_units WHERE account_id = ?", loser.id)
        // their fights move on a version, so a turn played before (which may apply the join) is reloaded
        update("UPDATE fights SET version = version + 1 WHERE id IN (SELECT fight_id FROM pending_joins WHERE account_id = ?)", loser.id)
        update("DELETE FROM pending_joins WHERE account_id = ?", loser.id)
        update("DELETE FROM permissions WHERE vassal_id = ? AND state IN ('Waiting', 'Approved')", loser.id)
        update("INSERT OR REPLACE INTO held_lands (land_id, holder_id, controller) VALUES (?, ?, ?)", landId, taker.id, if (merge) 1 else 0)
        update("UPDATE choices SET made = ? WHERE fight_id = ?", if (merge) "Merge" else "Deport", choice.fightId)
        return null
    }

    private fun rows(where: String, vararg args: Any): List<Row> {
        val found = connection.prepareStatement("SELECT fight_id, taker_id, loser_id, deadline, land_id, made FROM choices " +
            "WHERE $where ORDER BY fight_id").use {
            bind(it, args)
            it.executeQuery().use { row ->
                buildList {
                    while (row.next()) add(Triple(
                        Choice(row.getLong(1), row.getLong(2), row.getLong(3), row.getLong(4)),
                        row.getLong(5).takeIf { !row.wasNull() }, row.getString(6)))
                }
            }
        }
        return found.map { (choice, landId, made) -> Row(choice.copy(takenLand = store.isLandAccount(choice.loserId)), landId, made) }
    }

    /** [accountId]'s master and the end of the lock, if they are a vassal */
    private fun tieOf(accountId: Long): Pair<Long, Long>? =
        connection.prepareStatement("SELECT master_id, lock_until FROM ties WHERE vassal_id = ?").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> if (row.next()) row.getLong(1) to row.getLong(2) else null }
        }

    /** The IDs of the lands [holderId] took */
    fun heldLandIds(holderId: Long): List<Long> = held(holderId).map { it.id }

    private fun held(holderId: Long): List<HeldLand> =
        connection.prepareStatement("SELECT land_id, controller FROM held_lands WHERE holder_id = ? ORDER BY land_id").use {
            it.setLong(1, holderId)
            it.executeQuery().use { row -> buildList { while (row.next()) add(HeldLand(row.getLong(1), row.getInt(2) != 0)) } }
        }

    private fun permissions(where: String, accountId: Long): List<Permission> = permissionsWhere(where, accountId)

    private fun permissionsWhere(where: String, arg: Long): List<Permission> =
        connection.prepareStatement("SELECT id, vassal_id, target_id, state FROM permissions WHERE $where ORDER BY id").use {
            it.setLong(1, arg)
            it.executeQuery().use { row ->
                buildList { while (row.next()) add(Permission(row.getLong(1), row.getLong(2), row.getLong(3), row.getString(4))) }
            }
        }

    private fun longs(sql: String, vararg args: Any): List<Long> = connection.prepareStatement(sql).use {
        bind(it, args)
        it.executeQuery().use { row -> buildList { while (row.next()) add(row.getLong(1)) } }
    }

    private fun update(sql: String, vararg args: Any) = connection.prepareStatement(sql).use {
        bind(it, args)
        it.executeUpdate()
    }

    private fun dateOf(millis: Long) = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
        .withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.ofEpochMilli(millis))

    private fun bind(statement: java.sql.PreparedStatement, args: Array<out Any>) {
        for ((i, arg) in args.withIndex()) when (arg) {
            is Long -> statement.setLong(i + 1, arg)
            is Int -> statement.setInt(i + 1, arg)
            is String -> statement.setString(i + 1, arg)
            else -> error("Unknown argument $arg")
        }
    }
}
