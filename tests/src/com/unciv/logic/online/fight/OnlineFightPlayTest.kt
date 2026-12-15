package com.unciv.logic.online.fight

import com.unciv.app.server.online.OnlineStore
import com.unciv.app.server.online.TestClock
import com.unciv.app.server.online.onlineServer
import com.unciv.app.server.online.testWorld
import com.unciv.logic.online.Me
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.Delivery
import com.unciv.logic.online.OnlineLands
import com.unciv.logic.online.OnlineResult
import com.unciv.logic.online.Player
import com.unciv.logic.online.WorldSettings
import com.unciv.testing.GdxTestRunner
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.uri
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(GdxTestRunner::class)
class OnlineFightPlayTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()
    /** Runs once, on the server, before the next fight turn upload is handled */
    @Volatile private var beforeTurnUpload: (() -> Unit)? = null

    /** A registered player with a country and a starter land: Ana gets the middle hex, the others touch her */
    private class Side(val client: OnlineClient, val me: Me) {
        val play = OnlineFightPlay(client, me.id)
        lateinit var player: Player
    }

    private fun <T> ok(result: OnlineResult<T>): T {
        assertTrue("expected Ok, got $result", result is OnlineResult.Ok)
        return (result as OnlineResult.Ok).value
    }

    private suspend fun ApplicationTestBuilder.side(name: String): Side {
        val client = OnlineClient("http://localhost", "", client)
        client.token = ok(client.register(name, "secret1")).token
        val me = ok(client.chooseCountry("Rome"))
        // a cached starter land, as OnlineLands.ensureMyLand would make it
        ok(client.putLand(OnlineLands.save(FightTestKit.land(me.id.toString(), "Rome", me.id)), 0))
        return Side(client, me)
    }

    /** Ana, Bob and Carl, past the week new countries are protected */
    private suspend fun ApplicationTestBuilder.three(adminKey: String? = null): List<Side> {
        onlineServer(db, testWorld(), adminKey, clock)
        application {
            intercept(ApplicationCallPipeline.Plugins) {
                if (call.request.uri.endsWith("/turn")) {
                    beforeTurnUpload?.invoke()
                    beforeTurnUpload = null
                }
            }
        }
        val sides = listOf(side("Ana"), side("Bob"), side("Carl"))
        val players = ok(sides[0].client.players()).players.associateBy { it.id }
        for (side in sides) side.player = players[side.me.id]!!
        clock.now += 8 * 24 * 3_600_000L
        return sides
    }

    private suspend fun landUnits(side: Side) =
        OnlineLands.open(ok(side.client.land(side.me.id))).getCivilization(side.me.id.toString()).units.getCivUnits().toList()

    private suspend fun allUnitIds(side: Side) = landUnits(side).map { it.id }

    private suspend fun ApplicationTestBuilder.oneRound(key: String) {
        client.post("/online/admin/settings") {
            header("X-Admin-Key", key)
            contentType(ContentType.Application.Json)
            setBody(Json.encodeToString(WorldSettings.serializer(), WorldSettings(rounds = 1)))
        }
    }

    @Test
    fun aLandWithoutACapitalCannotBeAttacked() = testApplication {
        val (ana, bob) = three()
        // Bob has only his Settler: he has not founded his capital
        ok(bob.client.putLand(OnlineLands.save(StarterLand.create("Rome", bob.me.id.toString(), bob.me.id)), 1))
        val result = ana.play.attack(bob.player, ana.player, allUnitIds(ana))
        assertTrue("$result", result is OnlineResult.Refused && result.message == "[Bob] has not founded a capital yet")
    }

    @Test
    fun theResultNamesTheCapitalTaker() {
        val result = FightResult(FightOutcome.AttackersWon, "2", capitalTaken = true)
        val text = OnlineFightPlay(OnlineClient("http://localhost"), 1).resultText(result, mapOf("2" to "Bob"))
        assertEquals("The attackers won.\nThe capital fell to Bob, who chooses: vassal, deport or merge.", text)
    }

    @Test
    fun attackStartsAFightOnTheServer() = testApplication {
        val (ana, bob) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        assertEquals(ana.me.id, info.defenderId)
        assertEquals(bob.me.id, info.currentPlayer)
        val fight = ok(bob.client.fight(info.id))
        val state = FightState.fromSaveString(fight.save)
        assertEquals(listOf(bob.me.id.toString()), state.attackerIds)
        // Warriors and the Archer went; Bob's land shows them away
        assertEquals(3, ok(bob.client.land(bob.me.id)).away.size)
        assertEquals(0, landUnits(bob).size)
    }

    @Test
    fun turnsPassBetweenTwoApps() = testApplication {
        val (ana, bob) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        val bobsTurn = ok(bob.play.open(info.id))
        assertEquals(bobsTurn.state.version, bobsTurn.state.begunVersion)
        val after = ok(bob.play.endTurn(bobsTurn))
        assertEquals(ana.me.id, after.currentPlayer)
        assertEquals(2, after.version)
        val anasTurn = ok(ana.play.open(info.id))
        assertEquals(ana.me.id.toString(), anasTurn.state.currentPlayerId())
        assertEquals(anasTurn.state.version, anasTurn.state.begunVersion)
        // Bob's old copy is refused
        val again = bob.play.endTurn(bobsTurn)
        assertTrue("$again", again is OnlineResult.Refused && again.status == 409)
    }

    @Test
    fun joinDuringAFightEntersNextRound() = testApplication {
        val (ana, bob, carl) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        ok(bob.play.endTurn(ok(bob.play.open(info.id))))
        ok(carl.play.join(info, ana.player, carl.player, FightRole.Attacker, allUnitIds(carl)))
        assertEquals(1, ok(ana.client.fight(info.id)).pendingJoins.size)
        val after = ok(ana.play.endTurn(ok(ana.play.open(info.id))))
        assertEquals(bob.me.id, after.currentPlayer)
        assertEquals(listOf("Defender", "Attacker", "Attacker"), after.players.map { it.role })
        val fight = ok(bob.client.fight(info.id))
        assertEquals(0, fight.pendingJoins.size)
        val state = FightState.fromSaveString(fight.save)
        assertEquals(2, state.round)
        assertEquals(listOf(bob, carl, ana).map { it.me.id.toString() }, state.turnOrder())
        assertEquals(3, ok(carl.client.land(carl.me.id)).away.size)
    }

    @Test
    fun aJoinThatCannotBeReadChangesNoOtherJoin() = testApplication {
        val (ana, bob, carl) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        ok(bob.play.endTurn(ok(bob.play.open(info.id))))
        ok(carl.play.join(info, ana.player, carl.player, FightRole.Attacker, allUnitIds(carl)))
        // Dan joins before his land is on the server
        val dan = OnlineClient("http://localhost", "", client)
        dan.token = ok(dan.register("Dan", "secret1")).token
        val danMe = ok(dan.chooseCountry("Rome"))
        val danLand = FightTestKit.land(danMe.id.toString(), "Rome", danMe.id)
        ok(dan.joinFight(info.id, com.unciv.logic.online.JoinFight("Attacker", 2,
            FightTestKit.unitIds(danLand, danMe.id.toString()))))
        val anasTurn = ok(ana.play.open(info.id))
        val refused = ana.play.endTurn(anasTurn)
        assertTrue("$refused", refused is OnlineResult.Refused && refused.status == 404)
        ok(dan.putLand(OnlineLands.save(danLand), 0))
        ok(ana.play.endTurn(anasTurn))
        val state = FightState.fromSaveString(ok(bob.client.fight(info.id)).save)
        assertTrue(carl.me.id.toString() in state.attackerIds)
        assertEquals(3, ok(carl.client.land(carl.me.id)).away.size)
    }

    @Test
    fun absentPlayersTurnIsPlayedByAnotherApp() = testApplication {
        val (ana, bob) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        val bobsTurn = ok(bob.play.open(info.id))
        clock.now += 121_000
        val late = ok(ana.play.open(info.id))
        val after = ok(ana.play.playLateTurn(late))
        assertEquals(ana.me.id, after.currentPlayer)
        assertEquals(2, after.version)
        val again = bob.play.endTurn(bobsTurn)
        assertTrue("$again", again is OnlineResult.Refused && again.status == 409)
    }

    /** Bob attacks Ana, who never looks: her first turn runs out and Bob's app plays it */
    private suspend fun ApplicationTestBuilder.anaAway(): Triple<Side, Side, Long> {
        val (ana, bob) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        ok(bob.play.endTurn(ok(bob.play.open(info.id))))
        clock.now += 121_000
        val after = ok(bob.play.playLateTurn(ok(bob.play.open(info.id))))
        assertEquals(bob.me.id, after.currentPlayer)
        return Triple(ana, bob, info.id)
    }

    @Test
    fun anAbsentPlayersTurnsArePlayedAtOnce() = testApplication {
        val (_, bob, id) = anaAway()
        val after = ok(bob.play.endTurn(ok(bob.play.open(id))))
        assertEquals(bob.me.id, after.currentPlayer)
        assertEquals(3, after.round)
    }

    /** [land] becomes a land taken by [holder] and run by the computer: nobody ever opens its fights */
    private fun takenLand(land: Side, holder: Side) =
        java.sql.DriverManager.getConnection("jdbc:sqlite:${db.absolutePath}").use {
            it.createStatement().executeUpdate("INSERT INTO held_lands (land_id, holder_id, controller) VALUES (${land.me.id}, ${holder.me.id}, 1)")
        }

    @Test
    fun aTakenLandsTurnIsPlayedRightAfterMine() = testApplication {
        val (ana, bob, carl) = three()
        takenLand(ana, carl)
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        val after = ok(bob.play.endTurn(ok(bob.play.open(info.id))))
        // no wait for a land nobody plays: its turn went up with mine
        assertEquals(bob.me.id, after.currentPlayer)
        assertEquals(2, after.round)
    }

    @Test
    fun aTakenLandsWaitingTurnIsPlayedBeforeItsDeadline() = testApplication {
        val (ana, bob, carl) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        ok(bob.play.endTurn(ok(bob.play.open(info.id))))
        // the land is taken while its turn waits, as in a fight that began before this fix
        takenLand(ana, carl)
        val waiting = ok(bob.play.open(info.id))
        assertTrue(waiting.answersAtOnce())
        val after = ok(bob.play.playLateTurn(waiting))
        assertEquals(bob.me.id, after.currentPlayer)
    }

    @Test
    fun aPlayersTurnStillWaitsForTheirDeadline() = testApplication {
        val (ana, bob) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        ok(bob.play.endTurn(ok(bob.play.open(info.id))))
        val waiting = ok(bob.play.open(info.id))
        assertTrue(!waiting.answersAtOnce())
        val early = bob.play.playLateTurn(waiting)
        assertTrue("$early", early is OnlineResult.Refused && early.status == 403)
    }

    @Test
    fun aPlayerWhoComesBackPlaysAgain() = testApplication {
        val (ana, bob, id) = anaAway()
        clock.now += 1_000
        ok(ana.play.open(id))
        val after = ok(bob.play.endTurn(ok(bob.play.open(id))))
        assertEquals(ana.me.id, after.currentPlayer)
    }

    @Test
    fun wholeFightEndsWithTheDefendersLandWrittenAndADelivery() = testApplication {
        val (ana, bob) = three(adminKey = "key")
        oneRound("key")
        val names = landUnits(bob).map { it.name }.sorted()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        val bobsTurn = ok(bob.play.open(info.id))
        val lost = bobsTurn.state.game.getCivilization(bob.me.id.toString()).units.getCivUnits().first { it.name == "Archer" }
        lost.destroy()
        ok(bob.play.endTurn(bobsTurn))
        val ended = ok(ana.play.endTurn(ok(ana.play.open(info.id))))
        assertEquals("Ended", ended.state)
        assertNotNull(ended.result)
        assertTrue(ended.result!!, ended.result!!.startsWith("The defence won"))
        val land = ok(bob.client.land(bob.me.id))
        assertEquals(2, land.version) // moved on when his units left; not written: his survivors wait as a delivery
        assertEquals(1, land.deliveries.size)
        assertEquals(names - "Archer", landUnits(bob).map { it.name }.sorted())
        ok(OnlineLands.settle(bob.client, bob.me.id))
        val settled = ok(bob.client.land(bob.me.id))
        assertEquals(3, settled.version)
        assertEquals(emptyList<Delivery>(), settled.deliveries)
        assertEquals(emptyList<Int>(), settled.away)
        assertEquals(names - "Archer", landUnits(bob).map { it.name }.sorted())
        assertEquals(2, ok(ana.client.land(ana.me.id)).version)
    }

    @Test
    fun endingKeepsUnitsAwayInAnotherFight() = testApplication {
        val (ana, bob, carl) = three(adminKey = "key")
        oneRound("key")
        val (first, second) = allUnitIds(bob)
        val onAna = ok(bob.play.attack(ana.player, bob.player, listOf(first)))
        ok(bob.play.attack(carl.player, bob.player, listOf(second)))
        ok(bob.play.endTurn(ok(bob.play.open(onAna.id))))
        assertEquals("Ended", ok(ana.play.endTurn(ok(ana.play.open(onAna.id)))).state)
        // the unit in the fight on Carl's land is still Bob's, and still away; the first waits for its delivery
        val land = ok(bob.client.land(bob.me.id))
        assertEquals(listOf(first, second).sorted(), land.away)
        val saved = OnlineLands.open(land.copy(away = emptyList(), deliveries = emptyList())).getCivilization(bob.me.id.toString())
        assertTrue(saved.units.getCivUnits().any { it.id == second })
        ok(OnlineLands.settle(bob.client, bob.me.id))
        assertEquals(listOf(second), ok(bob.client.land(bob.me.id)).away)
    }

    @Test
    fun endingRetriesAfterALandChanged() = testApplication {
        val (ana, bob) = three(adminKey = "key")
        oneRound("key")
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        ok(bob.play.endTurn(ok(bob.play.open(info.id))))
        // Ana's land changes once (an admin reset), while her app is sending the ending
        var changed = false
        beforeTurnUpload = {
            val store = OnlineStore(db)
            val land = store.land(ana.me.id)!!
            changed = store.putLand(ana.me.id, land.save, land.version)
        }
        val ended = ok(ana.play.endTurn(ok(ana.play.open(info.id))))
        assertEquals("Ended", ended.state)
        assertTrue(changed)
        assertEquals(3, ok(ana.client.land(ana.me.id)).version)
    }

    @Test
    fun attackSettlesMyDeliveriesFirst() = testApplication {
        val (ana, bob, carl) = three(adminKey = "key")
        oneRound("key")
        val onAna = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        ok(bob.play.endTurn(ok(bob.play.open(onAna.id))))
        assertEquals("Ended", ok(ana.play.endTurn(ok(ana.play.open(onAna.id)))).state)
        // the survivors are only in the delivery, yet Bob can send them
        val survivors = allUnitIds(bob)
        ok(bob.play.attack(carl.player, bob.player, survivors))
        val land = ok(bob.client.land(bob.me.id))
        assertEquals(emptyList<Delivery>(), land.deliveries)
        assertEquals(survivors.sorted(), land.away)
        val stored = OnlineLands.open(land.copy(away = emptyList())).getCivilization(bob.me.id.toString())
        assertEquals(survivors.sorted(), stored.units.getCivUnits().map { it.id }.toList().sorted())
    }

    @Test
    fun endTurnTwiceSendsTheSameTurnOnce() = testApplication {
        val (ana, bob) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        val bobsTurn = ok(bob.play.open(info.id))
        ok(bob.play.endTurn(bobsTurn))
        val version = bobsTurn.state.version
        // as after no answer: the same turn goes again, it is not played twice
        val again = bob.play.endTurn(bobsTurn)
        assertTrue("$again", again is OnlineResult.Refused && again.status == 409)
        assertEquals(version, bobsTurn.state.version)
    }

    @Test
    fun playedCopyLeavesTheShownFightAlone() = testApplication {
        val (ana, bob) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        val shown = ok(bob.play.open(info.id))
        val units = shown.state.game.getCivilization(bob.me.id.toString()).units.getCivUnits().map { it.id to it.currentMovement }.toList()
        val version = shown.state.version
        val copy = bob.play.forSending(shown)
        val after = ok(bob.play.endTurn(copy))
        assertEquals(ana.me.id, after.currentPlayer)
        // the screen's state is as it was: still Bob's turn, units untouched
        assertEquals(bob.me.id.toString(), shown.state.currentPlayerId())
        assertEquals(version, shown.state.version)
        assertEquals(units, shown.state.game.getCivilization(bob.me.id.toString()).units.getCivUnits().map { it.id to it.currentMovement }.toList())
        // the copy is sent again as it was, not played twice
        val again = bob.play.endTurn(copy)
        assertTrue("$again", again is OnlineResult.Refused && again.status == 409)
    }

    @Test
    fun switchSideIsSentAsATurn() = testApplication {
        val (ana, bob) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        // Bob, the only attacker, goes over to the defence: no attacker is left, so the defence wins
        val after = ok(bob.play.switchSide(ok(bob.play.open(info.id))))
        assertEquals("Ended", after.state)
    }

    @Test
    fun leaveIsSentAsATurnAndUnitsComeHome() = testApplication {
        val (ana, bob) = three()
        val info = ok(bob.play.attack(ana.player, bob.player, allUnitIds(bob)))
        val after = ok(bob.play.leave(ok(bob.play.open(info.id))))
        assertEquals("Ended", after.state)
        assertEquals(3, landUnits(bob).size)
    }

    @Test
    fun entrySideFacesThePlayersHex() {
        val play = OnlineFightPlay(OnlineClient("http://localhost"), 1)
        fun at(x: Int, y: Int) = Player("p", "Rome", x, y)
        val defender = at(3, 3)
        assertEquals(2, play.entrySide(defender, at(3, 2)))
        assertEquals(4, play.entrySide(defender, at(4, 3)))
        assertEquals(6, play.entrySide(defender, at(4, 4)))
        assertEquals(8, play.entrySide(defender, at(3, 4)))
        assertEquals(10, play.entrySide(defender, at(2, 3)))
        assertEquals(12, play.entrySide(defender, at(2, 2)))
    }
}
