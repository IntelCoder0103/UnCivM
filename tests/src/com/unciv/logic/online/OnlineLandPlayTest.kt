package com.unciv.logic.online

import com.unciv.app.server.online.TestClock
import com.unciv.app.server.online.onlineServer
import com.unciv.app.server.online.testWorld
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.logic.online.fight.OnlineFightPlay
import com.unciv.testing.GdxTestRunner
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(GdxTestRunner::class)
class OnlineLandPlayTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()

    private class Side(val client: OnlineClient, val me: Me, val player: Player) {
        val land = OnlineLandPlay(client, me.id)
        val fights = OnlineFightPlay(client, me.id)
    }

    private fun <T> ok(result: OnlineResult<T>): T {
        assertTrue("expected Ok, got $result", result is OnlineResult.Ok)
        return (result as OnlineResult.Ok).value
    }

    private suspend fun ApplicationTestBuilder.side(name: String): Side {
        val client = OnlineClient("http://localhost", "", client)
        client.token = ok(client.register(name, "secret1")).token
        val me = ok(client.chooseCountry("Rome"))
        ok(client.putLand(OnlineLands.save(FightTestKit.land(me.id.toString(), "Rome", me.id)), 0))
        val player = ok(client.players()).players.first { it.id == me.id }
        return Side(client, me, player)
    }

    /** Ana in the middle and Bob next to her, past the week new countries are protected; fights last one round */
    private suspend fun ApplicationTestBuilder.anaAndBob(): Pair<Side, Side> {
        onlineServer(db, testWorld(), "key", clock)
        client.post("/online/admin/settings") {
            header("X-Admin-Key", "key")
            contentType(ContentType.Application.Json)
            setBody(Json.encodeToString(WorldSettings.serializer(), WorldSettings(rounds = 1)))
        }
        val sides = side("Ana") to side("Bob")
        clock.now += 8 * 24 * 3_600_000L
        return sides
    }

    private fun units(land: OpenLand, side: Side) = land.game.getCivilization(side.me.id.toString()).units.getCivUnits().toList()

    /** Bob attacks Ana with all his units and the fight ends (one round) */
    private suspend fun bobAttacksAndTheFightEnds(ana: Side, bob: Side) {
        val bobs = ok(bob.land.open())
        val info = ok(bob.fights.attack(ana.player, bob.player, units(bobs, bob).map { it.id }))
        ok(bob.fights.endTurn(ok(bob.fights.open(info.id))))
        assertEquals("Ended", ok(ana.fights.endTurn(ok(ana.fights.open(info.id)))).state)
    }

    @Test
    fun aHomeUploadTellsItsBarbarians() = testApplication {
        val (ana, _) = anaAndBob()
        val land = ok(ana.land.open())
        val count = OnlineBarbarians.count(land.game)
        assertTrue(count.camps > 0)
        assertEquals(LandAnswer.Stored, ana.land.upload(land, land.game))
        val me = ok(ana.client.me())
        assertEquals(count.camps, me.campsLeft)
        assertEquals(count.units, me.barbarianUnits)
    }

    @Test
    fun aNewLandTellsItsBarbariansOnceItsCapitalStands() = testApplication {
        onlineServer(db, testWorld(), "key", clock)
        val client = OnlineClient("http://localhost", "", client)
        client.token = ok(client.register("Ana", "secret1")).token
        val me = ok(client.chooseCountry("Rome"))
        val land = ok(OnlineLands.ensureMyLand(client, me))
        // only a Settler: nothing told, so the land counts as still clearing
        assertEquals(-1, ok(client.me()).campsLeft)
        val game = OnlineLands.open(land)
        com.unciv.logic.online.fight.StarterLand.foundCapital(game, me.id.toString())
        ok(client.putLand(OnlineLands.save(game), land.version, barbarians = OnlineBarbarians.report(game)))
        assertTrue(ok(client.me()).campsLeft > 0)
    }

    @Test
    fun nextTurnIsStored() = testApplication {
        val (ana, _) = anaAndBob()
        val land = ok(ana.land.open())
        land.game.nextTurn()
        assertEquals(LandAnswer.Stored, ana.land.upload(land, land.game))
        assertEquals(2, land.version)
        val stored = ok(ana.client.land(ana.me.id))
        assertEquals(2, stored.version)
        assertEquals(1, UncivFiles.gameInfoFromString(stored.save).turns)
    }

    @Test
    fun secondDeviceIsRefused() = testApplication {
        val (ana, _) = anaAndBob()
        val phone = ok(ana.land.open())
        val tablet = ok(ana.land.open())
        phone.game.nextTurn()
        assertEquals(LandAnswer.Stored, ana.land.upload(phone, phone.game))
        tablet.game.nextTurn()
        tablet.game.nextTurn()
        assertEquals(LandAnswer.MovedOn, ana.land.upload(tablet, tablet.game))
        assertEquals(1, UncivFiles.gameInfoFromString(ok(ana.client.land(ana.me.id)).save).turns)
    }

    @Test
    fun underAttackIsRefused() = testApplication {
        val (ana, bob) = anaAndBob()
        val land = ok(ana.land.open())
        val bobs = ok(bob.land.open())
        ok(bob.fights.attack(ana.player, bob.player, units(bobs, bob).map { it.id }))
        land.game.nextTurn()
        assertEquals(LandAnswer.UnderAttack, ana.land.upload(land, land.game))
        // the land stays as the fight started from it
        assertEquals(0, UncivFiles.gameInfoFromString(ok(ana.client.land(ana.me.id)).save).turns)
    }

    @Test
    fun deliveryArrivesWhileOpen() = testApplication {
        val (ana, bob) = anaAndBob()
        val info = ok(bob.fights.attack(ana.player, bob.player, units(ok(bob.land.open()), bob).map { it.id }))
        ok(bob.fights.endTurn(ok(bob.fights.open(info.id))))
        // opened while the fight runs: the sent units are not in it
        val land = ok(bob.land.open())
        val atHome = units(land, bob).size
        assertEquals("Ended", ok(ana.fights.endTurn(ok(ana.fights.open(info.id)))).state)
        val arrived = ok(bob.land.newDeliveries(land))
        assertEquals(1, arrived.size)
        bob.land.addDeliveries(land, land.game, arrived)
        assertEquals(emptyList<Delivery>(), ok(bob.land.newDeliveries(land)))
        assertTrue(units(land, bob).size > atHome)
        assertEquals(LandAnswer.Stored, bob.land.upload(land, land.game))
        val stored = ok(bob.client.land(bob.me.id))
        assertEquals(emptyList<Delivery>(), stored.deliveries)
        assertEquals(emptyList<Int>(), stored.away)
        assertEquals(units(land, bob).size, units(ok(bob.land.open()), bob).size)
    }

    @Test
    fun sendingUnitsMakesAnOpenLandOutOfDate() = testApplication {
        val (ana, bob) = anaAndBob()
        val land = ok(bob.land.open())
        ok(bob.fights.attack(ana.player, bob.player, units(land, bob).map { it.id }))
        land.game.nextTurn()
        // uploading it would bring the sent units back
        assertEquals(LandAnswer.MovedOn, bob.land.upload(land, land.game))
    }

    @Test
    fun aLandOpenedAfterTheFightHasEachSurvivorOnce() = testApplication {
        val (ana, bob) = anaAndBob()
        val names = units(ok(bob.land.open()), bob).map { it.name }.sorted()
        bobAttacksAndTheFightEnds(ana, bob)
        val land = ok(bob.land.open())
        assertTrue(units(land, bob).size <= names.size)
        assertEquals(LandAnswer.Stored, bob.land.upload(land, land.game))
        assertEquals(units(land, bob).size, units(ok(bob.land.open()), bob).size)
        assertEquals(emptyList<Int>(), ok(bob.client.land(bob.me.id)).away)
    }

    @Test
    fun aDeliveryAddedAfterTheSaveIsNotSettledByIt() = testApplication {
        val (ana, bob) = anaAndBob()
        val info = ok(bob.fights.attack(ana.player, bob.player, units(ok(bob.land.open()), bob).map { it.id }))
        ok(bob.fights.endTurn(ok(bob.fights.open(info.id))))
        val land = ok(bob.land.open())
        assertEquals("Ended", ok(ana.fights.endTurn(ok(ana.fights.open(info.id)))).state)
        // saved for sending, then the survivors come home before it goes out
        val save = land.saveOf(land.game)
        bob.land.addDeliveries(land, land.game, ok(bob.land.newDeliveries(land)))
        assertEquals(LandAnswer.Stored, bob.land.uploadSaved(land, save))
        // the stored land does not hold them, so the delivery still waits
        assertEquals(1, ok(bob.client.land(bob.me.id)).deliveries.size)
        assertEquals(LandAnswer.Stored, bob.land.upload(land, land.game))
        assertEquals(emptyList<Delivery>(), ok(bob.client.land(bob.me.id)).deliveries)
    }

    @Test
    fun anOlderSaveNeverOverwritesANewerOne() = testApplication {
        val (ana, _) = anaAndBob()
        val land = ok(ana.land.open())
        // the land is sent while leaving, and a Next turn played meanwhile is sent first
        val older = land.saveOf(land.game)
        land.game.nextTurn()
        val newer = land.saveOf(land.game)
        assertEquals(LandAnswer.Stored, ana.land.uploadSaved(land, newer))
        assertEquals(LandAnswer.Superseded, ana.land.uploadSaved(land, older))
        assertEquals(1, UncivFiles.gameInfoFromString(ok(ana.client.land(ana.me.id)).save).turns)
    }

    /** Research in real time: an opened land has my calendar's pace and the server's time, and its clock starts there */
    @Test
    fun settingTheCalendarInstallsThePace() = testApplication {
        val (ana, _) = anaAndBob()
        val land = ok(ana.land.open())
        assertTrue(land.game.researchPace != null)
        val serverTime = land.serverTime!!
        assertTrue(land.game.researchClock >= clock.now)
        assertTrue(serverTime.now() >= clock.now)
    }
}
