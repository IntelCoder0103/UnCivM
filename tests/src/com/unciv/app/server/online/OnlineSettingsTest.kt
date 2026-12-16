package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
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
import org.junit.Test
import java.io.File

class OnlineSettingsTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }

    private suspend fun ApplicationTestBuilder.settings() =
        Json.decodeFromString(WorldSettings.serializer(), client.get("/online/settings").bodyAsText())

    private suspend fun ApplicationTestBuilder.admin(key: String?, settings: WorldSettings): HttpResponse =
        client.post("/online/admin/settings") {
            if (key != null) header("X-Admin-Key", key)
            contentType(ContentType.Application.Json)
            setBody(Json.encodeToString(WorldSettings.serializer(), settings))
        }

    @Test
    fun settingsHaveDefaults() = testApplication {
        onlineServer(db)
        assertEquals(WorldSettings(rounds = 10, turnSeconds = 120, wakeDistance = 3, immuneHours = 0, immuneEndsOnAttack = true), settings())
    }

    @Test
    fun adminChangesSettings() = testApplication {
        onlineServer(db, adminKey = "k3y")
        val changed = WorldSettings(rounds = 5, turnSeconds = 60, wakeDistance = 2, immuneHours = 12, immuneEndsOnAttack = false, entryDistance = 8)
        val response = admin("k3y", changed)
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(changed, settings())
    }

    @Test
    fun adminNeedsTheKey() = testApplication {
        onlineServer(db, adminKey = "k3y")
        val response = admin("wrong", WorldSettings(rounds = 5))
        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertEquals("Wrong admin key", problem(response))
        assertEquals(HttpStatusCode.Forbidden, admin(null, WorldSettings(rounds = 5)).status)
        assertEquals(10, settings().rounds)
    }

    @Test
    fun researchSettingsAreChecked() = testApplication {
        onlineServer(db, adminKey = "k3y")
        for (broken in listOf(WorldSettings(researchMinutes = mapOf("Ancient era" to 0)), WorldSettings(researchMinutes = mapOf("Ancient era" to 1441)),
            WorldSettings(researchAcceleratorSpeed = 1), WorldSettings(researchAcceleratorSpeed = 11),
            WorldSettings(researchAcceleratorHours = 0), WorldSettings(researchAcceleratorHours = 169),
            WorldSettings(catchUpMarginMinutes = -1), WorldSettings(catchUpMarginMinutes = 10_081),
            WorldSettings(lastEraDays = 0), WorldSettings(lastEraDays = 366)))
            assertEquals(broken.toString(), HttpStatusCode.BadRequest, admin("k3y", broken).status)
        assertEquals(HttpStatusCode.OK, admin("k3y", WorldSettings(researchMinutes = mapOf("Ancient era" to 240))).status)
        assertEquals(240, settings().researchMinutes["Ancient era"])
    }

    @Test
    fun adminOffWithoutAKey() = testApplication {
        onlineServer(db)
        assertEquals(HttpStatusCode.NotFound, admin("anything", WorldSettings(rounds = 5)).status)
    }

    @Test
    fun badSettingRefused() = testApplication {
        onlineServer(db, adminKey = "k3y")
        assertEquals(HttpStatusCode.BadRequest, admin("k3y", WorldSettings(rounds = 0)).status)
        assertEquals(HttpStatusCode.BadRequest, admin("k3y", WorldSettings(turnSeconds = 5)).status)
        assertEquals(HttpStatusCode.BadRequest, admin("k3y", WorldSettings(entryDistance = 1)).status)
        assertEquals(HttpStatusCode.BadRequest, admin("k3y", WorldSettings(entryDistance = 31)).status)
        assertEquals(10, settings().rounds)
    }

    @Test
    fun newCountryIsImmuneForTheSetTime() = testApplication {
        val clock = TestClock(1_000_000L)
        OnlineStore(db, clearBarbariansFirst = false).saveSettings(WorldSettings(immuneHours = 168))
        onlineServer(db, clock = clock)
        val token = Json.decodeFromString(Login.serializer(),
            client.postJson("/online/register", """{"username":"Ana","password":"secret1"}""").bodyAsText()).token
        val me = Json.decodeFromString(Me.serializer(), client.postJson("/online/country", """{"nation":"Rome"}""", token).bodyAsText())
        val week = 168L * 3600 * 1000
        assertEquals(1_000_000L + week, me.immuneUntil)
        val players = Json.decodeFromString(Players.serializer(), client.get("/online/world/players").bodyAsText()).players
        assertEquals(1_000_000L + week, players.single().immuneUntil)
    }
}
