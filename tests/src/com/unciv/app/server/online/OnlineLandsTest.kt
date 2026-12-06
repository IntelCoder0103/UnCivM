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
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

class OnlineLandsTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }

    private suspend fun ApplicationTestBuilder.player(name: String): String {
        val response = client.postJson("/online/register", """{"username":"$name","password":"secret1"}""")
        val token = Json.decodeFromString(Login.serializer(), response.bodyAsText()).token
        client.postJson("/online/country", """{"nation":"Rome"}""", token)
        return token
    }

    private suspend fun ApplicationTestBuilder.me(token: String): Me =
        Json.decodeFromString(Me.serializer(), client.get("/online/me") { header("Authorization", "Bearer $token") }.bodyAsText())

    private suspend fun ApplicationTestBuilder.putLand(token: String, save: String, basedOn: Int): HttpResponse =
        client.put("/online/land") {
            header("Authorization", "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(Json.encodeToString(LandUpload.serializer(), LandUpload(save, basedOn)))
        }

    private suspend fun land(response: HttpResponse) = Json.decodeFromString(Land.serializer(), response.bodyAsText())

    @Test
    fun firstLandUploadCreatesVersion1() = testApplication {
        onlineServer(db)
        val token = player("Ana")
        val response = putLand(token, "land of Ana", basedOn = 0)
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(1, land(response).version)
        assertEquals(2, land(putLand(token, "land of Ana, later", basedOn = 1)).version)
    }

    @Test
    fun staleLandUploadRefused() = testApplication {
        onlineServer(db)
        val token = player("Ana")
        putLand(token, "first", basedOn = 0)
        val again = putLand(token, "second", basedOn = 0)
        assertEquals(HttpStatusCode.Conflict, again.status)
        assertEquals("Your land changed, reload it", problem(again))
    }

    @Test
    fun anyoneCanReadALand() = testApplication {
        onlineServer(db)
        val ana = player("Ana")
        val bob = player("Bob")
        putLand(ana, "land of Ana", basedOn = 0)
        val read = client.get("/online/lands/${me(ana).id}") { header("Authorization", "Bearer $bob") }
        assertEquals(HttpStatusCode.OK, read.status)
        val land = land(read)
        assertEquals("land of Ana", land.save)
        assertEquals(me(ana).id, land.playerId)
        assertEquals(emptyList<Int>(), land.away)
        assertEquals(HttpStatusCode.NotFound, client.get("/online/lands/${me(bob).id}").status)
    }

    @Test
    fun meAndPlayersCarryTheId() = testApplication {
        onlineServer(db)
        val ana = me(player("Ana"))
        val bob = me(player("Bob"))
        assertNotEquals(ana.id, bob.id)
        val players = Json.decodeFromString(Players.serializer(), client.get("/online/world/players").bodyAsText()).players
        assertEquals(listOf(ana.id, bob.id), players.map { it.id })
    }
}
