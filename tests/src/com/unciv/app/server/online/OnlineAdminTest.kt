package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OnlineAdminTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()
    private val day = CalendarKit.day

    private fun ApplicationTestBuilder.server() = onlineServer(db, testWorld(), CalendarKit.key, clock)

    private suspend fun ApplicationTestBuilder.players(): List<AdminPlayer> = with(CalendarKit) {
        json.decodeFromString(ListSerializer(AdminPlayer.serializer()), admin("players").bodyAsText())
    }

    @Test
    fun adminCallsNeedTheKey() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            assertEquals(HttpStatusCode.Forbidden, admin("players", withKey = false).status)
            assertEquals(HttpStatusCode.Forbidden, admin("give", """{"machines":1}""", withKey = false).status)
            assertEquals(HttpStatusCode.Forbidden, admin("lands/${ana.id}/reset", "", withKey = false).status)
            assertEquals(HttpStatusCode.Forbidden, admin("settings", "{}", withKey = false).status)
            assertEquals(0, calendarOf(ana).machines)
        }
    }

    @Test
    fun aSettingsChangeKeepsTheYearReached() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            clock.now += 10 * day
            assertEquals(-3850, calendarOf(ana).year)
            val faster = WorldSettings().let { it.copy(calendar = listOf(it.calendar[0].copy(yearsPerDay = 30)) + it.calendar.drop(1)) }
            assertEquals(HttpStatusCode.OK, saveSettings(faster).status)
            assertEquals(-3850, calendarOf(ana).year)
            clock.now += day
            assertEquals(-3820, calendarOf(ana).year)
        }
    }

    @Test
    fun aSettingsChangeKeepsARunningAccelerator() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            give(Gift(ana.id, accelerators = 1))
            use(ana, "accelerator")
            clock.now += day / 2
            assertEquals(-3985, calendarOf(ana).year)
            // a shorter day from now on: the accelerator still runs for its remaining half day of real time
            saveSettings(WorldSettings(dayMinutes = 720))
            assertEquals(-3985, calendarOf(ana).year)
            clock.now += day / 2
            assertEquals(-3955, calendarOf(ana).year)
        }
    }

    @Test
    fun brokenSettingsAreRefused() = testApplication {
        with(CalendarKit) {
            server()
            val good = WorldSettings()
            val gap = good.copy(calendar = listOf(CalendarRow(-4000, -2500, 15), CalendarRow(-2000, 2020, 10)))
            val noSpeed = good.copy(calendar = listOf(CalendarRow(-4000, 2020, 0)))
            val lateEra = good.copy(eraYears = good.eraYears + ("Future era" to 3000))
            val backwards = good.copy(calendar = listOf(CalendarRow(2020, -4000, 10)))
            for (broken in listOf(gap, noSpeed, lateEra, backwards, good.copy(calendar = emptyList()), good.copy(dayMinutes = 0),
                good.copy(machineYears = 0), good.copy(acceleratorSpeed = 1), good.copy(acceleratorHours = 0)))
                assertEquals(broken.toString(), HttpStatusCode.BadRequest, saveSettings(broken).status)
            assertEquals(HttpStatusCode.OK, saveSettings(good.copy(dayMinutes = 1)).status)
        }
    }

    @Test
    fun brokenVassalSettingsAreRefused() = testApplication {
        with(CalendarKit) {
            server()
            for (broken in listOf(WorldSettings(vassalLockMinutes = 0), WorldSettings(choiceMinutes = 0)))
                assertEquals(broken.toString(), HttpStatusCode.BadRequest, saveSettings(broken).status)
            assertEquals(HttpStatusCode.OK, saveSettings(WorldSettings(vassalLockMinutes = 1, choiceMinutes = 1)).status)
        }
    }

    @Test
    fun brokenPart2SettingsAreRefused() = testApplication {
        with(CalendarKit) {
            server()
            for (broken in listOf(WorldSettings(maxTributePercent = -1), WorldSettings(maxTributePercent = 101),
                WorldSettings(supportArmies = 0), WorldSettings(supportArmies = 51), WorldSettings(supportMinutes = 0),
                WorldSettings(supportMinutes = 10_001), WorldSettings(techGemCost = -1), WorldSettings(techGemCost = 100_001)))
                assertEquals(broken.toString(), HttpStatusCode.BadRequest, saveSettings(broken).status)
            assertEquals(HttpStatusCode.OK, saveSettings(WorldSettings(maxTributePercent = 100, supportArmies = 50,
                supportMinutes = 10_000, techGemCost = 0, freeItems = false)).status)
        }
    }

    @Test
    fun theAdminGivesResearchAccelerators() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            player("Bob")
            give(Gift(ana.id, researchAccelerators = 3))
            assertEquals(listOf(3, 0), players().sortedBy { it.username }.map { it.researchAccelerators })
            assertEquals(HttpStatusCode.BadRequest, give(Gift(ana.id, researchAccelerators = -1)).status)
        }
    }

    @Test
    fun giftsGoToOneOrEveryone() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            val bob = player("Bob")
            give(Gift(ana.id, machines = 2))
            give(Gift(null, accelerators = 1, machines = 1))
            assertEquals(3, calendarOf(ana).machines)
            assertEquals(1, calendarOf(bob).machines)
            assertEquals(1, calendarOf(bob).accelerators)
            assertEquals(HttpStatusCode.NotFound, give(Gift(999, machines = 1)).status)
            assertEquals(HttpStatusCode.BadRequest, give(Gift(ana.id, machines = -1)).status)
            give(Gift(ana.id, gems = 30))
            assertEquals(30, calendarOf(ana).gems)
            assertEquals(HttpStatusCode.BadRequest, give(Gift(ana.id, gems = 1001)).status)
        }
    }

    @Test
    fun playersListShowsYearsAndStocks() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            player("Bob")
            give(Gift(ana.id, machines = 1))
            use(ana, "machine")
            val listed = players()
            assertEquals(listOf("Ana", "Bob"), listed.map { it.username })
            assertEquals(-3900, listed[0].year)
            assertEquals(-4000, listed[1].year)
            assertEquals(0, listed[0].machines)
            assertTrue(listed.none { it.inFight })
        }
    }

    @Test
    fun resetDuringAFightIsRefused() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            val bob = player("Bob")
            clock.now += 8 * day
            client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
                StartFight(ana.id, listOf(1), 2, "fight save", bob.id, 1)), bob.token)
            assertTrue(players().all { it.inFight })
            for (p in listOf(ana, bob)) {
                val response = admin("lands/${p.id}/reset", "")
                assertEquals(HttpStatusCode.Conflict, response.status)
                assertEquals("${p.me.username} is in a fight", problem(response))
            }
        }
    }

    @Test
    fun resetDeletesTheLandAndItsAwayUnits() = testApplication {
        with(CalendarKit) {
            server()
            val ana = player("Ana")
            give(Gift(ana.id, machines = 1))
            assertEquals(HttpStatusCode.OK, admin("lands/${ana.id}/reset", "").status)
            assertEquals(HttpStatusCode.NotFound, client.get("/online/lands/${ana.id}").status)
            assertEquals(1, calendarOf(ana).machines)
            assertEquals(HttpStatusCode.NotFound, admin("lands/999/reset", "").status)
        }
    }

    @Test
    fun theAdminPageIsServed() = testApplication {
        server()
        val response = client.get("/admin")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(ContentType.Text.Html, response.contentType()?.withoutParameters())
        val page = response.bodyAsText()
        for (part in listOf("id=\"key\"", "/online/admin/settings", "/online/admin/give", "/online/admin/players", "/reset"))
            assertTrue(part, part in page)
    }

    @Test
    fun everySettingHasAnInput() = testApplication {
        server()
        val page = client.get("/admin").bodyAsText()
        val lists = setOf("calendar", "eraYears", "techEras", "researchMinutes")
        val descriptor = WorldSettings.serializer().descriptor
        for (field in (0 until descriptor.elementsCount).map { descriptor.getElementName(it) }.filter { it !in lists })
            assertTrue(field, "id=\"$field\"" in page)
        assertTrue("allGems" in page && "gems:" in page)
        // minutes per research turn sit in the era table, one input per era
        assertTrue("s.researchMinutes[tr.dataset.era]" in page && "allResearch" in page && "researchAccelerators:" in page)
    }
}
