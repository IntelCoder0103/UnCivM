package com.unciv.app.server.online

import kotlin.math.floor

/**
 * Players' calendars and time items, in the online store's database. A clock is the year reached at a time, the end of
 * a running accelerator, and the stock of each item; the year now is worked out from it ([OnlineCalendar]). A clock is
 * made the first time it is needed, counting from when the player chose their country.
 */
class OnlineClockStore(private val store: OnlineStore) {
    private val connection get() = store.connection

    init {
        connection.createStatement().use {
            it.executeUpdate("CREATE TABLE IF NOT EXISTS clocks (account_id INTEGER PRIMARY KEY REFERENCES accounts(id), " +
                "year REAL NOT NULL, at INTEGER NOT NULL, accelerator_until INTEGER NOT NULL DEFAULT 0, " +
                "machines INTEGER NOT NULL DEFAULT 0, accelerators INTEGER NOT NULL DEFAULT 0)")
            // gems pay for techs given to vassals and taken lands; written only by gifts and spends, never by write()
            runCatching { it.executeUpdate("ALTER TABLE clocks ADD COLUMN gems INTEGER NOT NULL DEFAULT 0") }
            // a vassal's items from their master's lead; written only by grants and uses, never by write()
            runCatching { it.executeUpdate("ALTER TABLE clocks ADD COLUMN free_machines INTEGER NOT NULL DEFAULT 0") }
            runCatching { it.executeUpdate("ALTER TABLE clocks ADD COLUMN free_accelerators INTEGER NOT NULL DEFAULT 0") }
            // research accelerators (research in real time): written only by gifts and uses, never by write()
            runCatching { it.executeUpdate("ALTER TABLE clocks ADD COLUMN research_accelerators INTEGER NOT NULL DEFAULT 0") }
            runCatching { it.executeUpdate("ALTER TABLE clocks ADD COLUMN research_accelerator_until INTEGER NOT NULL DEFAULT 0") }
            // when the running research accelerator started: the app never speeds up research before it
            runCatching { it.executeUpdate("ALTER TABLE clocks ADD COLUMN research_accelerator_from INTEGER NOT NULL DEFAULT 0") }
        }
    }

    private class Clock(val year: Double, val at: Long, val acceleratorUntil: Long, val machines: Int, val accelerators: Int)

    /** The calendar of [accountId], or null before they chose a country */
    fun calendar(accountId: Long, now: Long): MyCalendar? = store.transaction {
        grantFreeItems(now)
        calendarNow(accountId, now)
    }

    /** [calendar] inside a caller's transaction */
    internal fun calendarNow(accountId: Long, now: Long): MyCalendar? = clock(accountId)?.let { calendarOf(accountId, it, now, store.settings()) }

    /** Takes [gems] from [accountId]'s stock (inside a caller's transaction); false, taking nothing, when they have fewer */
    internal fun spendGems(accountId: Long, gems: Int): Boolean {
        clock(accountId) ?: return false
        if (gemsOf(accountId) < gems) return false
        addGems(accountId, -gems)
        return true
    }

    /** A free machine (see [grantFreeItems]) goes first while I am behind my master, and stops at their year */
    fun useMachine(accountId: Long, now: Long): FightAnswer<MyCalendar> = use(accountId, now, "You have no time machines", machine = true) { clock, year, settings, masterYear ->
        val stop = minOf(masterYear ?: Double.MAX_VALUE, OnlineCalendar.end(settings).toDouble())
        Clock(minOf(year + settings.machineYears, stop), now, clock.acceleratorUntil,
            clock.machines - (if (masterYear == null) 1 else 0), clock.accelerators)
    }

    /** A second accelerator while one runs makes it last longer; a free one ends when I reach my master's year */
    fun useAccelerator(accountId: Long, now: Long): FightAnswer<MyCalendar> = use(accountId, now, "You have no accelerators", machine = false) { clock, year, settings, masterYear ->
        val until = maxOf(now, clock.acceleratorUntil) + settings.acceleratorHours * 3_600_000L
        val stop = masterYear?.let { OnlineCalendar.whenReaches(floor(it + epsilon).toInt(), year, now, until, settings) } ?: Long.MAX_VALUE
        // the free one's stop never cuts short a paid accelerator that is still running
        Clock(year, now, maxOf(clock.acceleratorUntil, minOf(until, stop)), clock.machines, clock.accelerators - (if (masterYear == null) 1 else 0))
    }

    /**
     * A research accelerator: research runs faster until the returned calendar's researchAcceleratorUntil; a second one
     * while one runs makes it last longer. Only the app counts research; the server keeps the stock and the window.
     */
    fun useResearchAccelerator(accountId: Long, now: Long): FightAnswer<MyCalendar> = store.transaction {
        clock(accountId) ?: return@transaction FightAnswer.Refused(409, "Choose a country first")
        val (stock, until, from) = researchOf(accountId)
        if (stock <= 0) return@transaction FightAnswer.Refused(409, "You have no research accelerators")
        if (underAttack(accountId)) return@transaction FightAnswer.Refused(423, "Not while your land is under attack")
        // a running one is extended and keeps its start; a new one starts now
        setResearch(accountId, stock - 1, maxOf(now, until) + store.settings().researchAcceleratorHours * 3_600_000L,
            if (until > now) from else now)
        FightAnswer.Done(calendarNow(accountId, now)!!)
    }

    /** Research accelerators in stock, and the running one's end and start */
    private fun researchOf(accountId: Long): Triple<Int, Long, Long> =
        connection.prepareStatement("SELECT research_accelerators, research_accelerator_until, research_accelerator_from FROM clocks WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> if (row.next()) Triple(row.getInt(1), row.getLong(2), row.getLong(3)) else Triple(0, 0L, 0L) }
        }

    private fun setResearch(accountId: Long, stock: Int, until: Long, from: Long) {
        connection.prepareStatement("UPDATE clocks SET research_accelerators = ?, research_accelerator_until = ?, research_accelerator_from = ? WHERE account_id = ?").use {
            it.setInt(1, stock)
            it.setLong(2, until)
            it.setLong(3, from)
            it.setLong(4, accountId)
            it.executeUpdate()
        }
    }

    /**
     * Uses a time [machine] or an accelerator: a free one while I am behind my master, or with no master any more (then
     * it works as an ordinary item), otherwise an ordinary one. [used] gets the master's year when the item is free and
     * capped by it, else null.
     */
    private fun use(accountId: Long, now: Long, noneLeft: String, machine: Boolean,
                    used: (Clock, Double, WorldSettings, Double?) -> Clock): FightAnswer<MyCalendar> = store.transaction {
        grantFreeItems(now)
        val clock = clock(accountId) ?: return@transaction FightAnswer.Refused(409, "Choose a country first")
        val settings = store.settings()
        val year = yearOf(clock, now, settings)
        val masterYear = masterOf(accountId)?.let { master -> clock(master)?.let { yearOf(it, now, settings) } }
        val (freeMachines, freeAccelerators) = freeOf(accountId)
        val free = (if (machine) freeMachines else freeAccelerators) > 0 && (masterYear == null || masterYear > year + epsilon)
        if (!free && (if (machine) clock.machines else clock.accelerators) <= 0) return@transaction FightAnswer.Refused(409, noneLeft)
        if (underAttack(accountId)) return@transaction FightAnswer.Refused(423, "Not while your land is under attack")
        val end = OnlineCalendar.end(settings)
        if (year >= end - epsilon) return@transaction FightAnswer.Refused(409, "Your calendar has reached $end")
        val after = if (free && masterYear != null) used(clock, year, settings, masterYear)
            else used(clock, year, settings, null).let { if (free) Clock(it.year, it.at, it.acceleratorUntil, clock.machines, clock.accelerators) else it }
        write(accountId, after)
        if (free) addFree(accountId, if (machine) -1 else 0, if (machine) 0 else -1)
        FightAnswer.Done(calendarOf(accountId, after, now, settings))
    }

    /**
     * Gives each vassal their free items for every server day since their last (at most a week at once): while their
     * calendar is behind their master's, a time machine if the gap is at least a machine's years, otherwise an
     * accelerator; a second one the same way if the master's gate era is also later. Inside a caller's transaction.
     */
    internal fun grantFreeItems(now: Long) {
        val settings = store.settings()
        val day = settings.dayMinutes * 60_000L
        val ties = connection.prepareStatement("SELECT t.vassal_id, t.master_id, t.since, t.last_free_at, cv.era, cm.era FROM ties t " +
            "JOIN countries cv ON cv.account_id = t.vassal_id JOIN countries cm ON cm.account_id = t.master_id").use {
            it.executeQuery().use { row -> buildList {
                while (row.next()) add(FreeTie(row.getLong(1), row.getLong(2), maxOf(row.getLong(3), row.getLong(4)), row.getInt(5), row.getInt(6)))
            } }
        }
        for (tie in ties) {
            val days = (now - tie.from) / day
            if (days <= 0) continue
            connection.prepareStatement("UPDATE ties SET last_free_at = ? WHERE vassal_id = ?").use {
                it.setLong(1, tie.from + days * day)
                it.setLong(2, tie.vassalId)
                it.executeUpdate()
            }
            if (!settings.freeItems) continue
            val gap = yearOf(clock(tie.masterId)!!, now, settings) - yearOf(clock(tie.vassalId)!!, now, settings)
            if (gap <= epsilon) continue
            val items = if (tie.masterEra > tie.vassalEra && tie.vassalEra >= 0) 2 else 1
            val times = (items * minOf(days, maxFreeDays)).toInt()
            if (gap >= settings.machineYears) addFree(tie.vassalId, times, 0) else addFree(tie.vassalId, 0, times)
        }
    }

    private class FreeTie(val vassalId: Long, val masterId: Long, val from: Long, val vassalEra: Int, val masterEra: Int)

    private fun masterOf(accountId: Long): Long? = connection.prepareStatement("SELECT master_id FROM ties WHERE vassal_id = ?").use {
        it.setLong(1, accountId)
        it.executeQuery().use { row -> if (row.next()) row.getLong(1) else null }
    }

    private fun freeOf(accountId: Long): Pair<Int, Int> =
        connection.prepareStatement("SELECT free_machines, free_accelerators FROM clocks WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> if (row.next()) row.getInt(1) to row.getInt(2) else 0 to 0 }
        }

    private fun addFree(accountId: Long, machines: Int, accelerators: Int) {
        connection.prepareStatement("UPDATE clocks SET free_machines = free_machines + ?, free_accelerators = free_accelerators + ? " +
            "WHERE account_id = ?").use {
            it.setInt(1, machines)
            it.setInt(2, accelerators)
            it.setLong(3, accountId)
            it.executeUpdate()
        }
    }

    /** Gives [gift]; the number of players given to, or null if its player is unknown */
    fun give(gift: Gift): Int? = store.transaction {
        val ids = if (gift.playerId != null) listOf(gift.playerId) else countryIds()
        val clocks = ids.map { id -> id to (clock(id) ?: return@transaction null) }
        for ((id, clock) in clocks) {
            write(id, Clock(clock.year, clock.at, clock.acceleratorUntil, clock.machines + gift.machines, clock.accelerators + gift.accelerators))
            addGems(id, gift.gems)
            if (gift.researchAccelerators != 0) researchOf(id).let { (stock, until, from) -> setResearch(id, stock + gift.researchAccelerators, until, from) }
        }
        clocks.size
    }

    /**
     * Every calendar keeps the year it reached by [old] settings at [now]: call it, in the same transaction, before new
     * settings are saved, so they apply from now on
     */
    internal fun rebaseAll(old: WorldSettings, now: Long) {
        for (id in countryIds()) {
            val clock = clock(id)!!
            write(id, Clock(yearOf(clock, now, old), now, clock.acceleratorUntil, clock.machines, clock.accelerators))
        }
    }

    fun adminPlayers(now: Long): List<AdminPlayer> = store.transaction {
        val settings = store.settings()
        store.players().map { player ->
            val clock = clock(player.id)!!
            AdminPlayer(player.id, player.username, player.nation, shown(yearOf(clock, now, settings)), clock.machines,
                clock.accelerators, clock.acceleratorUntil, player.immuneUntil, inFight(player.id), gemsOf(player.id),
                researchOf(player.id).first, researchOf(player.id).second)
        }
    }

    /**
     * [account] pays the admin's price in gems and their country becomes [nation] (known to the world): both or neither.
     * Not during a fight. Only their own country row changes: lands they took keep their nation. The app converts the
     * land when it next opens it ([Land.nation]).
     */
    fun changeCountry(account: Account, nation: String): FightAnswer<Unit> = store.transaction {
        val player = store.player(account.id) ?: return@transaction FightAnswer.Refused(409, "Choose a country first")
        if (player.nation == nation) return@transaction FightAnswer.Refused(409, "It is your country already")
        if (inFight(account.id)) return@transaction FightAnswer.Refused(409, "Not during a fight")
        ensureClock(account.id)
        val cost = store.settings().countryChangeGems
        if (!spendGems(account.id, cost)) return@transaction FightAnswer.Refused(409, "You need [$cost] gems")
        connection.prepareStatement("UPDATE countries SET nation = ? WHERE account_id = ?").use {
            it.setString(1, nation)
            it.setLong(2, account.id)
            it.executeUpdate()
        }
        FightAnswer.Done(Unit)
    }

    /** The admin sends [accountId] back to a starter land: the app makes one when the server has none. Not during a fight. */
    fun resetLand(accountId: Long): FightAnswer<Unit> = store.transaction {
        val player = store.player(accountId) ?: return@transaction FightAnswer.Refused(404, "Unknown player")
        if (inFight(accountId)) return@transaction FightAnswer.Refused(409, "${player.username} is in a fight")
        for (table in listOf("lands", "away_units", "deliveries"))
            connection.prepareStatement("DELETE FROM $table WHERE account_id = ?").use {
                it.setLong(1, accountId)
                it.executeUpdate()
            }
        FightAnswer.Done(Unit)
    }

    /** Makes [accountId]'s clock now if it is not made yet (inside a caller's transaction), before their start time moves */
    internal fun ensureClock(accountId: Long) {
        clock(accountId)
    }

    private fun calendarOf(accountId: Long, clock: Clock, now: Long, settings: WorldSettings): MyCalendar {
        val year = yearOf(clock, now, settings)
        val eras = settings.eraYears.map { (era, start) ->
            EraOpening(era, start, OnlineCalendar.whenReaches(start, year, now, clock.acceleratorUntil, settings))
        }
        return MyCalendar(shown(year), OnlineCalendar.end(settings), clock.machines, clock.accelerators, clock.acceleratorUntil,
            eras, settings.techEras, settings.machineYears, settings.acceleratorSpeed, settings.acceleratorHours, now, gemsOf(accountId),
            freeOf(accountId).first, freeOf(accountId).second, researchOf(accountId).first, researchOf(accountId).second,
            settings.researchMinutes, settings.researchAcceleratorSpeed, settings.researchAcceleratorHours,
            settings.catchUpMarginMinutes, settings.lastEraDays, researchOf(accountId).third)
    }

    private fun yearOf(clock: Clock, now: Long, settings: WorldSettings) =
        OnlineCalendar.advance(clock.year, clock.at, now, clock.acceleratorUntil, settings)

    /** The whole year a calendar shows; a hair of rounding never shows the year before */
    private fun shown(year: Double) = floor(year + epsilon).toInt()

    private fun clock(accountId: Long): Clock? {
        connection.prepareStatement("SELECT year, at, accelerator_until, machines, accelerators FROM clocks WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row ->
                if (row.next()) return Clock(row.getDouble(1), row.getLong(2), row.getLong(3), row.getInt(4), row.getInt(5))
            }
        }
        val chosenAt = connection.prepareStatement("SELECT chosen_at FROM countries WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> if (row.next()) row.getLong(1) else return null }
        }
        val clock = Clock(OnlineCalendar.start(store.settings()).toDouble(), chosenAt, 0, 0, 0)
        write(accountId, clock)
        return clock
    }

    private fun gemsOf(accountId: Long): Int = connection.prepareStatement("SELECT gems FROM clocks WHERE account_id = ?").use {
        it.setLong(1, accountId)
        it.executeQuery().use { row -> if (row.next()) row.getInt(1) else 0 }
    }

    private fun addGems(accountId: Long, gems: Int) {
        if (gems != 0) connection.prepareStatement("UPDATE clocks SET gems = gems + ? WHERE account_id = ?").use {
            it.setInt(1, gems)
            it.setLong(2, accountId)
            it.executeUpdate()
        }
    }

    /** Writes the clock and stocks, keeping the columns other calls own (gems) */
    private fun write(accountId: Long, clock: Clock) {
        connection.prepareStatement("INSERT INTO clocks (account_id, year, at, accelerator_until, machines, accelerators) " +
            "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(account_id) DO UPDATE SET year = excluded.year, at = excluded.at, " +
            "accelerator_until = excluded.accelerator_until, machines = excluded.machines, accelerators = excluded.accelerators").use {
            it.setLong(1, accountId)
            it.setDouble(2, clock.year)
            it.setLong(3, clock.at)
            it.setLong(4, clock.acceleratorUntil)
            it.setInt(5, clock.machines)
            it.setInt(6, clock.accelerators)
            it.executeUpdate()
        }
    }

    private fun countryIds(): List<Long> = connection.prepareStatement("SELECT account_id FROM countries ORDER BY account_id").use {
        it.executeQuery().use { row -> buildList { while (row.next()) add(row.getLong(1)) } }
    }

    private fun underAttack(accountId: Long): Boolean = exists("SELECT 1 FROM fights WHERE defender_id = ? AND state = 'Running'", accountId)

    /** In a running fight in any role (also after leaving it: its units come home at its end), or waiting to join one */
    private fun inFight(accountId: Long): Boolean = underAttack(accountId) ||
        exists("SELECT 1 FROM fight_players p JOIN fights f ON f.id = p.fight_id WHERE p.account_id = ? AND f.state = 'Running'", accountId) ||
        exists("SELECT 1 FROM pending_joins WHERE account_id = ?", accountId)

    private fun exists(sql: String, accountId: Long): Boolean = connection.prepareStatement(sql).use {
        it.setLong(1, accountId)
        it.executeQuery().use { row -> row.next() }
    }

    private companion object {
        const val epsilon = 1e-6
        /** A vassal's free items after a long absence: at most this many days' worth */
        const val maxFreeDays = 7L
    }
}
