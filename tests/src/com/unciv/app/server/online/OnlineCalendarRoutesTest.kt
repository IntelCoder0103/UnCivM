package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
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
import org.junit.Test
import java.io.File
import java.sql.DriverManager

/** A player of the calendar tests: [token] logs in as them */
internal class CalendarPlayer(val token: String, val me: Me) { val id get() = me.id }

/** Calls the calendar and admin tests share */
internal object CalendarKit {
    val json = Json { ignoreUnknownKeys = true }
    const val day = 86_400_000L
    const val key = "key"

    suspend fun ApplicationTestBuilder.player(name: String): CalendarPlayer {
        val token = json.decodeFromString(Login.serializer(),
            client.postJson("/online/register", """{"username":"$name","password":"secret1"}""").bodyAsText()).token
        val me = json.decodeFromString(Me.serializer(), client.postJson("/online/country", """{"nation":"Rome"}""", token).bodyAsText())
        client.put("/online/land") {
            header("Authorization", "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(LandUpload.serializer(), LandUpload("land of $name", 0)))
        }
        return CalendarPlayer(token, me)
    }

    suspend fun ApplicationTestBuilder.calendarOf(p: CalendarPlayer): MyCalendar =
        json.decodeFromString(MyCalendar.serializer(), client.get("/online/calendar") { header("Authorization", "Bearer ${p.token}") }.bodyAsText())

    suspend fun ApplicationTestBuilder.use(p: CalendarPlayer, item: String): HttpResponse =
        client.post("/online/calendar/$item") { header("Authorization", "Bearer ${p.token}") }

    suspend fun ApplicationTestBuilder.admin(path: String, body: String? = null, withKey: Boolean = true): HttpResponse =
        if (body == null && path.endsWith("players")) client.get("/online/admin/$path") { if (withKey) header("X-Admin-Key", key) }
        else client.post("/online/admin/$path") {
            if (withKey) header("X-Admin-Key", key)
            contentType(ContentType.Application.Json)
            setBody(body ?: "")
        }

    suspend fun ApplicationTestBuilder.give(gift: Gift): HttpResponse = admin("give", json.encodeToString(Gift.serializer(), gift))

    suspend fun ApplicationTestBuilder.saveSettings(settings: WorldSettings): HttpResponse =
        admin("settings", Json { encodeDefaults = true }.encodeToString(WorldSettings.serializer(), settings))
}

class OnlineCalendarRoutesTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()
    private val day = CalendarKit.day

    private fun ApplicationTestBuilder.server() = onlineServer(db, testWorld(), CalendarKit.key, clock)

    @Test
    fun aNewPlayersCalendarStartsAt4000BC() = testApplication {
        with(CalendarKit) {
            server()
            val chosen = clock.now
            val calendar = calendarOf(player("Ana"))
            assertEquals(-4000, calendar.year)
            assertEquals(0, calendar.machines)
            assertEquals(0, calendar.accelerators)
            assertEquals(2020, calendar.end)
            assertEquals(chosen, calendar.now)
            assertEquals("Ancient era", calendar.eras.first().era)
            assertEquals(chosen + 100 * day, calendar.eras.first { it.era == "Classical era" }.opensAt)
        }
    }

    @Test
    fun theCalendarMovesWhileAway() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            clock.now += 100 * day
            assertEquals(-2500, calendarOf(ana).year)
        }
    }

    @Test
    fun aTimeMachineJumps100Years() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            give(Gift(ana.id, machines = 2))
            val after = json.decodeFromString(MyCalendar.serializer(), use(ana, "machine").bodyAsText())
            assertEquals(-3900, after.year)
            assertEquals(1, after.machines)
            assertEquals(-3900, calendarOf(ana).year)
        }
    }

    @Test
    fun noItemsNoJump() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            val response = use(ana, "machine")
            assertEquals(HttpStatusCode.Conflict, response.status)
            assertEquals("You have no time machines", problem(response))
            assertEquals(HttpStatusCode.Conflict, use(ana, "accelerator").status)
            assertEquals(-4000, calendarOf(ana).year)
        }
    }

    @Test
    fun notWhileUnderAttack() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            val bob = player("Bob")
            give(Gift(null, machines = 1, accelerators = 1))
            clock.now += 8 * day
            val started = client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
                StartFight(ana.id, listOf(1), 2, "fight save", bob.id, 1)), bob.token)
            assertEquals(HttpStatusCode.OK, started.status)
            val response = use(ana, "machine")
            assertEquals(HttpStatusCode.Locked, response.status)
            assertEquals("Not while your land is under attack", problem(response))
            assertEquals(HttpStatusCode.Locked, use(ana, "accelerator").status)
            assertEquals(1, calendarOf(ana).machines)
            // the attacker's own land is not under attack
            assertEquals(HttpStatusCode.OK, use(bob, "machine").status)
        }
    }

    @Test
    fun neverPast2020() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            give(Gift(ana.id, machines = 2, accelerators = 1))
            clock.now += 1000 * day
            assertEquals(1980, calendarOf(ana).year)
            assertEquals(2020, json.decodeFromString(MyCalendar.serializer(), use(ana, "machine").bodyAsText()).year)
            val again = use(ana, "machine")
            assertEquals(HttpStatusCode.Conflict, again.status)
            assertEquals("Your calendar has reached 2020", problem(again))
            assertEquals(HttpStatusCode.Conflict, use(ana, "accelerator").status)
            assertEquals(1, calendarOf(ana).machines)
        }
    }

    @Test
    fun aSecondAcceleratorExtends() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            give(Gift(ana.id, accelerators = 2))
            val t = clock.now
            use(ana, "accelerator")
            val after = json.decodeFromString(MyCalendar.serializer(), use(ana, "accelerator").bodyAsText())
            assertEquals(t + 48 * 3_600_000L, after.acceleratorUntil)
            assertEquals(0, after.accelerators)
            clock.now += day
            assertEquals(-3970, calendarOf(ana).year)
        }
    }

    @Test
    fun aCountryFromBeforeClocksCountsFromItsChoice() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            calendarOf(ana)
            DriverManager.getConnection("jdbc:sqlite:${db.absolutePath}").use { it.createStatement().executeUpdate("DELETE FROM clocks") }
            clock.now += 10 * day
            assertEquals(-3850, calendarOf(ana).year)
        }
    }

    @Test
    fun noCalendarBeforeACountry() = testApplication {
        with(CalendarKit) {
            server()
            val token = json.decodeFromString(Login.serializer(),
                client.postJson("/online/register", """{"username":"Cleo","password":"secret1"}""").bodyAsText()).token
            val response = client.get("/online/calendar") { header("Authorization", "Bearer $token") }
            assertEquals(HttpStatusCode.Conflict, response.status)
            assertEquals(HttpStatusCode.Unauthorized, client.get("/online/calendar").status)
        }
    }

    // Research in real time (owner 2026-12-15): a research accelerator, kept and used like the calendar's
    @Test
    fun aResearchAcceleratorRunsForItsHours() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            give(Gift(ana.id, researchAccelerators = 1))
            val t = clock.now
            val after = json.decodeFromString(MyCalendar.serializer(), use(ana, "research-accelerator").bodyAsText())
            assertEquals(0, after.researchAccelerators)
            assertEquals(t + 24 * 3_600_000L, after.researchAcceleratorUntil)
            assertEquals(t, after.researchAcceleratorFrom)   // review: time before its use is never sped up
            assertEquals(0L, after.acceleratorUntil)   // the calendar's own accelerator is not started
        }
    }

    @Test
    fun aSecondResearchAcceleratorExtends() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            give(Gift(ana.id, researchAccelerators = 2))
            val t = clock.now
            use(ana, "research-accelerator")
            clock.now += 3_600_000L
            val after = json.decodeFromString(MyCalendar.serializer(), use(ana, "research-accelerator").bodyAsText())
            assertEquals(t + 48 * 3_600_000L, after.researchAcceleratorUntil)
            assertEquals(t, after.researchAcceleratorFrom)   // extending keeps the start
        }
    }

    @Test
    fun noResearchAcceleratorIsRefused() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            val response = use(ana, "research-accelerator")
            assertEquals(HttpStatusCode.Conflict, response.status)
            assertEquals("You have no research accelerators", problem(response))
        }
    }

    @Test
    fun aResearchAcceleratorWaitsWhileUnderAttack() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            val bob = player("Bob")
            give(Gift(ana.id, researchAccelerators = 1))
            clock.now += 8 * day
            val started = client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
                StartFight(ana.id, listOf(1), 2, "fight save", bob.id, 1)), bob.token)
            assertEquals(HttpStatusCode.OK, started.status)
            val response = use(ana, "research-accelerator")
            assertEquals(HttpStatusCode.Locked, response.status)
            assertEquals("Not while your land is under attack", problem(response))
            assertEquals(1, calendarOf(ana).researchAccelerators)
        }
    }

    @Test
    fun theCalendarCarriesTheResearchSettings() = testApplication {
        with(CalendarKit) {
            server()
            val calendar = calendarOf(player("Ana"))
            assertEquals(60, calendar.researchMinutes["Ancient era"])
            assertEquals(60, calendar.researchMinutes["Future era"])
            assertEquals(1440, calendar.catchUpMarginMinutes)
            assertEquals(30, calendar.lastEraDays)
            assertEquals(2, calendar.researchAcceleratorSpeed)
            assertEquals(24, calendar.researchAcceleratorHours)
        }
    }
}
