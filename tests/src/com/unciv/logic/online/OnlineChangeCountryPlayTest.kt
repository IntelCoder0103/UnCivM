package com.unciv.logic.online

import com.unciv.app.server.online.TestClock
import com.unciv.app.server.online.onlineServer
import com.unciv.app.server.online.testWorld
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.testing.GdxTestRunner
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(GdxTestRunner::class)
class OnlineChangeCountryPlayTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }

    private fun <T> ok(result: OnlineResult<T>): T {
        assertTrue("expected Ok, got $result", result is OnlineResult.Ok)
        return (result as OnlineResult.Ok).value
    }

    @Test
    fun afterAChangeTheNextSettleUploadsTheConvertedLand() = testApplication {
        onlineServer(db, testWorld(), "key", TestClock())
        val app = OnlineClient("http://localhost", "", client)
        app.token = ok(app.register("Ana", "secret1")).token
        val me = ok(app.chooseCountry("Rome"))
        val id = me.id.toString()
        val home = FightTestKit.land(id, "Rome", me.id)
        val civ = home.getCivilization(id)
        civ.units.placeUnitNearTile(civ.getCapital()!!.location, "Legion")!!
        ok(app.putLand(OnlineLands.save(home), 0))
        client.post("/online/admin/give") {
            header("X-Admin-Key", "key")
            contentType(ContentType.Application.Json)
            setBody("""{"playerId":${me.id},"gems":100}""")
        }

        assertEquals("Greece", ok(app.changeCountry("Greece")).nation)
        val settled = ok(OnlineLands.settle(app, me.id))
        assertEquals(2, settled.version)

        val stored = UncivFiles.gameInfoFromString(ok(app.land(me.id)).save).getCivilization(id)
        assertEquals("Greece", stored.civName)
        val names = stored.units.getCivUnits().map { it.name }.toList()
        assertTrue(names.toString(), "Swordsman" in names && "Legion" !in names)
        // nothing more to settle: the land is not uploaded again
        assertEquals(2, ok(OnlineLands.settle(app, me.id)).version)
    }
}
