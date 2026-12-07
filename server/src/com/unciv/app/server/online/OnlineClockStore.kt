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
        }
    }

    private class Clock(val year: Double, val at: Long, val acceleratorUntil: Long, val machines: Int, val accelerators: Int)

    /** The calendar of [accountId], or null before they chose a country */
    fun calendar(accountId: Long, now: Long): MyCalendar? = store.transaction {
        clock(accountId)?.let { calendarOf(it, now, store.settings()) }
    }

    fun useMachine(accountId: Long, now: Long): FightAnswer<MyCalendar> = use(accountId, now, "You have no time machines",
        { it.machines }) { clock, year, settings ->
        Clock(minOf(year + settings.machineYears, OnlineCalendar.end(settings).toDouble()), now, clock.acceleratorUntil,
            clock.machines - 1, clock.accelerators)
    }

    /** A second accelerator while one runs makes it last longer */
    fun useAccelerator(accountId: Long, now: Long): FightAnswer<MyCalendar> = use(accountId, now, "You have no accelerators",
        { it.accelerators }) { clock, year, settings ->
        Clock(year, now, maxOf(now, clock.acceleratorUntil) + settings.acceleratorHours * 3_600_000L, clock.machines,
            clock.accelerators - 1)
    }

    private fun use(accountId: Long, now: Long, noneLeft: String, stock: (Clock) -> Int,
                    used: (Clock, Double, WorldSettings) -> Clock): FightAnswer<MyCalendar> = store.transaction {
        val clock = clock(accountId) ?: return@transaction FightAnswer.Refused(409, "Choose a country first")
        val settings = store.settings()
        if (stock(clock) <= 0) return@transaction FightAnswer.Refused(409, noneLeft)
        if (underAttack(accountId)) return@transaction FightAnswer.Refused(423, "Not while your land is under attack")
        val year = yearOf(clock, now, settings)
        val end = OnlineCalendar.end(settings)
        if (year >= end - epsilon) return@transaction FightAnswer.Refused(409, "Your calendar has reached $end")
        val after = used(clock, year, settings)
        write(accountId, after)
        FightAnswer.Done(calendarOf(after, now, settings))
    }

    /** Gives [gift]; the number of players given to, or null if its player is unknown */
    fun give(gift: Gift): Int? = store.transaction {
        val ids = if (gift.playerId != null) listOf(gift.playerId) else countryIds()
        val clocks = ids.map { id -> id to (clock(id) ?: return@transaction null) }
        for ((id, clock) in clocks)
            write(id, Clock(clock.year, clock.at, clock.acceleratorUntil, clock.machines + gift.machines, clock.accelerators + gift.accelerators))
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
                clock.accelerators, clock.acceleratorUntil, player.immuneUntil, inFight(player.id))
        }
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

    private fun calendarOf(clock: Clock, now: Long, settings: WorldSettings): MyCalendar {
        val year = yearOf(clock, now, settings)
        val eras = settings.eraYears.map { (era, start) ->
            EraOpening(era, start, OnlineCalendar.whenReaches(start, year, now, clock.acceleratorUntil, settings))
        }
        return MyCalendar(shown(year), OnlineCalendar.end(settings), clock.machines, clock.accelerators, clock.acceleratorUntil,
            eras, settings.techEras, settings.machineYears, settings.acceleratorSpeed, settings.acceleratorHours, now)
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

    private fun write(accountId: Long, clock: Clock) {
        connection.prepareStatement("INSERT OR REPLACE INTO clocks (account_id, year, at, accelerator_until, machines, accelerators) " +
            "VALUES (?, ?, ?, ?, ?, ?)").use {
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
    }
}
