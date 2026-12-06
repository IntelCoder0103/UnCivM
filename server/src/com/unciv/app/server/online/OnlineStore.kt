package com.unciv.app.server.online

import com.unciv.app.server.online.PasswordHash.hex
import java.io.File
import java.security.SecureRandom
import java.sql.Connection
import java.sql.DriverManager

class Account(val id: Long, val username: String)

sealed class Choice {
    class Chosen(val player: Player) : Choice()
    object AlreadyChosen : Choice()
    object WorldFull : Choice()
}

/** Accounts, logins and players' countries and hexes of the online game, in one SQLite file. Calls run one at a time. */
class OnlineStore(dbFile: File) {
    private val connection: Connection = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
    private val random = SecureRandom()

    init {
        connection.createStatement().use {
            it.executeUpdate("CREATE TABLE IF NOT EXISTS accounts (id INTEGER PRIMARY KEY, " +
                "username TEXT NOT NULL COLLATE NOCASE UNIQUE, password TEXT NOT NULL)")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS sessions (token TEXT PRIMARY KEY, " +
                "account_id INTEGER NOT NULL REFERENCES accounts(id))")
            it.executeUpdate("CREATE TABLE IF NOT EXISTS countries (account_id INTEGER PRIMARY KEY REFERENCES accounts(id), " +
                "nation TEXT NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, UNIQUE(x, y))")
        }
    }

    /**
     * [account] takes [nation] and the hex [pick] gives for the hexes already taken. Once only: the choice is
     * permanent. Checking and taking happen in one step, so two players never get the same hex.
     */
    @Synchronized
    fun chooseCountry(account: Account, nation: String, pick: (Set<Slot>) -> Slot?): Choice {
        if (countryOf(account) != null) return Choice.AlreadyChosen
        val slot = pick(players().map { Slot(it.x, it.y) }.toSet()) ?: return Choice.WorldFull
        connection.autoCommit = false
        try {
            connection.prepareStatement("INSERT INTO countries (account_id, nation, x, y) VALUES (?, ?, ?, ?)").use {
                it.setLong(1, account.id)
                it.setString(2, nation)
                it.setInt(3, slot.x)
                it.setInt(4, slot.y)
                it.executeUpdate()
            }
            connection.commit()
        } catch (e: Exception) {
            connection.rollback()
            throw e
        } finally {
            connection.autoCommit = true
        }
        return Choice.Chosen(Player(account.username, nation, slot.x, slot.y))
    }

    @Synchronized
    fun countryOf(account: Account): Player? =
        connection.prepareStatement("SELECT nation, x, y FROM countries WHERE account_id = ?").use {
            it.setLong(1, account.id)
            it.executeQuery().use { row -> if (row.next()) Player(account.username, row.getString(1), row.getInt(2), row.getInt(3)) else null }
        }

    @Synchronized
    fun players(): List<Player> = connection.createStatement().use {
        it.executeQuery("SELECT a.username, c.nation, c.x, c.y FROM countries c JOIN accounts a ON a.id = c.account_id ORDER BY a.id").use { row ->
            val players = ArrayList<Player>()
            while (row.next()) players += Player(row.getString(1), row.getString(2), row.getInt(3), row.getInt(4))
            players
        }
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

    private fun accountNamed(username: String): Pair<Long, String>? =
        connection.prepareStatement("SELECT id, password FROM accounts WHERE username = ?").use {
            it.setString(1, username)
            it.executeQuery().use { row -> if (row.next()) row.getLong(1) to row.getString(2) else null }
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
