package com.unciv.app.server.online

import com.unciv.app.server.online.PasswordHash.hex
import java.io.File
import java.security.SecureRandom
import java.sql.Connection
import java.sql.DriverManager

class Account(val id: Long, val username: String)

private val settingsJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }

sealed class CountryPick {
    class Chosen(val player: Player) : CountryPick()
    object AlreadyChosen : CountryPick()
    object WorldFull : CountryPick()
}

/** Accounts, logins and players' countries and hexes of the online game, in one SQLite file. Calls run one at a time. */
/**
 * [clearBarbariansFirst]: a player whose home land still has barbarians can neither fight on the world map nor be attacked
 * (on in the real server; tests that are not about it turn it off)
 */
class OnlineStore(dbFile: File, val clearBarbariansFirst: Boolean = true) {
    internal val connection: Connection = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
    private val random = SecureRandom()

    init {
        connection.createStatement().use {
            it.executeUpdate("CREATE TABLE IF NOT EXISTS accounts (id INTEGER PRIMARY KEY, " +
                "username TEXT NOT NULL COLLATE NOCASE UNIQUE, password TEXT NOT NULL)")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS sessions (token TEXT PRIMARY KEY, " +
                "account_id INTEGER NOT NULL REFERENCES accounts(id))")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS countries (account_id INTEGER PRIMARY KEY REFERENCES accounts(id), " +
                "nation TEXT NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, chosen_at INTEGER NOT NULL DEFAULT 0, " +
                "immune_ended INTEGER NOT NULL DEFAULT 0, UNIQUE(x, y))")
            // databases made before the immune period got these columns
            for (column in listOf("chosen_at", "immune_ended"))
                runCatching { it.executeUpdate("ALTER TABLE countries ADD COLUMN $column INTEGER NOT NULL DEFAULT 0") }
            it.executeUpdate("CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS lands (account_id INTEGER PRIMARY KEY REFERENCES accounts(id), " +
                "save TEXT NOT NULL, version INTEGER NOT NULL)")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS away_units (account_id INTEGER NOT NULL, unit_id INTEGER NOT NULL, " +
                "fight_id INTEGER NOT NULL, PRIMARY KEY(account_id, unit_id))")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS deliveries (id INTEGER PRIMARY KEY, account_id INTEGER NOT NULL, " +
                "fight_id INTEGER NOT NULL, result TEXT NOT NULL)")
            // a land account holds a taken land: nobody logs in to it (OnlineVassalStore)
            runCatching { it.executeUpdate("ALTER TABLE accounts ADD COLUMN land_account INTEGER NOT NULL DEFAULT 0") }
            // a home land's gate era, as its app reports it with each upload (for vassals' free items)
            runCatching { it.executeUpdate("ALTER TABLE countries ADD COLUMN era INTEGER NOT NULL DEFAULT -1") }
            // barbarians in the home land, as its app last told; cleared (1) is for good
            // added now: every country made before barbarians has a land without them, so it is clear
            if (runCatching { it.executeUpdate("ALTER TABLE countries ADD COLUMN cleared INTEGER NOT NULL DEFAULT 0") }.isSuccess)
                it.executeUpdate("UPDATE countries SET cleared = 1")
            for (column in listOf("camps_left", "barbarian_units"))
                runCatching { it.executeUpdate("ALTER TABLE countries ADD COLUMN $column INTEGER NOT NULL DEFAULT -1") }
            // read by players(); written by OnlineVassalStore
            it.executeUpdate("CREATE TABLE IF NOT EXISTS ties (vassal_id INTEGER PRIMARY KEY, master_id INTEGER NOT NULL, " +
                "since INTEGER NOT NULL, lock_until INTEGER NOT NULL)")
            // the master's share of the vassal's gold income, in percent
            runCatching { it.executeUpdate("ALTER TABLE ties ADD COLUMN tribute INTEGER NOT NULL DEFAULT 0") }
            // when the vassal last got their free time items (0: never, count from the tie's start)
            runCatching { it.executeUpdate("ALTER TABLE ties ADD COLUMN last_free_at INTEGER NOT NULL DEFAULT 0") }
            it.executeUpdate("CREATE TABLE IF NOT EXISTS held_lands (land_id INTEGER PRIMARY KEY, holder_id INTEGER NOT NULL, " +
                "controller INTEGER NOT NULL)")
        }
    }

    /**
     * [account] takes [nation] and the hex [pick] gives for the hexes already taken. Once only (a later change of nation
     * is paid for: OnlineClockStore.changeCountry). Checking and taking happen in one step, so two players never get the same hex.
     */
    @Synchronized
    fun chooseCountry(account: Account, nation: String, now: Long = System.currentTimeMillis(), pick: (Set<Slot>) -> Slot?): CountryPick {
        if (countryOf(account) != null) return CountryPick.AlreadyChosen
        val slot = pick(players().map { Slot(it.x, it.y) }.toSet()) ?: return CountryPick.WorldFull
        connection.autoCommit = false
        try {
            connection.prepareStatement("INSERT INTO countries (account_id, nation, x, y, chosen_at) VALUES (?, ?, ?, ?, ?)").use {
                it.setLong(1, account.id)
                it.setString(2, nation)
                it.setInt(3, slot.x)
                it.setInt(4, slot.y)
                it.setLong(5, now)
                it.executeUpdate()
            }
            connection.commit()
        } catch (e: Exception) {
            connection.rollback()
            throw e
        } finally {
            connection.autoCommit = true
        }
        return CountryPick.Chosen(countryOf(account)!!)
    }

    @Synchronized
    fun countryOf(account: Account): Player? = players(account.id).firstOrNull()

    @Synchronized
    fun players(): List<Player> = players(null)

    private fun players(onlyAccount: Long?): List<Player> {
        val immuneMillis = settings().immuneHours * 3_600_000L
        val where = if (onlyAccount == null) "" else "WHERE a.id = ?"
        return connection.prepareStatement("SELECT a.username, c.nation, c.x, c.y, a.id, c.chosen_at, c.immune_ended, " +
            "t.master_id, h.holder_id, t.lock_until, c.cleared, c.era FROM countries c JOIN accounts a ON a.id = c.account_id " +
            "LEFT JOIN ties t ON t.vassal_id = a.id LEFT JOIN held_lands h ON h.land_id = a.id $where ORDER BY a.id").use {
            if (onlyAccount != null) it.setLong(1, onlyAccount)
            it.executeQuery().use { row ->
                val players = ArrayList<Player>()
                while (row.next()) {
                    val immuneUntil = if (row.getInt(7) != 0) 0L else row.getLong(6) + immuneMillis
                    players += Player(row.getString(1), row.getString(2), row.getInt(3), row.getInt(4), row.getLong(5), immuneUntil,
                        row.getLong(8), row.getLong(9), row.getLong(10), clearBarbariansFirst && row.getInt(11) == 0, row.getInt(12))
                }
                players
            }
        }
    }

    @Synchronized
    fun player(accountId: Long): Player? = players(accountId).firstOrNull()

    /** Runs [block] as one transaction, alone: all of it is stored or none */
    @Synchronized
    internal fun <T> transaction(block: () -> T): T {
        connection.autoCommit = false
        try {
            val result = block()
            connection.commit()
            return result
        } catch (e: Throwable) {
            connection.rollback()
            throw e
        } finally {
            connection.autoCommit = true
        }
    }

    @Synchronized
    fun isImmune(accountId: Long, now: Long): Boolean = (players(accountId).firstOrNull()?.immuneUntil ?: 0L) > now

    /** The immune period ends early, for good (the player attacked) */
    @Synchronized
    fun endImmunity(accountId: Long) {
        connection.prepareStatement("UPDATE countries SET immune_ended = 1 WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeUpdate()
        }
    }

    @Synchronized
    fun settings(): WorldSettings = connection.prepareStatement("SELECT value FROM settings WHERE key = 'world'").use {
        it.executeQuery().use { row -> if (row.next()) settingsJson.decodeFromString(WorldSettings.serializer(), row.getString(1)) else WorldSettings() }
    }

    @Synchronized
    fun saveSettings(settings: WorldSettings) {
        connection.prepareStatement("INSERT OR REPLACE INTO settings (key, value) VALUES ('world', ?)").use {
            it.setString(1, settingsJson.encodeToString(WorldSettings.serializer(), settings))
            it.executeUpdate()
        }
    }


    /** [accountId]'s land with its units away in fights, or null before the first upload */
    @Synchronized
    fun land(accountId: Long): Land? = connection.prepareStatement("SELECT l.save, l.version, c.nation FROM lands l " +
        "LEFT JOIN countries c ON c.account_id = l.account_id WHERE l.account_id = ?").use {
        it.setLong(1, accountId)
        it.executeQuery().use { row ->
            if (row.next()) Land(accountId, row.getString(1), row.getInt(2), awayUnits(accountId), awayIn(accountId),
                deliveries(accountId), row.getString(3)) else null
        }
    }

    /** Stores [save] as [accountId]'s land if [basedOn] is its stored version (0 for none yet); false if it moved on */
    @Synchronized
    fun putLand(accountId: Long, save: String, basedOn: Int): Boolean {
        val current = land(accountId)?.version ?: 0
        if (current != basedOn) return false
        writeLand(accountId, save, current + 1)
        return true
    }

    /** Writes a land at [version] without a check: for callers that checked inside their own transaction */
    internal fun writeLand(accountId: Long, save: String, version: Int) {
        connection.prepareStatement("INSERT OR REPLACE INTO lands (account_id, save, version) VALUES (?, ?, ?)").use {
            it.setLong(1, accountId)
            it.setString(2, save)
            it.setInt(3, version)
            it.executeUpdate()
        }
    }

    /** [accountId]'s land moves on a version without a new save: units left it, so an older copy is out of date */
    internal fun touchLand(accountId: Long) {
        connection.prepareStatement("UPDATE lands SET version = version + 1 WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeUpdate()
        }
    }

    internal fun deliveries(accountId: Long): List<Delivery> =
        connection.prepareStatement("SELECT id, fight_id, result FROM deliveries WHERE account_id = ? ORDER BY id").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> buildList { while (row.next()) add(Delivery(row.getLong(1), row.getLong(2), row.getString(3))) } }
        }

    /** [accountId]'s home land is in gate era [era] (an index in the ruleset's eras) */
    /** What [accountId]'s home land told of its barbarians; none left clears it for good */
    internal fun setBarbarians(accountId: Long, camps: Int, units: Int) {
        connection.prepareStatement("UPDATE countries SET camps_left = ?, barbarian_units = ?, " +
            "cleared = CASE WHEN ? = 0 AND ? = 0 THEN 1 ELSE cleared END WHERE account_id = ?").use {
            it.setInt(1, camps)
            it.setInt(2, units)
            it.setInt(3, camps)
            it.setInt(4, units)
            it.setLong(5, accountId)
            it.executeUpdate()
        }
    }

    /** Barbarian camps and units [accountId]'s home land last told (-1: not told) */
    @Synchronized
    fun barbariansOf(accountId: Long): Pair<Int, Int> =
        connection.prepareStatement("SELECT camps_left, barbarian_units FROM countries WHERE account_id = ?").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> if (row.next()) row.getInt(1) to row.getInt(2) else -1 to -1 }
        }

    internal fun setEra(accountId: Long, era: Int) {
        connection.prepareStatement("UPDATE countries SET era = ? WHERE account_id = ?").use {
            it.setInt(1, era)
            it.setLong(2, accountId)
            it.executeUpdate()
        }
    }

    internal fun addDelivery(accountId: Long, fightId: Long, result: String) {
        connection.prepareStatement("INSERT INTO deliveries (account_id, fight_id, result) VALUES (?, ?, ?)").use {
            it.setLong(1, accountId)
            it.setLong(2, fightId)
            it.setString(3, result)
            it.executeUpdate()
        }
    }

    /** [accountId]'s land holds the deliveries [ids] now: they and the away units of their fights are done with */
    internal fun settle(accountId: Long, ids: List<Long>) {
        for (delivery in deliveries(accountId).filter { it.id in ids }) {
            connection.prepareStatement("DELETE FROM deliveries WHERE id = ?").use {
                it.setLong(1, delivery.id)
                it.executeUpdate()
            }
            connection.prepareStatement("DELETE FROM away_units WHERE account_id = ? AND fight_id = ?").use {
                it.setLong(1, accountId)
                it.setLong(2, delivery.fightId)
                it.executeUpdate()
            }
        }
    }

    internal fun awayUnits(accountId: Long): List<Int> =
        connection.prepareStatement("SELECT unit_id FROM away_units WHERE account_id = ? ORDER BY unit_id").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> buildList { while (row.next()) add(row.getInt(1)) } }
        }

    internal fun awayIn(accountId: Long): List<AwayUnit> =
        connection.prepareStatement("SELECT unit_id, fight_id FROM away_units WHERE account_id = ? ORDER BY unit_id").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> buildList { while (row.next()) add(AwayUnit(row.getInt(1), row.getLong(2))) } }
        }

    /** A login token for the new account, or null if the name is taken (ignoring case) */
    @Synchronized
    fun register(username: String, password: String): String? {
        if (accountNamed(username) != null) return null
        val id = connection.prepareStatement("INSERT INTO accounts (username, password) VALUES (?, ?)").use {
            it.setString(1, username)
            it.setString(2, PasswordHash.hash(password))
            it.executeUpdate()
            it.generatedKeys.use { keys -> keys.next(); keys.getLong(1) }
        }
        return newSession(id)
    }

    /** A login token, or null if the name or password is wrong */
    @Synchronized
    fun login(username: String, password: String): String? {
        val (id, stored) = accountNamed(username) ?: return null
        return if (PasswordHash.matches(password, stored)) newSession(id) else null
    }

    @Synchronized
    fun accountOf(token: String): Account? = connection.prepareStatement(
        "SELECT a.id, a.username FROM sessions s JOIN accounts a ON a.id = s.account_id WHERE s.token = ?"
    ).use {
        it.setString(1, token)
        it.executeQuery().use { row -> if (row.next()) Account(row.getLong(1), row.getString(2)) else null }
    }

    /** A land account (see [createLandAccount]) is never found: nobody logs in to it */
    private fun accountNamed(username: String): Pair<Long, String>? =
        connection.prepareStatement("SELECT id, password FROM accounts WHERE username = ? AND land_account = 0").use {
            it.setString(1, username)
            it.executeQuery().use { row -> if (row.next()) row.getLong(1) to row.getString(2) else null }
        }

    /**
     * A new land account named [name], or "[name] 2", "[name] 3" and so on when that is taken (ignoring case, land
     * accounts too); nobody can log in to it. Its ID is the civ ID of a taken land.
     */
    internal fun createLandAccount(name: String): Long {
        val free = generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name $it" }
            .first { taken -> connection.prepareStatement("SELECT 1 FROM accounts WHERE username = ?").use {
                it.setString(1, taken)
                it.executeQuery().use { row -> !row.next() }
            } }
        return connection.prepareStatement("INSERT INTO accounts (username, password, land_account) VALUES (?, '-', 1)").use {
            it.setString(1, free)
            it.executeUpdate()
            it.generatedKeys.use { keys -> keys.next(); keys.getLong(1) }
        }
    }

    internal fun isLandAccount(accountId: Long): Boolean =
        connection.prepareStatement("SELECT land_account FROM accounts WHERE id = ?").use {
            it.setLong(1, accountId)
            it.executeQuery().use { row -> row.next() && row.getInt(1) != 0 }
        }

    private fun newSession(accountId: Long): String {
        val token = ByteArray(32).also { random.nextBytes(it) }.hex()
        connection.prepareStatement("INSERT INTO sessions (token, account_id) VALUES (?, ?)").use {
            it.setString(1, token)
            it.setLong(2, accountId)
            it.executeUpdate()
        }
        return token
    }
}
