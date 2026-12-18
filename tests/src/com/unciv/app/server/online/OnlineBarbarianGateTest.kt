package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A land's barbarians: a player whose home land still has some can neither attack nor be attacked */
class OnlineBarbarianGateTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val world = testWorld()
    private val clock = TestClock()
    private val json = Json { ignoreUnknownKeys = true }

    private class P(val token: String, val id: Long, val name: String)

    private suspend fun ApplicationTestBuilder.player(name: String, camps: Int, units: Int): P {
        val token = json.decodeFromString(Login.serializer(),
            client.postJson("/online/register", """{"username":"$name","password":"secret1"}""").bodyAsText()).token
        val me = json.decodeFromString(Me.serializer(), client.postJson("/online/country", """{"nation":"Rome"}""", token).bodyAsText())
        val p = P(token, me.id, name)
        assertEquals(HttpStatusCode.OK, upload(p, 0, camps, units).status)
        return p
    }

    private suspend fun ApplicationTestBuilder.upload(p: P, basedOn: Int, camps: Int, units: Int): HttpResponse =
        client.put("/online/land") {
            header("Authorization", "Bearer ${p.token}")
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(LandUpload.serializer(), LandUpload("land of ${p.name} $basedOn", basedOn,
                campsLeft = camps, barbarianUnits = units)))
        }

    private suspend fun ApplicationTestBuilder.version(p: P) =
        json.decodeFromString(Land.serializer(), client.get("/online/lands/${p.id}").bodyAsText()).version

    private suspend fun ApplicationTestBuilder.me(p: P) =
        json.decodeFromString(Me.serializer(), client.get("/online/me") { header("Authorization", "Bearer ${p.token}") }.bodyAsText())

    private suspend fun ApplicationTestBuilder.start(attacker: P, defender: P): HttpResponse =
        client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
            StartFight(defender.id, listOf(1), 2, "fight save", attacker.id, 1)), attacker.token)

    /** Owner 2026-12-18 "for towns, use capital image of each user": the world map shows each player's capital in the
     *  era their land last told (TechTransfer.eraIndex), -1 until it told one */
    @Test
    fun theWorldListsTheEraEachLandLastTold() = testApplication {
        onlineServer(db, world, clock = clock)
        val ana = player("Ana", 0, 0)
        val bob = player("Bob", 0, 0)
        val told = client.put("/online/land") {
            header("Authorization", "Bearer ${ana.token}")
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(LandUpload.serializer(), LandUpload("Ana in the Medieval era", version(ana), era = 2)))
        }
        assertEquals(HttpStatusCode.OK, told.status)
        val players = json.decodeFromString(Players.serializer(), client.get("/online/world/players").bodyAsText()).players
        assertEquals(mapOf("Ana" to 2, "Bob" to -1), players.associate { it.username to it.era })
    }

    @Test
    fun aLandWithBarbariansCannotBeAttacked() = testApplication {
        onlineServer(db, world, clock = clock, clearBarbariansFirst = true)
        val ana = player("Ana", 3, 1)
        val bob = player("Bob", 0, 0)
        val refused = start(bob, ana)
        assertEquals(HttpStatusCode.Forbidden, refused.status)
        assertEquals("Ana is still clearing their land of barbarians", problem(refused))
        val players = json.decodeFromString(Players.serializer(), client.get("/online/world/players").bodyAsText()).players
        assertTrue(players.single { it.id == ana.id }.clearing)
        assertFalse(players.single { it.id == bob.id }.clearing)
    }

    @Test
    fun aPlayerWithBarbariansCannotAttack() = testApplication {
        onlineServer(db, world, clock = clock, clearBarbariansFirst = true)
        val ana = player("Ana", 0, 0)
        val bob = player("Bob", 1, 0)
        val refused = start(bob, ana)
        assertEquals(HttpStatusCode.Forbidden, refused.status)
        assertEquals("Clear your land of barbarians first", problem(refused))
        assertEquals(HttpStatusCode.OK, upload(bob, version(bob), 0, 0).status)
        assertEquals(HttpStatusCode.OK, start(bob, ana).status)
    }

    @Test
    fun meTellsWhatIsLeftAndClearIsForGood() = testApplication {
        onlineServer(db, world, clock = clock, clearBarbariansFirst = true)
        val ana = player("Ana", 3, 2)
        val before = me(ana)
        assertTrue(before.clearing)
        assertEquals(3, before.campsLeft)
        assertEquals(2, before.barbarianUnits)
        assertEquals(HttpStatusCode.OK, upload(ana, version(ana), 0, 0).status)
        assertFalse(me(ana).clearing)
        // a later count (an old save sent again) does not take it back
        assertEquals(HttpStatusCode.OK, upload(ana, version(ana), 1, 0).status)
        assertFalse(me(ana).clearing)
        // an upload that does not count keeps what was told
        assertEquals(HttpStatusCode.OK, upload(ana, version(ana), -1, -1).status)
        assertFalse(me(ana).clearing)
    }

    @Test
    fun joiningNeedsAClearLand() = testApplication {
        onlineServer(db, world, clock = clock, clearBarbariansFirst = true)
        val ana = player("Ana", 0, 0)
        val bob = player("Bob", 0, 0)
        val cid = player("Cid", 2, 0)
        val fight = json.decodeFromString(FightInfo.serializer(), start(bob, ana).bodyAsText())
        val joined = client.postJson("/online/fights/${fight.id}/join", json.encodeToString(JoinFight.serializer(),
            JoinFight("Helper", 4, listOf(1))), cid.token)
        assertEquals(HttpStatusCode.Forbidden, joined.status)
        assertEquals("Clear your land of barbarians first", problem(joined))
    }

    @Test
    fun withTheRuleOffNobodyIsClearing() = testApplication {
        onlineServer(db, world, clock = clock, clearBarbariansFirst = false)
        val ana = player("Ana", 3, 1)
        val bob = player("Bob", 3, 1)
        assertFalse(me(ana).clearing)
        assertEquals(HttpStatusCode.OK, start(bob, ana).status)
    }

    @Test
    fun playersFromBeforeTheUpdateAreClear() {
        // a database as it was before barbarians: lands then had none
        java.sql.DriverManager.getConnection("jdbc:sqlite:${db.absolutePath}").use { connection ->
            connection.createStatement().use {
                it.executeUpdate("CREATE TABLE accounts (id INTEGER PRIMARY KEY, username TEXT NOT NULL COLLATE NOCASE UNIQUE, password TEXT NOT NULL)")
                it.executeUpdate("CREATE TABLE countries (account_id INTEGER PRIMARY KEY REFERENCES accounts(id), nation TEXT NOT NULL, " +
                    "x INTEGER NOT NULL, y INTEGER NOT NULL, UNIQUE(x, y))")
                it.executeUpdate("INSERT INTO accounts (id, username, password) VALUES (1, 'Old', 'x')")
                it.executeUpdate("INSERT INTO countries (account_id, nation, x, y) VALUES (1, 'Rome', 0, 0)")
            }
        }
        val store = OnlineStore(db, clearBarbariansFirst = true)
        assertFalse(store.player(1)!!.clearing)
        // opened again, nothing changes
        assertFalse(OnlineStore(db, clearBarbariansFirst = true).player(1)!!.clearing)
    }

    @Test
    fun newPlayersHaveNoTimedProtectionByDefault() {
        assertEquals(0, WorldSettings().immuneHours)
    }
}
