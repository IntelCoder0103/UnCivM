package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OnlineWorldTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }

    private suspend fun ApplicationTestBuilder.player(name: String): String {
        val response = client.postJson("/online/register", """{"username":"$name","password":"secret1"}""")
        return Json.decodeFromString(Login.serializer(), response.bodyAsText()).token
    }

    private suspend fun ApplicationTestBuilder.choose(token: String, nation: String = "Rome"): HttpResponse =
        client.postJson("/online/country", """{"nation":"$nation"}""", token)

    private suspend fun me(response: HttpResponse) = Json.decodeFromString(Me.serializer(), response.bodyAsText())

    private fun slotOf(me: Me) = Slot(me.x!!, me.y!!)

    @Test
    fun firstPlayerGetsTheMiddle() = testApplication {
        onlineServer(db, testWorld())
        val response = choose(player("Ana"))
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(Me("Ana", "Rome", 0, 0, id = 1), me(response).copy(immuneUntil = 0))
    }

    @Test
    fun nextPlayerTouchesAnother() = testApplication {
        val world = testWorld()
        onlineServer(db, world)
        val taken = ArrayList<Slot>()
        for (i in 1..10) {
            val slot = slotOf(me(choose(player("player$i"))))
            if (taken.isNotEmpty()) assertTrue("$slot touches one of $taken", taken.any { OnlineWorld(world).distance(it, slot) == 1 })
            assertTrue(slot !in taken)
            taken += slot
        }
    }

    @Test
    fun choiceIsPermanent() = testApplication {
        onlineServer(db, testWorld())
        val token = player("Ana")
        choose(token)
        val again = choose(token, "Greece")
        assertEquals(HttpStatusCode.Conflict, again.status)
        assertEquals("You already have a country", problem(again))
        assertEquals("Rome", me(client.get("/online/me") { header("Authorization", "Bearer $token") }).nation)
    }

    @Test
    fun unknownNationRefused() = testApplication {
        onlineServer(db, testWorld())
        assertEquals(HttpStatusCode.BadRequest, choose(player("Ana"), "Atlantis").status)
    }

    @Test
    fun playersSeeEachOther() = testApplication {
        onlineServer(db, testWorld())
        choose(player("Ana"))
        choose(player("Bob"), "Greece")
        val players = Json.decodeFromString(Players.serializer(), client.get("/online/world/players").bodyAsText()).players
        assertEquals(listOf("Ana" to "Rome", "Bob" to "Greece"), players.map { it.username to it.nation }.sortedBy { it.first })
        assertEquals(1, OnlineWorld(testWorld()).distance(Slot(players[0].x, players[0].y), Slot(players[1].x, players[1].y)))
    }

    @Test
    fun worldMapAndNationsAreServed() = testApplication {
        onlineServer(db, testWorld())
        assertEquals("test map", client.get("/online/world/map").bodyAsText())
        assertEquals(listOf("Rome", "Greece"), Json.decodeFromString<List<String>>(client.get("/online/world/nations").bodyAsText()))
    }

    @Test
    fun countryChoiceIsSafeWhenTwoChooseAtOnce() = testApplication {
        onlineServer(db, testWorld())
        val tokens = (1..20).map { player("player$it") }
        val responses = coroutineScope { tokens.map { async { choose(it) } }.awaitAll() }
        assertTrue(responses.all { it.status == HttpStatusCode.OK })
        assertEquals(20, responses.map { slotOf(me(it)) }.toSet().size)
    }

    /** Owner 2026-12-11: the world map is an endless background with the players' hexes placed relative to each
     *  other, not a game map with room for a fixed number: the world grows past the map's own hexes */
    @Test
    fun theWorldGrowsPastItsMap() = testApplication {
        val world = testWorld(radius = 1).let { file -> // 7 hexes; keep 3
            val full = Json.decodeFromString(WorldFile.serializer(), file.readText())
            file.writeText(Json.encodeToString(WorldFile.serializer(), WorldFile(full.map, full.slots.filter { it.y == 0 }, full.nations)))
            file
        }
        onlineServer(db, world)
        val taken = ArrayList<Slot>()
        for (i in 1..30) {
            val response = choose(player("player$i"))
            assertEquals(HttpStatusCode.OK, response.status)
            val slot = slotOf(me(response))
            assertTrue(slot !in taken)
            if (taken.isNotEmpty()) assertTrue("$slot touches one of $taken", taken.any { OnlineWorld(world).distance(it, slot) == 1 })
            taken += slot
        }
        // nearest the middle first: 1 + 6 + 12 players fill the middle and the first two rings
        assertEquals(setOf(0, 1, 2), taken.take(19).map { OnlineWorld(world).distance(it, Slot(0, 0)) }.toSet())
    }

    @Test
    fun everythingSurvivesARestart() {
        val world = testWorld()
        var token = ""
        var slot: Slot? = null
        testApplication {
            onlineServer(db, world)
            token = player("Ana")
            slot = slotOf(me(choose(token)))
        }
        testApplication { // a new server on the same files
            onlineServer(db, world)
            val meAgain = me(client.get("/online/me") { header("Authorization", "Bearer $token") })
            assertEquals(slot, slotOf(meAgain))
            assertEquals(HttpStatusCode.OK, client.postJson("/online/login", """{"username":"Ana","password":"secret1"}""").status)
        }
    }
}
