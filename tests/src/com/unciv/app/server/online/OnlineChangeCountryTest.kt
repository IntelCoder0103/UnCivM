package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class OnlineChangeCountryTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()
    private val json = CalendarKit.json

    private fun ApplicationTestBuilder.server() = onlineServer(db, testWorld(), CalendarKit.key, clock)

    private suspend fun ApplicationTestBuilder.change(p: CalendarPlayer, nation: String): HttpResponse =
        client.postJson("/online/country/change", """{"nation":"$nation"}""", p.token)

    private suspend fun ApplicationTestBuilder.me(p: CalendarPlayer): Me =
        json.decodeFromString(Me.serializer(), client.get("/online/me") { header("Authorization", "Bearer ${p.token}") }.bodyAsText())

    private suspend fun ApplicationTestBuilder.land(p: CalendarPlayer): Land =
        json.decodeFromString(Land.serializer(), client.get("/online/lands/${p.id}").bodyAsText())

    @Test
    fun changingTakesTheGemsAndTheNation() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            val bob = player("Bob")
            give(Gift(ana.id, gems = 130))
            val changed = change(ana, "Greece")
            assertEquals(HttpStatusCode.OK, changed.status)
            assertEquals("Greece", json.decodeFromString(Me.serializer(), changed.bodyAsText()).nation)
            assertEquals("Greece", me(ana).nation)
            assertEquals(30, calendarOf(ana).gems)
            assertEquals("Rome", me(bob).nation)
            assertEquals(me(ana).x, ana.me.x) // same hex
        }
    }

    @Test
    fun theLandCarriesTheNationTheServerHolds() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            assertEquals("Rome", land(ana).nation)
            give(Gift(ana.id, gems = 100))
            change(ana, "Greece")
            assertEquals("Greece", land(ana).nation)
            assertEquals("land of Ana", land(ana).save) // the app converts the save, not the server
        }
    }

    @Test
    fun tooFewGemsChangesNothing() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            give(Gift(ana.id, gems = 99))
            val refused = change(ana, "Greece")
            assertEquals(HttpStatusCode.Conflict, refused.status)
            assertEquals("You need [100] gems", problem(refused))
            assertEquals("Rome", me(ana).nation)
            assertEquals(99, calendarOf(ana).gems)
        }
    }

    @Test
    fun theAdminSetsThePrice() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            assertEquals(HttpStatusCode.OK, saveSettings(WorldSettings(countryChangeGems = 5)).status)
            give(Gift(ana.id, gems = 5))
            assertEquals(HttpStatusCode.OK, change(ana, "Greece").status)
            assertEquals(0, calendarOf(ana).gems)
            for (broken in listOf(WorldSettings(countryChangeGems = -1), WorldSettings(countryChangeGems = 100_001)))
                assertEquals(HttpStatusCode.BadRequest, saveSettings(broken).status)
        }
    }

    @Test
    fun notToMyOwnNationNorAnUnknownOne() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            give(Gift(ana.id, gems = 500))
            val same = change(ana, "Rome")
            assertEquals(HttpStatusCode.Conflict, same.status)
            assertEquals("It is your country already", problem(same))
            assertEquals(HttpStatusCode.BadRequest, change(ana, "Atlantis").status)
            assertEquals(500, calendarOf(ana).gems)
        }
    }

    @Test
    fun notWithoutACountry() = testApplication {
        with(CalendarKit) {
            server()
            val token = json.decodeFromString(Login.serializer(),
                client.postJson("/online/register", """{"username":"Cyril","password":"secret1"}""").bodyAsText()).token
            val refused = client.postJson("/online/country/change", """{"nation":"Greece"}""", token)
            assertEquals(HttpStatusCode.Conflict, refused.status)
            assertEquals("Choose a country first", problem(refused))
        }
    }

    @Test
    fun notDuringAFight() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            val bob = player("Bob")
            give(Gift(null, gems = 500))
            val started = client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
                StartFight(bob.id, listOf(1), 2, "fight save", ana.id, 1)), ana.token)
            assertEquals(HttpStatusCode.OK, started.status)
            for (p in listOf(ana, bob)) {
                val refused = change(p, "Greece")
                assertEquals(HttpStatusCode.Conflict, refused.status)
                assertEquals("Not during a fight", problem(refused))
            }
            assertEquals(500, calendarOf(ana).gems)
        }
    }
}
