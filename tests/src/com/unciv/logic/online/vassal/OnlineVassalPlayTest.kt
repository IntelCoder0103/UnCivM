package com.unciv.logic.online.vassal

import com.unciv.app.server.online.TestClock
import com.unciv.app.server.online.onlineServer
import com.unciv.app.server.online.testWorld
import com.unciv.logic.battle.Battle
import com.unciv.logic.battle.CityCombatant
import com.unciv.logic.battle.MapUnitCombatant
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.online.Choice
import com.unciv.logic.online.HeldLand
import com.unciv.logic.online.LandAnswer
import com.unciv.logic.online.Me
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineLandPlay
import com.unciv.logic.online.OnlineLands
import com.unciv.logic.online.OnlineResult
import com.unciv.logic.online.Player
import com.unciv.logic.online.WorldSettings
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.sql.DriverManager

@RunWith(GdxTestRunner::class)
class OnlineVassalPlayTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()

    private class Side(val client: OnlineClient, val me: Me, val player: Player) {
        val land = OnlineLandPlay(client, me.id)
        val fights = OnlineFightPlay(client, me.id)
        val vassals = OnlineVassalPlay(client, me.id)
    }

    private fun <T> ok(result: OnlineResult<T>): T {
        assertTrue("expected Ok, got $result", result is OnlineResult.Ok)
        return (result as OnlineResult.Ok).value
    }

    private suspend fun ApplicationTestBuilder.side(name: String, nation: String): Side {
        val client = OnlineClient("http://localhost", "", client)
        client.token = ok(client.register(name, "secret1")).token
        val me = ok(client.chooseCountry(nation))
        ok(client.putLand(OnlineLands.save(FightTestKit.land(me.id.toString(), nation, me.id)), 0))
        val player = ok(client.players()).players.first { it.id == me.id }
        return Side(client, me, player)
    }

    /** Ana (Rome) in the middle and Bob (Greece) next to her, past the protected week */
    private suspend fun ApplicationTestBuilder.anaAndBob(): Pair<Side, Side> = players("Ana" to "Rome", "Bob" to "Greece").let { it[0] to it[1] }

    /** Ana and Bob, and Cid (Rome) next to Ana */
    private suspend fun ApplicationTestBuilder.anaBobAndCid(): Triple<Side, Side, Side> =
        players("Ana" to "Rome", "Bob" to "Greece", "Cid" to "Rome").let { Triple(it[0], it[1], it[2]) }

    private suspend fun ApplicationTestBuilder.players(vararg named: Pair<String, String>): List<Side> {
        onlineServer(db, testWorld(), "key", clock)
        client.post("/online/admin/settings") {
            header("X-Admin-Key", "key")
            contentType(ContentType.Application.Json)
            setBody(Json.encodeToString(WorldSettings.serializer(), WorldSettings(rounds = 1)))
        }
        val sides = named.map { (name, nation) -> side(name, nation) }
        clock.now += 8 * 24 * 3_600_000L
        return sides
    }

    /** Bob attacks Ana with all his units, takes her capital with his Warrior and ends his turn: the fight ends */
    private suspend fun bobTakesAnasCapital(ana: Side, bob: Side): Choice = takeCapital(bob, ana.player)

    /** [taker] attacks [defender] with all their units, takes the capital with their Warrior and ends the turn */
    private suspend fun takeCapital(taker: Side, defender: Player): Choice {
        val takers = ok(taker.land.open())
        val units = takers.game.getCivilization(taker.me.id.toString()).units.getCivUnits().map { it.id }.toList()
        val info = ok(taker.fights.attack(defender, taker.player, units))
        val fight = ok(taker.fights.open(info.id))
        val game = fight.state.game
        val capital = game.getCivilization(defender.id.toString()).getCapital()!!
        val warrior = game.getCivilization(taker.me.id.toString()).units.getCivUnits().first { it.name == "Warrior" }
        val next = capital.getCenterTile().neighbors.first { it.isLand && !it.isImpassible() && it.getUnits().none() }
        warrior.removeFromTile()
        warrior.putInTile(next)
        warrior.currentMovement = 2f
        capital.health = 1
        Battle.attack(MapUnitCombatant(warrior), CityCombatant(capital))
        assertEquals("Ended", ok(taker.fights.endTurn(fight)).state)
        return ok(taker.vassals.ties()).choicesToMake.single()
    }

    @Test
    fun theEndingNamesTheCapitalTaker() = testApplication {
        val (ana, bob) = anaAndBob()
        val choice = bobTakesAnasCapital(ana, bob)
        assertEquals(bob.me.id, choice.takerId)
        assertEquals(ana.me.id, choice.loserId)
        assertEquals(choice, ok(ana.vassals.ties()).waitingFor)
    }

    @Test
    fun theLosersLandWaitsForTheChoice() = testApplication {
        val (ana, bob) = anaAndBob()
        val choice = bobTakesAnasCapital(ana, bob)
        val land = ok(ana.land.open())
        val answer = ana.land.upload(land, land.game)
        assertTrue("$answer", answer is LandAnswer.Waiting)
        assertEquals("Waiting for Bob to choose", (answer as LandAnswer.Waiting).message)
        ok(bob.vassals.choose(choice, "Vassal", "Greece"))
        assertEquals(LandAnswer.Stored, ana.land.upload(land, land.game))
    }

    @Test
    fun vassalLeavesTheLandsAlone() = testApplication {
        val (ana, bob) = anaAndBob()
        val choice = bobTakesAnasCapital(ana, bob)
        val before = ok(ana.client.land(ana.me.id))
        ok(bob.vassals.choose(choice, "Vassal", "Greece"))
        assertEquals(before.save, ok(ana.client.land(ana.me.id)).save)
        assertEquals(bob.me.id, ok(ana.vassals.ties()).masterId)
    }

    @Test
    fun deportBuildsBothLands() = testApplication {
        val (ana, bob) = anaAndBob()
        val anasTechs = ok(ana.land.open()).game.getCivilization(ana.me.id.toString()).tech.techsResearched.toSet()
        val choice = bobTakesAnasCapital(ana, bob)
        ok(bob.vassals.choose(choice, "Deport", "Greece"))
        val held = ok(bob.vassals.ties()).held.single()
        assertEquals(false, held.controller)
        val taken = OnlineLands.open(ok(bob.client.land(held.id)))
        val civ = taken.getCivilization(held.id.toString())
        assertEquals("Greece", civ.civName)
        assertEquals(1, civ.cities.size)
        assertTrue(taken.civilizations.none { it.civID == ana.me.id.toString() })

        val restart = OnlineLands.open(ok(ana.client.land(ana.me.id)))
        val anaNow = restart.getCivilization(ana.me.id.toString())
        assertEquals(0, anaNow.cities.size)
        assertEquals(1, anaNow.units.getCivUnits().count { it.name == "Settler" })
        assertTrue(anaNow.tech.techsResearched.containsAll(anasTechs))
        assertTrue(anaNow.units.getCivUnits().any { it.isMilitary() })
    }

    @Test
    fun theControllerPlaysATurn() = testApplication {
        val (ana, bob) = anaAndBob()
        ok(bob.vassals.choose(bobTakesAnasCapital(ana, bob), "Merge", "Greece"))
        val held = ok(bob.vassals.ties()).held.single()
        assertTrue(held.controller)
        val before = ok(bob.client.land(held.id))
        assertEquals(1, bob.vassals.runControllers())
        val after = ok(bob.client.land(held.id))
        assertEquals(before.version + 1, after.version)
        assertEquals(UncivFiles.gameInfoFromString(before.save).turns + 1, UncivFiles.gameInfoFromString(after.save).turns)
    }

    @Test
    fun aHeldLandIsPlayedByItsHolder() = testApplication {
        val (ana, bob) = anaAndBob()
        ok(bob.vassals.choose(bobTakesAnasCapital(ana, bob), "Deport", "Greece"))
        val held = ok(bob.vassals.ties()).held.single()
        assertEquals(0, bob.vassals.runControllers())
        val play = OnlineLandPlay(bob.client, bob.me.id, landId = held.id)
        val land = ok(play.open())
        land.game.nextTurn()
        assertEquals(LandAnswer.Stored, play.upload(land, land.game))
        assertEquals(2, ok(bob.client.land(held.id)).version)
        assertNotEquals(ana.me.id, held.id)
    }

    /** Puts a save no app can read in [accountId]'s land, as a broken or tampered upload would */
    private fun breakLand(accountId: Long) = DriverManager.getConnection("jdbc:sqlite:${db.absolutePath}").use { connection ->
        connection.createStatement().use { it.executeUpdate("UPDATE lands SET save = 'not a save' WHERE account_id = $accountId") }
    }

    @Test
    fun aHeldLandThatCannotBeReadIsSkipped() = testApplication {
        val (ana, bob) = anaAndBob()
        ok(bob.vassals.choose(bobTakesAnasCapital(ana, bob), "Merge", "Greece"))
        breakLand(ok(bob.vassals.ties()).held.single().id)
        assertEquals(0, bob.vassals.runControllers())
    }

    @Test
    fun aLosersLandThatCannotBeReadIsRefused() = testApplication {
        val (ana, bob) = anaAndBob()
        val choice = bobTakesAnasCapital(ana, bob)
        breakLand(ana.me.id)
        val result = bob.vassals.choose(choice, "Deport", "Greece")
        assertTrue("$result", result is OnlineResult.Refused)
        assertEquals("The taken land cannot be read", (result as OnlineResult.Refused).message)
        assertEquals(listOf(choice), ok(bob.vassals.ties()).choicesToMake)
    }

    @Test
    fun aThirdPlayerTakesATakenLand() = testApplication {
        val (ana, bob, cid) = anaBobAndCid()
        ok(bob.vassals.choose(bobTakesAnasCapital(ana, bob), "Deport", "Greece"))
        val held = ok(bob.vassals.ties()).held.single()
        val landOfAna = ok(cid.client.players()).players.first { it.id == held.id }
        val choice = takeCapital(cid, landOfAna)
        assertTrue(choice.takenLand)
        ok(cid.vassals.choose(choice, "Merge", "Rome"))
        assertTrue(ok(bob.vassals.ties()).held.isEmpty())
        assertEquals(listOf(HeldLand(held.id, true)), ok(cid.vassals.ties()).held)
        assertEquals(1, cid.vassals.runControllers())
        val land = OnlineLands.open(ok(cid.client.land(held.id)))
        assertTrue(land.getCivilization(held.id.toString()).cities.isNotEmpty())
    }
}
