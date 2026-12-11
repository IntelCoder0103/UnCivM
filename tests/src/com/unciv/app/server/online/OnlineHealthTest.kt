package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner, 10 Dec 2026: "can you make health endpoint so that i can check on browser" */
class OnlineHealthTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()

    @Test
    fun healthAnswersWithoutALoginAndCountsPlayersAndFights() = testApplication {
        onlineServer(db, clock = clock)
        val empty = client.get("/health")
        assertEquals(HttpStatusCode.OK, empty.status)
        assertTrue("${empty.contentType()}", empty.contentType()!!.match(ContentType.Application.Json))
        assertEquals(Health("ok", players = 0, runningFights = 0, serverTime = clock.now),
            Json.decodeFromString(Health.serializer(), empty.bodyAsText()))

        for (name in listOf("Ana", "Bob")) {
            val token = Json.decodeFromString(Login.serializer(),
                client.postJson("/online/register", """{"username":"$name","password":"secret1"}""").bodyAsText()).token
            client.postJson("/online/country", """{"nation":"Rome"}""", token)
        }
        val two = Json.decodeFromString(Health.serializer(), client.get("/health").bodyAsText())
        assertEquals(2, two.players)
    }
}
