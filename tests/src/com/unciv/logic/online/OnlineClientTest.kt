package com.unciv.logic.online

import com.unciv.app.server.online.onlineServer
import com.unciv.json.json
import com.unciv.logic.files.MapSaver
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.logic.online.world.OnlineWorldMaker
import com.unciv.models.metadata.GameSettings
import com.unciv.testing.GdxTestRunner
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(GdxTestRunner::class)
class OnlineClientTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }

    companion object {
        /** A real world, made once for the class */
        private val worldFile: File by lazy {
            File.createTempFile("world", ".json").apply { deleteOnExit(); writeText(OnlineWorldMaker.toJson(OnlineWorldMaker.make(2L))) }
        }
    }

    private fun ApplicationTestBuilder.onlineClient(token: String = "") = OnlineClient("http://localhost", token, client)

    private fun <T> ok(result: OnlineResult<T>): T {
        assertTrue("expected Ok, got $result", result is OnlineResult.Ok)
        return (result as OnlineResult.Ok).value
    }

    @Test
    fun registerLoginAndMe() = testApplication {
        onlineServer(db, worldFile)
        val online = onlineClient()
        ok(online.register("Ana", "secret1"))
        online.token = ok(online.login("Ana", "secret1")).token
        assertEquals(Me("Ana", id = 1), ok(online.me()))
    }

    @Test
    fun chooseCountryAndSeePlayers() = testApplication {
        onlineServer(db, worldFile)
        val ana = onlineClient(ok(onlineClient().register("Ana", "secret1")).token)
        val bob = onlineClient(ok(onlineClient().register("Bob", "secret1")).token)
        assertEquals(25, ok(ana.nations()).size)
        assertEquals("Rome", ok(ana.chooseCountry("Rome")).nation)
        assertEquals("Rome", ok(bob.chooseCountry("Rome")).nation)
        assertEquals(listOf("Ana", "Bob"), ok(ana.players()).players.map { it.username })
    }

    @Test
    fun worldMapParsesAsATileMap() = testApplication {
        onlineServer(db, worldFile)
        val map = MapSaver.mapFromSavedString(ok(onlineClient().worldMap()))
        assertTrue(map.tileList.size > 4000)
    }

    @Test
    fun refusalCarriesTheServerMessage() = testApplication {
        onlineServer(db, worldFile)
        ok(onlineClient().register("Ana", "secret1"))
        val again = onlineClient().register("ana", "secret1")
        assertTrue(again is OnlineResult.Refused)
        assertEquals(409, (again as OnlineResult.Refused).status)
        assertEquals("That name is taken", again.message)
    }

    @Test
    fun unknownTokenMeansLoggedOut() = testApplication {
        onlineServer(db, worldFile)
        val result = onlineClient("made-up").me()
        assertTrue(result is OnlineResult.Refused && result.status == 401)
    }

    @Test
    fun downServerIsNoConnection() = runBlocking {
        val result = OnlineClient("http://localhost:1").me()
        assertTrue("got $result", result is OnlineResult.NoConnection)
    }

    @Test
    fun settingsKeepTheLogin() {
        val settings = GameSettings()
        settings.online.serverUrl = "http://example.test:18080"
        settings.online.username = "Ana"
        settings.online.token = "abc"
        val read = json().fromJson(GameSettings::class.java, json().toJson(settings))
        assertEquals("http://example.test:18080", read.online.serverUrl)
        assertEquals("Ana", read.online.username)
        assertEquals("abc", read.online.token)
        assertEquals("http://localhost:18080", GameSettings().online.serverUrl)
    }

    @Test
    fun unexpectedAnswerIsNoConnection() = testApplication {
        // A Wi-Fi login page or a wrong address can answer 200 with a web page
        application { routing { get("/online/me") { call.respondText("<html>Sign in to the Wi-Fi</html>") } } }
        val result = onlineClient("abc").me()
        assertTrue("got $result", result is OnlineResult.NoConnection)
    }

    @Test
    fun starterLandMadeOnceForMyCountry() = testApplication {
        onlineServer(db, worldFile)
        val ana = onlineClient(ok(onlineClient().register("Ana", "secret1")).token)
        val me = ok(ana.chooseCountry("Rome"))
        val first = ok(OnlineLands.ensureMyLand(ana, me))
        val second = ok(OnlineLands.ensureMyLand(ana, me))
        assertEquals(1, first.version)
        assertEquals(1, second.version)
        val land = OnlineLands.open(second)
        assertEquals(4, land.getCivilization(me.id.toString()).units.getCivUnits().count()) // a Settler and 3 fighters
    }
}
