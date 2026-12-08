package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OnlineFightsTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val world = testWorld()
    private val clock = TestClock()
    private val week = 8L * 24 * 3600 * 1000

    /** A registered player with a country and a land; [token] logs in as them */
    private class P(val token: String, val me: Me) { val id get() = me.id }

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun ApplicationTestBuilder.player(name: String): P {
        val token = json.decodeFromString(Login.serializer(),
            client.postJson("/online/register", """{"username":"$name","password":"secret1"}""").bodyAsText()).token
        val me = json.decodeFromString(Me.serializer(), client.postJson("/online/country", """{"nation":"Rome"}""", token).bodyAsText())
        client.put("/online/land") {
            header("Authorization", "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(LandUpload.serializer(), LandUpload("land of $name", 0)))
        }
        return P(token, me)
    }

    private fun touching(a: P, b: P) = OnlineWorld(world).distance(Slot(a.me.x!!, a.me.y!!), Slot(b.me.x!!, b.me.y!!)) == 1

    private suspend fun ApplicationTestBuilder.start(attacker: P, defender: P, units: List<Int> = listOf(1, 2)): HttpResponse =
        client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
            StartFight(defender.id, units, 2, "fight save", attacker.id, 1)), attacker.token)

    private suspend fun ApplicationTestBuilder.join(player: P, fightId: Long, units: List<Int>, role: String = "Attacker"): HttpResponse =
        client.postJson("/online/fights/$fightId/join", json.encodeToString(JoinFight.serializer(), JoinFight(role, 4, units)), player.token)

    private suspend fun ApplicationTestBuilder.turn(player: P, fightId: Long, upload: TurnUpload): HttpResponse =
        client.postJson("/online/fights/$fightId/turn", json.encodeToString(TurnUpload.serializer(), upload), player.token)

    private fun upload(basedOn: Int, next: P, players: List<FightPlayer>, applied: List<AppliedJoin> = emptyList(),
                       ending: FightEnding? = null) =
        TurnUpload(basedOn, "fight save $basedOn", next.id, 1, players, applied, ending)

    private suspend fun info(response: HttpResponse) = json.decodeFromString(FightInfo.serializer(), response.bodyAsText())

    private suspend fun ApplicationTestBuilder.fight(id: Long, as_: P) =
        json.decodeFromString(Fight.serializer(), client.get("/online/fights/$id") { header("Authorization", "Bearer ${as_.token}") }.bodyAsText())

    private suspend fun ApplicationTestBuilder.land(p: P) =
        json.decodeFromString(Land.serializer(), client.get("/online/lands/${p.id}").bodyAsText())

    /** Ana in the middle and Bob next to her, both past their immune period */
    private suspend fun ApplicationTestBuilder.anaAndBob(): Pair<P, P> {
        onlineServer(db, world, clock = clock)
        val ana = player("Ana")
        val bob = player("Bob")
        clock.now += week
        return ana to bob
    }

    private suspend fun ApplicationTestBuilder.putLand(p: P, save: String, basedOn: Int, settled: List<Long> = emptyList()): HttpResponse =
        client.put("/online/land") {
            header("Authorization", "Bearer ${p.token}")
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(LandUpload.serializer(), LandUpload(save, basedOn, settled)))
        }

    /** The defender's land written, and a delivery for each of [deliveredTo] */
    private fun endingFor(defender: P, vararg deliveredTo: P, basedOn: Int = 1) =
        FightEnding("Ana held", listOf(EndingLand(defender.id, "Ana after", basedOn)),
            deliveredTo.map { NewDelivery(it.id, "result of ${it.me.username}") })

    private fun roles(defender: P, vararg attackers: P) =
        listOf(FightPlayer(defender.id, "Defender")) + attackers.map { FightPlayer(it.id, "Attacker") }

    @Test
    fun startFightOnNeighbour() = testApplication {
        val (ana, bob) = anaAndBob()
        val response = start(bob, ana)
        assertEquals(HttpStatusCode.OK, response.status)
        val info = info(response)
        assertEquals(ana.id, info.defenderId)
        assertEquals("Running", info.state)
        assertEquals(1, info.version)
        assertEquals(bob.id, info.currentPlayer)
        assertEquals(clock.now + 120_000, info.deadline)
        assertEquals(roles(ana, bob), info.players)
        assertEquals(listOf(1, 2), land(bob).away)
        // sending units changes the land: a copy opened before is out of date
        assertEquals(2, land(bob).version)
        assertEquals("fight save", fight(info.id, ana).save)
    }

    @Test
    fun onlyNeighboursCanBeAttacked() = testApplication {
        val (ana, _) = anaAndBob()
        val others = (1..8).map { player("Far$it") }
        clock.now += week
        val far = others.first { !touching(it, ana) }
        val response = start(far, ana)
        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("You can only attack a neighbour", problem(response))
        assertEquals(HttpStatusCode.BadRequest, start(ana, ana).status)
    }

    @Test
    fun immuneLandCannotBeAttacked() = testApplication {
        // the timed protection is off by default (protection is clearing the land's barbarians); the admin can add it
        OnlineStore(db, clearBarbariansFirst = false).saveSettings(WorldSettings(immuneHours = 168))
        onlineServer(db, world, clock = clock)
        val ana = player("Ana")
        val bob = player("Bob")
        val refused = start(bob, ana)
        assertEquals(HttpStatusCode.Forbidden, refused.status)
        assertTrue(problem(refused), problem(refused).startsWith("Ana is protected until"))
        clock.now += week
        val carl = player("Carl")
        assertTrue(touching(carl, ana))
        assertTrue(carl.me.immuneUntil > clock.now)
        assertEquals(HttpStatusCode.OK, start(carl, ana).status)
        val carlNow = json.decodeFromString(Me.serializer(), client.get("/online/me") { header("Authorization", "Bearer ${carl.token}") }.bodyAsText())
        assertEquals(0L, carlNow.immuneUntil) // attacking ended Carl's own protection
    }

    @Test
    fun onlyOneFightPerLand() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        assertTrue(touching(carl, ana))
        start(bob, ana)
        val second = start(carl, ana)
        assertEquals(HttpStatusCode.Conflict, second.status)
        assertEquals("Already under attack: join that fight", problem(second))
    }

    @Test
    fun unitsInAFightCannotBeSentAgain() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        clock.now += week
        assertTrue(touching(carl, bob))
        start(bob, ana, listOf(1, 2))
        val again = start(bob, carl, listOf(2, 3))
        assertEquals(HttpStatusCode.Conflict, again.status)
        assertEquals("Some of these units are already in a fight", problem(again))
    }

    @Test
    fun turnFromWrongPlayerRefused() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        assertEquals(HttpStatusCode.Forbidden, turn(ana, id, upload(1, ana, roles(ana, bob))).status)
    }

    @Test
    fun staleVersionRefused() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        val first = turn(bob, id, upload(1, bob, roles(ana, bob)))
        assertEquals(HttpStatusCode.OK, first.status)
        assertEquals(2, info(first).version)
        val stale = turn(bob, id, upload(1, bob, roles(ana, bob)))
        assertEquals(HttpStatusCode.Conflict, stale.status)
        assertEquals("The fight moved on, reload it", problem(stale))
    }

    @Test
    fun lateTurnAcceptedFromAnyoneAfterDeadline() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        clock.now += 121_000
        val late = turn(ana, id, upload(1, ana, roles(ana, bob)))
        assertEquals(HttpStatusCode.OK, late.status)
        assertEquals(ana.id, info(late).currentPlayer)
        assertEquals(clock.now + 120_000, info(late).deadline)
        val dan = player("Dan")
        assertEquals(HttpStatusCode.Forbidden, turn(dan, id, upload(2, ana, roles(ana, bob))).status) // not in the fight
    }

    @Test
    fun lateTurnAcceptedFromAPendingJoiner() = testApplication {
        // a player waiting to join must not be blocked by an absent player, when nobody else is there
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        val id = info(start(bob, ana)).id
        assertEquals(HttpStatusCode.OK, join(carl, id, listOf(5)).status)
        clock.now += 121_000
        assertEquals(HttpStatusCode.OK, turn(carl, id, upload(1, ana, roles(ana, bob), listOf(AppliedJoin(carl.id, emptyList())))).status)
    }

    @Test
    fun firstUploadWinsForAVersion() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        clock.now += 121_000
        val statuses = listOf(turn(ana, id, upload(1, ana, roles(ana, bob))).status, turn(bob, id, upload(1, ana, roles(ana, bob))).status)
        assertEquals(listOf(HttpStatusCode.OK, HttpStatusCode.Conflict), statuses)
        assertEquals("fight save 1", fight(id, ana).save)
        assertEquals(2, fight(id, ana).info.version)
    }

    @Test
    fun joinIsPendingUntilApplied() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        clock.now += week
        assertTrue(touching(carl, ana))
        val id = info(start(bob, ana)).id
        assertEquals(HttpStatusCode.OK, join(carl, id, listOf(5, 6)).status)
        assertEquals(listOf(PendingJoin(carl.id, "Attacker", 4, listOf(5, 6))), fight(id, ana).pendingJoins)
        // waiting units stay in Carl's land until they enter
        assertEquals(emptyList<Int>(), land(carl).away)
        assertEquals(1, land(carl).version)
        assertEquals(HttpStatusCode.Conflict, join(carl, id, listOf(7)).status) // already in
        val applied = turn(bob, id, upload(1, ana, roles(ana, bob, carl), listOf(AppliedJoin(carl.id, stayedHome = listOf(6)))))
        assertEquals(HttpStatusCode.OK, applied.status)
        assertEquals(emptyList<PendingJoin>(), fight(id, ana).pendingJoins)
        assertEquals(listOf(5), land(carl).away)
        assertEquals(2, land(carl).version)
        assertEquals(roles(ana, bob, carl), info(applied).players)
    }

    @Test
    fun unitsOfAWaitingJoinCannotBeSentElsewhere() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        clock.now += week
        assertTrue(touching(carl, ana) && touching(carl, bob))
        val id = info(start(bob, ana)).id
        join(carl, id, listOf(5, 6))
        val again = start(carl, bob, units = listOf(6))
        assertEquals(HttpStatusCode.Conflict, again.status)
        assertEquals("Some of these units are already in a fight", problem(again))
    }

    @Test
    fun atMostSixBesidesTheOwner() = testApplication {
        val (ana, bob) = anaAndBob()
        val ring = (1..5).map { player("Ring$it") }
        val outside = player("Outside")
        clock.now += week
        assertTrue((ring + bob).all { touching(it, ana) })
        val id = info(start(bob, ana)).id
        for (p in ring) assertEquals(HttpStatusCode.OK, join(p, id, listOf(1)).status)
        val seventh = join(outside, id, listOf(1))
        assertEquals(HttpStatusCode.Conflict, seventh.status)
        assertEquals("The fight is full", problem(seventh))
    }

    @Test
    fun endingRefusedWhenTheDefendersLandChanged() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        val refused = turn(bob, id, upload(1, ana, roles(ana, bob), ending = endingFor(ana, bob, basedOn = 0)))
        assertEquals(HttpStatusCode.Conflict, refused.status)
        assertEquals("A land changed, reload it", problem(refused))
        assertEquals("land of Ana", land(ana).save)
        assertEquals(1, land(ana).version)
        assertEquals(listOf(1, 2), land(bob).away)
        assertEquals(emptyList<Delivery>(), land(bob).deliveries)
        assertEquals("Running", fight(id, ana).info.state)
        assertEquals(1, fight(id, ana).info.version)
    }

    @Test
    fun turnMayListOnlyPlayersOfTheFight() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        val id = info(start(bob, ana)).id
        // Carl never joined
        val stranger = turn(bob, id, upload(1, ana, roles(ana, bob, carl)))
        assertEquals(HttpStatusCode.BadRequest, stranger.status)
        assertEquals("The turn lists a player who is not in the fight", problem(stranger))
        val noOwner = turn(bob, id, upload(1, ana, listOf(FightPlayer(bob.id, "Attacker"))))
        assertEquals(HttpStatusCode.BadRequest, noOwner.status)
        val nextIsStranger = turn(bob, id, upload(1, carl, roles(ana, bob)))
        assertEquals(HttpStatusCode.BadRequest, nextIsStranger.status)
        assertEquals(1, fight(id, ana).info.version)
    }

    @Test
    fun onlyWaitingJoinsCanBeApplied() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        val id = info(start(bob, ana)).id
        val refused = turn(bob, id, upload(1, ana, roles(ana, bob), listOf(AppliedJoin(carl.id, emptyList()))))
        assertEquals(HttpStatusCode.BadRequest, refused.status)
        assertEquals("The turn applies a join that is not waiting", problem(refused))
    }

    @Test
    fun endingWritesOnlyLandsOfTheFight() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        val id = info(start(bob, ana)).id
        // an ending writes only the defender's land: the others get deliveries
        val bobsLand = FightEnding("Ana held", listOf(EndingLand(ana.id, "Ana after", 1), EndingLand(bob.id, "Bob after", 1)))
        val refused = turn(bob, id, upload(1, ana, roles(ana, bob), ending = bobsLand))
        assertEquals(HttpStatusCode.BadRequest, refused.status)
        assertEquals("An ending writes only the defender's land", problem(refused))
        assertEquals("land of Bob", land(bob).save)
        val toCarl = turn(bob, id, upload(1, ana, roles(ana, bob), ending = endingFor(ana, carl)))
        assertEquals(HttpStatusCode.BadRequest, toCarl.status)
        assertEquals("The ending delivers to a player outside the fight", problem(toCarl))
        assertEquals(emptyList<Delivery>(), land(carl).deliveries)
        assertEquals("Running", fight(id, ana).info.state)
    }

    @Test
    fun sidesAreClockPositions() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        clock.now += week
        val id = info(start(bob, ana)).id
        val odd = client.postJson("/online/fights/$id/join", json.encodeToString(JoinFight.serializer(), JoinFight("Attacker", 3, listOf(5))), carl.token)
        assertEquals(HttpStatusCode.BadRequest, odd.status)
        val tooFar = client.postJson("/online/fights/$id/join", json.encodeToString(JoinFight.serializer(), JoinFight("Attacker", 14, listOf(5))), carl.token)
        assertEquals(HttpStatusCode.BadRequest, tooFar.status)
        assertEquals(emptyList<PendingJoin>(), fight(id, ana).pendingJoins)
    }

    @Test
    fun openingAFightIsSeen() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        clock.now += 5_000
        val seenAt = clock.now
        fight(id, ana)
        clock.now += 5_000
        // the server's time of each player's last look at the fight; a turn upload keeps it
        assertEquals(HttpStatusCode.OK, turn(bob, id, upload(1, ana, roles(ana, bob))).status)
        assertEquals(mapOf(ana.id to seenAt), fight(id, bob).info.lastSeen.filterKeys { it == ana.id })
    }

    @Test
    fun endingWritesOnlyTheDefendersLandAndStoresDeliveries() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        val ended = turn(bob, id, upload(1, ana, roles(ana, bob), ending = endingFor(ana, bob)))
        assertEquals(HttpStatusCode.OK, ended.status)
        assertEquals("Ended", info(ended).state)
        assertEquals("Ana held", info(ended).result)
        assertEquals("Ana after", land(ana).save)
        assertEquals(2, land(ana).version)
        val bobs = land(bob)
        assertEquals("land of Bob", bobs.save)
        assertEquals(2, bobs.version) // moved on only when the units left
        assertEquals(listOf(id), bobs.deliveries.map { it.fightId })
        assertEquals("result of Bob", bobs.deliveries.single().result)
        // the land save still holds the sent units until Bob's app settles the delivery
        assertEquals(listOf(1, 2), bobs.away)
        assertEquals(HttpStatusCode.Conflict, turn(ana, id, upload(2, ana, roles(ana, bob))).status) // over
        assertEquals(HttpStatusCode.OK, start(bob, ana, units = listOf(3)).status) // the land can be attacked again
    }

    @Test
    fun uploadRefusedWhileTheLandIsUnderAttack() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        val refused = putLand(ana, "Ana played on", basedOn = 1)
        assertEquals(HttpStatusCode.Locked, refused.status)
        assertEquals("Your land is under attack", problem(refused))
        assertEquals("land of Ana", land(ana).save)
        turn(bob, id, upload(1, ana, roles(ana, bob), ending = endingFor(ana, bob)))
        assertEquals(HttpStatusCode.OK, putLand(ana, "Ana played on", basedOn = 2).status)
    }

    @Test
    fun settlingADeliveryRemovesItAndItsAwayUnits() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        turn(bob, id, upload(1, ana, roles(ana, bob), ending = endingFor(ana, bob)))
        val delivery = land(bob).deliveries.single()
        assertEquals(HttpStatusCode.OK, putLand(bob, "Bob with his survivors", basedOn = 2, settled = listOf(delivery.id)).status)
        val after = land(bob)
        assertEquals("Bob with his survivors", after.save)
        assertEquals(3, after.version)
        assertEquals(emptyList<Delivery>(), after.deliveries)
        assertEquals(emptyList<Int>(), after.away)
    }

    @Test
    fun settlingADeliveryThatIsNotMineIsRefused() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        turn(bob, id, upload(1, ana, roles(ana, bob), ending = endingFor(ana, bob)))
        val delivery = land(bob).deliveries.single()
        val notMine = putLand(ana, "Ana took it", basedOn = 2, settled = listOf(delivery.id))
        assertEquals(HttpStatusCode.BadRequest, notMine.status)
        assertEquals("No such delivery for you", problem(notMine))
        assertEquals(HttpStatusCode.BadRequest, putLand(bob, "Bob", basedOn = 2, settled = listOf(999)).status)
        assertEquals(2, land(ana).version)
        assertEquals(1, land(bob).deliveries.size)
    }

    @Test
    fun anEndingReleasesUnitsOfPlayersWithoutADelivery() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        clock.now += week
        assertTrue(touching(carl, ana))
        val id = info(start(bob, ana)).id
        join(carl, id, listOf(7))
        // Carl's join was never applied: his units never left home
        turn(bob, id, upload(1, ana, roles(ana, bob), ending = endingFor(ana, bob)))
        assertEquals(emptyList<Int>(), land(carl).away)
        assertEquals(listOf(1, 2), land(bob).away)
    }

    @Test
    fun myFightsAreListed() = testApplication {
        val (ana, bob) = anaAndBob()
        val dan = player("Dan")
        start(bob, ana)
        suspend fun list(p: P) = json.decodeFromString(ListSerializer(FightInfo.serializer()),
            client.get("/online/fights") { header("Authorization", "Bearer ${p.token}") }.bodyAsText())
        assertEquals(1, list(bob).size)
        assertEquals(1, list(ana).size)
        assertEquals(0, list(dan).size)
    }

    @Test
    fun runningFightsAreListedForEveryone() = testApplication {
        val (ana, bob) = anaAndBob()
        val dan = player("Dan")
        start(bob, ana)
        val running = json.decodeFromString(ListSerializer(FightInfo.serializer()),
            client.get("/online/fights/running") { header("Authorization", "Bearer ${dan.token}") }.bodyAsText())
        assertEquals(listOf(ana.id), running.map { it.defenderId })
    }

    @Test
    fun anAttackOnALandCancelsItsOwnersWaitingJoins() = testApplication {
        val (ana, bob) = anaAndBob()
        val carl = player("Carl")
        clock.now += week
        assertTrue(touching(carl, ana) && touching(carl, bob))
        val id = info(start(bob, ana)).id
        join(carl, id, listOf(5, 6))
        assertEquals(HttpStatusCode.OK, start(bob, carl, units = listOf(3)).status)
        // Carl's units defend his land now: they no longer wait to join the fight on Ana's land
        assertEquals(emptyList<PendingJoin>(), fight(id, ana).pendingJoins)
        // a turn played before the attack, which applies the join, is out of date
        val stale = turn(bob, id, upload(1, ana, roles(ana, bob, carl), listOf(AppliedJoin(carl.id, stayedHome = emptyList()))))
        assertEquals(HttpStatusCode.Conflict, stale.status)
        assertEquals(emptyList<Int>(), land(carl).away)
    }

    @Test
    fun myDeliveriesAreListedWithoutTheLandSave() = testApplication {
        val (ana, bob) = anaAndBob()
        val id = info(start(bob, ana)).id
        turn(bob, id, upload(1, ana, roles(ana, bob), ending = endingFor(ana, bob)))
        val listed = client.get("/online/land/deliveries") { header("Authorization", "Bearer ${bob.token}") }
        assertEquals(HttpStatusCode.OK, listed.status)
        val deliveries = json.decodeFromString(ListSerializer(Delivery.serializer()), listed.bodyAsText())
        assertEquals(listOf(id to "result of Bob"), deliveries.map { it.fightId to it.result })
        assertEquals(HttpStatusCode.Unauthorized, client.get("/online/land/deliveries").status)
    }
}
