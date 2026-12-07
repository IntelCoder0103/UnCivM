package com.unciv.logic.online

import com.unciv.app.server.online.TestClock
import com.unciv.app.server.online.onlineServer
import com.unciv.app.server.online.testWorld
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.testing.GdxTestRunner
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(GdxTestRunner::class)
class OnlineCalendarPlayTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()

    private fun <T> ok(result: OnlineResult<T>): T {
        assertTrue("expected Ok, got $result", result is OnlineResult.Ok)
        return (result as OnlineResult.Ok).value
    }

    /** Ana with her land on the server, and her app's land play */
    private suspend fun ApplicationTestBuilder.ana(): Pair<Me, OnlineLandPlay> {
        onlineServer(db, testWorld(), "key", clock)
        val client = OnlineClient("http://localhost", "", client)
        client.token = ok(client.register("Ana", "secret1")).token
        val me = ok(client.chooseCountry("Rome"))
        ok(OnlineLands.ensureMyLand(client, me))
        return me to OnlineLandPlay(client, me.id)
    }

    private suspend fun ApplicationTestBuilder.admin(path: String, body: String = "") = client.post("/online/admin/$path") {
        header("X-Admin-Key", "key")
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    @Test
    fun anOpenedLandCarriesTheGate() = testApplication {
        val (_, play) = ana()
        val land = ok(play.open())
        assertEquals(-4000, land.calendar!!.year)
        assertEquals(-4000, land.game.techGate!!.year)
        val civ = land.game.getCivilization(land.game.civilizations.first { it.isMajorCiv }.civID)
        assertTrue(civ.tech.canBeResearched("Pottery"))
        civ.tech.addTechnology("Writing", false)
        assertFalse(civ.tech.canBeResearched("Philosophy"))
    }

    @Test
    fun aResetLandOpensAsAStarterLand() = testApplication {
        val (me, play) = ana()
        val land = ok(play.open())
        land.game.nextTurn()
        assertEquals(LandAnswer.Stored, play.upload(land, land.game))
        assertEquals(HttpStatusCode.OK, admin("lands/${me.id}/reset").status)
        land.game.nextTurn()
        assertEquals(LandAnswer.MovedOn, play.upload(land, land.game))
        val fresh = ok(play.open())
        assertEquals(1, fresh.version)
        assertEquals(0, fresh.game.turns)
        assertEquals(-4000, fresh.game.techGate!!.year)
    }

    @Test
    fun usingAMachineMovesTheGate() = testApplication {
        val (me, play) = ana()
        admin("give", """{"playerId":${me.id},"machines":1}""")
        val land = ok(play.open())
        assertEquals(1, land.calendar!!.machines)
        val after = ok(play.useTimeMachine(land))
        assertEquals(-3900, after.year)
        assertEquals(after, land.calendar)
        assertEquals(-3900, land.game.techGate!!.year)
        val refused = play.useTimeMachine(land)
        assertTrue(refused is OnlineResult.Refused && refused.message == "You have no time machines")
        assertEquals(-3900, land.game.techGate!!.year)
    }

    @Test
    fun aRefreshBringsTheCalendarOn() = testApplication {
        val (_, play) = ana()
        val land = ok(play.open())
        clock.now += 100 * 86_400_000L
        assertEquals(-2500, ok(play.refreshCalendar(land)).year)
        assertEquals(-2500, land.game.techGate!!.year)
    }
}
