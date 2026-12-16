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
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.sql.DriverManager

/** Ana in the middle; Bob and Cleo touch her and each other; Dan touches Ana and Bob only */
class OnlineVassalsTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val world = testWorld()
    private val clock = TestClock()
    private val json = Json { ignoreUnknownKeys = true }
    private val day = 86_400_000L
    private val minute = 60_000L

    private class P(val token: String, val me: Me) { val id get() = me.id; val name get() = me.username }

    private suspend fun ApplicationTestBuilder.player(name: String): P {
        val token = json.decodeFromString(Login.serializer(),
            client.postJson("/online/register", """{"username":"$name","password":"secret1"}""").bodyAsText()).token
        val me = json.decodeFromString(Me.serializer(), client.postJson("/online/country", """{"nation":"Rome"}""", token).bodyAsText())
        put(token, "/online/land", LandUpload("land of $name", 0, campsLeft = 0, barbarianUnits = 0))
        return P(token, me)
    }

    private suspend fun ApplicationTestBuilder.put(token: String, path: String, upload: LandUpload): HttpResponse = client.put(path) {
        header("Authorization", "Bearer $token")
        contentType(ContentType.Application.Json)
        setBody(json.encodeToString(LandUpload.serializer(), upload))
    }

    private suspend fun ApplicationTestBuilder.world(clearBarbariansFirst: Boolean = false): List<P> {
        onlineServer(db, world, "key", clock, clearBarbariansFirst)
        val players = listOf("Ana", "Bob", "Cleo", "Dan").map { player(it) }
        clock.now += 8 * day
        return players
    }

    private suspend fun ApplicationTestBuilder.land(id: Long): Land? {
        val response = client.get("/online/lands/$id")
        return if (response.status == HttpStatusCode.OK) json.decodeFromString(Land.serializer(), response.bodyAsText()) else null
    }

    private suspend fun ApplicationTestBuilder.players(): List<Player> =
        json.decodeFromString(Players.serializer(), client.get("/online/world/players").bodyAsText()).players

    private suspend fun ApplicationTestBuilder.ties(p: P): Ties =
        json.decodeFromString(Ties.serializer(), client.get("/online/ties") { header("Authorization", "Bearer ${p.token}") }.bodyAsText())

    /** [attacker] starts a fight on [defenderId] and ends it at once with the capital taken by them; the fight's ID */
    private suspend fun ApplicationTestBuilder.takeCapital(attacker: P, defenderId: Long, units: List<Int> = listOf(1)): Long {
        val started = client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
            StartFight(defenderId, units, 2, "fight save", attacker.id, 1)), attacker.token)
        assertEquals(started.bodyAsText(), HttpStatusCode.OK, started.status)
        val fight = json.decodeFromString(FightInfo.serializer(), started.bodyAsText())
        val ending = FightEnding("taken", listOf(EndingLand(defenderId, "after the fight", land(defenderId)!!.version)),
            listOf(NewDelivery(attacker.id, "home")), capitalTakerId = attacker.id)
        val turn = client.postJson("/online/fights/${fight.id}/turn", json.encodeToString(TurnUpload.serializer(),
            TurnUpload(1, "end", defenderId, 1, listOf(FightPlayer(defenderId, "Defender"), FightPlayer(attacker.id, "Attacker")),
                ending = ending)), attacker.token)
        assertEquals(turn.bodyAsText(), HttpStatusCode.OK, turn.status)
        return fight.id
    }

    private suspend fun ApplicationTestBuilder.choose(p: P, fightId: Long, made: ChoiceMade): HttpResponse =
        client.postJson("/online/choices/$fightId", json.encodeToString(ChoiceMade.serializer(), made), p.token)

    private suspend fun ApplicationTestBuilder.reserve(p: P, fightId: Long): HttpResponse =
        client.postJson("/online/choices/$fightId/reserve", "", p.token)

    private suspend fun ApplicationTestBuilder.deport(p: P, fightId: Long, loserId: Long, merge: Boolean = false): HttpResponse {
        val reserved = reserve(p, fightId)
        if (reserved.status != HttpStatusCode.OK) return reserved
        val landId = json.decodeFromString(Reserved.serializer(), reserved.bodyAsText()).landId
        return choose(p, fightId, ChoiceMade(if (merge) "Merge" else "Deport", "taken land $landId", "restart of $loserId",
            land(loserId)!!.version, landId))
    }

    @Test
    fun takingACapitalMakesAChoice() = testApplication {
        val (ana, bob) = world()
        val fightId = takeCapital(bob, ana.id)
        val choice = ties(bob).choicesToMake.single()
        assertEquals(Choice(fightId, bob.id, ana.id, clock.now + 1440 * minute, takenLand = false), choice)
        assertEquals(choice, ties(ana).waitingFor)
    }

    @Test
    fun theLosersLandWaitsForTheChoice() = testApplication {
        val (ana, bob) = world()
        val fightId = takeCapital(bob, ana.id)
        val version = land(ana.id)!!.version
        val refused = put(ana.token, "/online/land", LandUpload("Ana plays on", version))
        assertEquals(HttpStatusCode.Locked, refused.status)
        assertEquals("Waiting for Bob to choose", problem(refused))
        assertEquals(HttpStatusCode.OK, choose(bob, fightId, ChoiceMade("Vassal")).status)
        assertEquals(HttpStatusCode.OK, put(ana.token, "/online/land", LandUpload("Ana plays on", version)).status)
    }

    @Test
    fun vassalMakesATie() = testApplication {
        val (ana, bob) = world()
        val hex = players().first { it.id == ana.id }.let { it.x to it.y }
        choose(bob, takeCapital(bob, ana.id), ChoiceMade("Vassal"))
        val anaTies = ties(ana)
        assertEquals(bob.id, anaTies.masterId)
        assertEquals(clock.now + 10 * minute, anaTies.lockUntil)
        assertEquals(listOf(ana.id), ties(bob).vassals)
        val listed = players().first { it.id == ana.id }
        assertEquals(bob.id, listed.masterId)
        assertEquals(hex, listed.x to listed.y)
        assertNull(ties(ana).waitingFor)
        assertTrue(ties(bob).choicesToMake.isEmpty())
    }

    @Test
    fun aLateChoiceIsVassal() = testApplication {
        val (ana, bob) = world()
        val fightId = takeCapital(bob, ana.id)
        clock.now += day + minute
        assertEquals(bob.id, ties(ana).masterId)
        assertEquals(HttpStatusCode.Conflict, deport(bob, fightId, ana.id).status)
    }

    @Test
    fun aChoiceIsMadeOnce() = testApplication {
        val (ana, bob) = world()
        val fightId = takeCapital(bob, ana.id)
        assertEquals(HttpStatusCode.OK, deport(bob, fightId, ana.id).status)
        assertEquals(HttpStatusCode.Conflict, choose(bob, fightId, ChoiceMade("Vassal")).status)
        assertEquals(1, players().count { it.heldBy == bob.id })
    }

    @Test
    fun deportMovesTheLoser() = testApplication {
        val (ana, bob) = world()
        settings(WorldSettings(immuneHours = 168))
        val before = players()
        val oldHex = before.first { it.id == ana.id }.let { it.x to it.y }
        val fightId = takeCapital(bob, ana.id)
        val oldVersion = land(ana.id)!!.version
        assertEquals(HttpStatusCode.OK, deport(bob, fightId, ana.id).status)
        val after = players()
        val taken = after.single { it.heldBy == bob.id }
        assertEquals("Land of Ana", taken.username)
        assertEquals(oldHex, taken.x to taken.y)
        assertEquals("taken land ${taken.id}", land(taken.id)!!.save)
        assertEquals(1, land(taken.id)!!.version)
        val ana2 = after.first { it.id == ana.id }
        assertNotEquals(oldHex, ana2.x to ana2.y)
        assertTrue(after.filter { it.id != ana.id }.any { OnlineWorld(world).distance(Slot(it.x, it.y), Slot(ana2.x, ana2.y)) == 1 })
        assertTrue(ana2.immuneUntil > clock.now)
        val anasLand = land(ana.id)!!
        assertEquals("restart of ${ana.id}", anasLand.save)
        assertEquals(oldVersion + 1, anasLand.version)
        assertEquals(listOf(HeldLand(taken.id, false)), ties(bob).held)
    }

    @Test
    fun mergeStartsWithTheController() = testApplication {
        val (ana, bob, cleo) = world()
        deport(bob, takeCapital(bob, ana.id), ana.id, merge = true)
        val held = ties(bob).held.single()
        assertTrue(held.controller)
        assertEquals(HttpStatusCode.Forbidden, client.postJson("/online/held/${held.id}/controller", """{"on":false}""", cleo.token).status)
        assertEquals(HttpStatusCode.OK, client.postJson("/online/held/${held.id}/controller", """{"on":false}""", bob.token).status)
        assertEquals(listOf(HeldLand(held.id, false)), ties(bob).held)
    }

    @Test
    fun onlyTheTakerChooses() = testApplication {
        val (ana, bob, cleo) = world()
        val fightId = takeCapital(bob, ana.id)
        assertEquals(HttpStatusCode.Forbidden, choose(cleo, fightId, ChoiceMade("Vassal")).status)
        assertEquals(HttpStatusCode.Forbidden, reserve(cleo, fightId).status)
        assertEquals(HttpStatusCode.BadRequest, choose(bob, fightId, ChoiceMade("Slave")).status)
        assertEquals(HttpStatusCode.BadRequest, choose(bob, fightId, ChoiceMade("Deport", "t", "r", land(ana.id)!!.version)).status)
    }

    @Test
    fun aVassalChoiceIsRefusedForATakenLand() = testApplication {
        val (ana, bob, cleo) = world()
        deport(bob, takeCapital(bob, ana.id), ana.id)
        val taken = players().single { it.heldBy == bob.id }
        val fightId = takeCapital(cleo, taken.id)
        assertTrue(ties(cleo).choicesToMake.single().takenLand)
        assertEquals(HttpStatusCode.BadRequest, choose(cleo, fightId, ChoiceMade("Vassal")).status)
    }

    @Test
    fun aDeportedPlayerClearsTheirNewLand() = testApplication {
        val (ana, bob) = world(clearBarbariansFirst = true)
        assertFalse(players().single { it.id == ana.id }.clearing)
        val fightId = takeCapital(bob, ana.id)
        assertEquals(HttpStatusCode.OK, deport(bob, fightId, ana.id).status)
        val after = players()
        assertTrue(after.single { it.id == ana.id }.clearing)
        assertFalse(after.single { it.heldBy == bob.id }.clearing)
    }

    @Test
    fun aDeportForgetsTheOldAwayUnits() = testApplication {
        val (ana, bob, cleo, dan) = world()
        // Ana attacks Cleo with unit 5, and waits to join Bob's fight on Dan with unit 6
        client.postJson("/online/fights", json.encodeToString(StartFight.serializer(), StartFight(cleo.id, listOf(5), 2, "f", ana.id, 1)), ana.token)
        val onDan = json.decodeFromString(FightInfo.serializer(), client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
            StartFight(dan.id, listOf(1), 2, "f", bob.id, 1)), bob.token).bodyAsText())
        val joined = client.postJson("/online/fights/${onDan.id}/join", json.encodeToString(JoinFight.serializer(), JoinFight("Attacker", 4, listOf(6))), ana.token)
        assertEquals(joined.bodyAsText(), HttpStatusCode.OK, joined.status)
        assertEquals(listOf(5), land(ana.id)!!.away)
        val fightId = takeCapital(bob, ana.id, units = listOf(9))
        assertEquals(HttpStatusCode.OK, deport(bob, fightId, ana.id).status)
        assertEquals(emptyList<Int>(), land(ana.id)!!.away)
        val fight = json.decodeFromString(Fight.serializer(), client.get("/online/fights/${onDan.id}") { header("Authorization", "Bearer ${bob.token}") }.bodyAsText())
        assertTrue(fight.pendingJoins.isEmpty())
    }

    @Test
    fun theHolderWritesTheTakenLand() = testApplication {
        val (ana, bob, cleo) = world()
        deport(bob, takeCapital(bob, ana.id), ana.id)
        val taken = players().single { it.heldBy == bob.id }
        assertEquals(HttpStatusCode.OK, put(bob.token, "/online/lands/${taken.id}", LandUpload("Bob plays it", 1)).status)
        assertEquals("Bob plays it", land(taken.id)!!.save)
        assertEquals(HttpStatusCode.Conflict, put(bob.token, "/online/lands/${taken.id}", LandUpload("old", 1)).status)
        assertEquals(HttpStatusCode.Forbidden, put(cleo.token, "/online/lands/${taken.id}", LandUpload("Cleo", 2)).status)
    }

    @Test
    fun aLandAccountCannotLogIn() = testApplication {
        val (ana, bob) = world()
        deport(bob, takeCapital(bob, ana.id), ana.id)
        for (password in listOf("secret1", "", "x"))
            assertEquals(HttpStatusCode.Unauthorized, client.postJson("/online/login", """{"username":"Land of Ana","password":"$password"}""").status)
    }

    @Test
    fun aMastersFallFreesTheVassals() = testApplication {
        val (ana, bob, cleo) = world()
        choose(bob, takeCapital(bob, ana.id), ChoiceMade("Vassal"))
        takeCapital(cleo, bob.id)
        assertEquals(0L, ties(ana).masterId)
        assertTrue(ties(bob).vassals.isEmpty())
    }

    @Test
    fun aVassalTakenByAnotherChangesHands() = testApplication {
        val (ana, bob, cleo) = world()
        choose(bob, takeCapital(bob, ana.id), ChoiceMade("Vassal"))
        val fightId = takeCapital(cleo, ana.id)
        assertEquals(0L, ties(ana).masterId)
        assertEquals(fightId, ties(cleo).choicesToMake.single().fightId)
        choose(cleo, fightId, ChoiceMade("Vassal"))
        assertEquals(cleo.id, ties(ana).masterId)
    }

    @Test
    fun aTakenLandFallsToItsTaker() = testApplication {
        val (ana, bob, cleo) = world()
        deport(bob, takeCapital(bob, ana.id), ana.id)
        val taken = players().single { it.heldBy == bob.id }
        val anasHex = players().first { it.id == ana.id }.let { it.x to it.y }
        val fightId = takeCapital(cleo, taken.id)
        assertEquals(HttpStatusCode.OK, choose(cleo, fightId, ChoiceMade("Merge", "Cleo's now", null, land(taken.id)!!.version)).status)
        val after = players()
        assertEquals(cleo.id, after.first { it.id == taken.id }.heldBy)
        assertEquals(anasHex, after.first { it.id == ana.id }.let { it.x to it.y })
        assertEquals("Cleo's now", land(taken.id)!!.save)
        assertTrue(ties(bob).held.isEmpty())
        assertEquals(listOf(HeldLand(taken.id, true)), ties(cleo).held)
    }

    @Test
    fun aWaitingLoserDoesNotFight() = testApplication {
        val (ana, bob, _, dan) = world()
        takeCapital(bob, ana.id)
        val started = startOn(ana, dan.id)
        assertEquals(HttpStatusCode.Locked, started.status)
        assertEquals("Wait for Bob to choose", problem(started))
        val danStarts = startOn(dan, bob.id)
        assertEquals(danStarts.bodyAsText(), HttpStatusCode.OK, danStarts.status)
        val joined = joinAs(ana, fightIdOf(danStarts, danStarts.bodyAsText()), "Attacker", listOf(2))
        assertEquals(HttpStatusCode.Locked, joined.status)
        assertEquals("Wait for Bob to choose", problem(joined))
    }

    @Test
    fun aTakerWhoFallsLosesTheChoice() = testApplication {
        val (ana, bob, cleo) = world()
        val fightId = takeCapital(bob, ana.id)
        takeCapital(cleo, bob.id, listOf(2))
        assertNull(ties(ana).waitingFor)
        assertTrue(ties(bob).choicesToMake.isEmpty())
        assertEquals(HttpStatusCode.Conflict, choose(bob, fightId, ChoiceMade("Vassal")).status)
        assertEquals(HttpStatusCode.OK, put(ana.token, "/online/land", LandUpload("Ana plays on", land(ana.id)!!.version)).status)
        clock.now += 2 * day
        assertEquals(0L, ties(ana).masterId)
        assertEquals(listOf("Freed"), ties(ana).decided.map { it.made })
    }

    @Test
    fun theLoserSeesTheOutcome() = testApplication {
        val (ana, bob) = world()
        val fightId = takeCapital(bob, ana.id)
        assertTrue(ties(ana).decided.isEmpty())
        val choice = ties(bob).choicesToMake.single()
        choose(bob, fightId, ChoiceMade("Vassal"))
        assertEquals(listOf(Decided(choice, "Vassal")), ties(ana).decided)
        assertTrue(ties(bob).decided.isEmpty())
    }

    private suspend fun ApplicationTestBuilder.setTribute(master: P, vassalId: Long, percent: Int): HttpResponse =
        client.postJson("/online/vassals/$vassalId/tribute", """{"percent":$percent}""", master.token)

    private suspend fun ApplicationTestBuilder.giveGems(p: P, gems: Int) {
        val given = client.post("/online/admin/give") {
            header("X-Admin-Key", "key")
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(Gift.serializer(), Gift(p.id, gems = gems)))
        }
        assertEquals(given.bodyAsText(), HttpStatusCode.OK, given.status)
    }

    private suspend fun ApplicationTestBuilder.giveTech(giver: P, receiverId: Long, result: String = "a tech"): HttpResponse =
        client.postJson("/online/techs", json.encodeToString(TechGift.serializer(), TechGift(receiverId, "Pottery", result)), giver.token)

    @Test
    fun theMasterSetsTribute() = testApplication {
        val (ana, bob, cleo) = world()
        anaServesBob(ana, bob)
        assertEquals(HttpStatusCode.OK, setTribute(bob, ana.id, 20).status)
        assertEquals(mapOf(ana.id to 20), ties(bob).tribute)
        assertEquals(20, ties(ana).myTribute)
        assertEquals(HttpStatusCode.BadRequest, setTribute(bob, ana.id, 51).status)
        assertEquals(HttpStatusCode.BadRequest, setTribute(bob, ana.id, -1).status)
        assertEquals(HttpStatusCode.Forbidden, setTribute(cleo, ana.id, 10).status)
        assertEquals(HttpStatusCode.Forbidden, setTribute(ana, bob.id, 10).status)
        assertEquals(20, ties(ana).myTribute)
    }

    @Test
    fun tributeComesAsADelivery() = testApplication {
        val (ana, bob) = world()
        anaServesBob(ana, bob)
        setTribute(bob, ana.id, 20)
        val stored = put(ana.token, "/online/land", LandUpload("Ana pays", land(ana.id)!!.version, tribute = 12, tributeResult = "12 gold", era = 1))
        assertEquals(stored.bodyAsText(), HttpStatusCode.OK, stored.status)
        assertEquals(listOf("12 gold"), land(bob.id)!!.deliveries.filter { it.fightId == 0L }.map { it.result })
    }

    @Test
    fun onlyAVassalPaysTribute() = testApplication {
        val (ana) = world()
        val version = land(ana.id)!!.version
        val refused = put(ana.token, "/online/land", LandUpload("Ana pays", version, tribute = 5, tributeResult = "5 gold"))
        assertEquals(HttpStatusCode.BadRequest, refused.status)
        assertEquals("You have no master", problem(refused))
        assertEquals(version, land(ana.id)!!.version)
    }

    @Test
    fun aTechCostsGemsOnce() = testApplication {
        val (ana, bob) = world()
        anaServesBob(ana, bob)
        giveGems(bob, 15)
        val given = giveTech(bob, ana.id, "pottery")
        assertEquals(given.bodyAsText(), HttpStatusCode.OK, given.status)
        assertEquals(5, json.decodeFromString(MyCalendar.serializer(), given.bodyAsText()).gems)
        val refused = giveTech(bob, ana.id, "pottery again")
        assertEquals(HttpStatusCode.Conflict, refused.status)
        assertEquals("You need [10] gems", problem(refused))
        assertEquals(listOf("pottery"), land(ana.id)!!.deliveries.map { it.result })
    }

    @Test
    fun techsGoOnlyToMyVassalsAndLands() = testApplication {
        val (ana, bob, cleo) = world()
        giveGems(bob, 100)
        assertEquals(HttpStatusCode.Forbidden, giveTech(bob, cleo.id).status)
        assertEquals(HttpStatusCode.OK, deport(bob, takeCapital(bob, ana.id), ana.id).status)
        val taken = players().single { it.heldBy == bob.id }
        assertEquals(HttpStatusCode.OK, giveTech(bob, taken.id).status)
        assertEquals(HttpStatusCode.Forbidden, giveTech(bob, ana.id).status)
        assertEquals(HttpStatusCode.Forbidden, giveTech(cleo, taken.id).status)
        assertEquals(1, land(taken.id)!!.deliveries.size)
    }

    // Co-fighting: Dan (touching Ana and Bob only) serves Bob; Bob attacks Cleo, whom Dan does not touch

    private suspend fun ApplicationTestBuilder.danServesBobWhoAttacksCleo(dan: P, bob: P, cleo: P): Long {
        assertEquals(HttpStatusCode.OK, choose(bob, takeCapital(bob, dan.id), ChoiceMade("Vassal")).status)
        val started = startOn(bob, cleo.id, listOf(2))
        assertEquals(started.bodyAsText(), HttpStatusCode.OK, started.status)
        return fightIdOf(started, started.bodyAsText())
    }

    private suspend fun ApplicationTestBuilder.askSupport(master: P, fightId: Long, vassalId: Long): HttpResponse =
        client.postJson("/online/fights/$fightId/support", """{"vassalId":$vassalId}""", master.token)

    private suspend fun ApplicationTestBuilder.sendSupport(vassal: P, fightId: Long, units: List<Int> = listOf(3)): HttpResponse =
        client.postJson("/online/fights/$fightId/support/send", json.encodeToString(SupportSend.serializer(), SupportSend(4, units)), vassal.token)

    private suspend fun ApplicationTestBuilder.sendLate(master: P, fightId: Long, vassalId: Long, units: List<Int> = listOf(3)): HttpResponse =
        client.postJson("/online/fights/$fightId/support/$vassalId/late", json.encodeToString(SupportSend.serializer(), SupportSend(4, units)), master.token)

    private suspend fun ApplicationTestBuilder.pendingJoins(p: P, fightId: Long): List<PendingJoin> =
        json.decodeFromString(Fight.serializer(), client.get("/online/fights/$fightId") { header("Authorization", "Bearer ${p.token}") }.bodyAsText()).pendingJoins

    @Test
    fun aMasterAsksForSupport() = testApplication {
        val (ana, bob, cleo, dan) = world()
        val fightId = danServesBobWhoAttacksCleo(dan, bob, cleo)
        assertEquals(HttpStatusCode.OK, askSupport(bob, fightId, dan.id).status)
        val asked = SupportRequest(fightId, bob.id, dan.id, cleo.id, clock.now + 10 * minute, "Waiting")
        assertEquals(listOf(asked), ties(dan).supportAsked)
        assertEquals(listOf(asked), ties(bob).supportAsking)
        assertEquals(HttpStatusCode.Conflict, askSupport(bob, fightId, dan.id).status)
        // only a master, for their own vassal, in a fight they attack in
        assertEquals(HttpStatusCode.Forbidden, askSupport(bob, fightId, ana.id).status)
        assertEquals(HttpStatusCode.Forbidden, askSupport(cleo, fightId, dan.id).status)
    }

    @Test
    fun aVassalSendsSupportFromAfar() = testApplication {
        val (_, bob, cleo, dan) = world()
        val fightId = danServesBobWhoAttacksCleo(dan, bob, cleo)
        askSupport(bob, fightId, dan.id)
        assertEquals(HttpStatusCode.BadRequest, sendSupport(dan, fightId, (1..11).toList()).status)
        val sent = sendSupport(dan, fightId)
        assertEquals(sent.bodyAsText(), HttpStatusCode.OK, sent.status)
        assertEquals(listOf(PendingJoin(dan.id, "Attacker", 4, listOf(3))), pendingJoins(bob, fightId))
        assertEquals("Sent", ties(dan).supportAsked.single().state)
        assertEquals(HttpStatusCode.Conflict, sendSupport(dan, fightId).status)
    }

    @Test
    fun lateSupportIsSentByTheMaster() = testApplication {
        val (_, bob, cleo, dan) = world()
        val fightId = danServesBobWhoAttacksCleo(dan, bob, cleo)
        askSupport(bob, fightId, dan.id)
        assertEquals(HttpStatusCode.Conflict, sendLate(bob, fightId, dan.id).status)
        clock.now += 11 * minute
        assertEquals(HttpStatusCode.Forbidden, sendLate(cleo, fightId, dan.id).status)
        val sent = sendLate(bob, fightId, dan.id)
        assertEquals(sent.bodyAsText(), HttpStatusCode.OK, sent.status)
        assertEquals(listOf(PendingJoin(dan.id, "Attacker", 4, listOf(3))), pendingJoins(bob, fightId))
        assertEquals(HttpStatusCode.Conflict, sendSupport(dan, fightId).status)
    }

    @Test
    fun supportStaysHomeUnderAttack() = testApplication {
        val (ana, bob, cleo, dan) = world()
        val fightId = danServesBobWhoAttacksCleo(dan, bob, cleo)
        askSupport(bob, fightId, dan.id)
        assertEquals(HttpStatusCode.OK, sendSupport(dan, fightId).status)
        // Ana attacks Dan: his support stays home
        assertEquals(HttpStatusCode.OK, startOn(ana, dan.id).status)
        assertTrue(pendingJoins(bob, fightId).isEmpty())
        assertEquals(HttpStatusCode.Conflict, sendSupport(dan, fightId, listOf(4)).status)
    }

    @Test
    fun aRevoltDropsSupport() = testApplication {
        val (_, bob, cleo, dan) = world()
        val fightId = danServesBobWhoAttacksCleo(dan, bob, cleo)
        askSupport(bob, fightId, dan.id)
        sendSupport(dan, fightId)
        clock.now += 11 * minute
        assertEquals(HttpStatusCode.OK, client.postJson("/online/revolt", "", dan.token).status)
        assertTrue(pendingJoins(bob, fightId).isEmpty())
        assertEquals("Dropped", ties(bob).supportAsking.single().state)
    }

    // Free items: Bob, Dan's master, gets ahead with a time machine

    private suspend fun ApplicationTestBuilder.calendar(p: P): MyCalendar =
        json.decodeFromString(MyCalendar.serializer(), client.get("/online/calendar") { header("Authorization", "Bearer ${p.token}") }.bodyAsText())

    private suspend fun ApplicationTestBuilder.useMachine(p: P): HttpResponse = client.postJson("/online/calendar/machine", "", p.token)

    private suspend fun ApplicationTestBuilder.gift(p: P, gift: Gift) = client.post("/online/admin/give") {
        header("X-Admin-Key", "key")
        contentType(ContentType.Application.Json)
        setBody(json.encodeToString(Gift.serializer(), gift.copy(playerId = p.id)))
    }

    private suspend fun ApplicationTestBuilder.settings(settings: WorldSettings) = client.post("/online/admin/settings") {
        header("X-Admin-Key", "key")
        contentType(ContentType.Application.Json)
        setBody(json.encodeToString(WorldSettings.serializer(), settings))
    }

    /** Dan serves Bob, who is a time machine (100 years) ahead */
    private suspend fun ApplicationTestBuilder.danServesBobAhead(dan: P, bob: P) {
        assertEquals(HttpStatusCode.OK, choose(bob, takeCapital(bob, dan.id), ChoiceMade("Vassal")).status)
        gift(bob, Gift(machines = 1))
        assertEquals(HttpStatusCode.OK, useMachine(bob).status)
    }

    @Test
    fun aVassalBehindGetsAFreeItemADay() = testApplication {
        val (_, bob, _, dan) = world()
        danServesBobAhead(dan, bob)
        assertEquals(0, calendar(dan).freeMachines)
        clock.now += day
        assertEquals(1, calendar(dan).freeMachines)
        assertEquals(1, calendar(dan).freeMachines)
        assertEquals(0, calendar(dan).machines)
        clock.now += day
        ties(dan)
        assertEquals(2, calendar(dan).freeMachines)
    }

    @Test
    fun aLaterMasterEraGivesASecondItem() = testApplication {
        val (_, bob, _, dan) = world()
        danServesBobAhead(dan, bob)
        assertEquals(HttpStatusCode.OK, put(bob.token, "/online/land", LandUpload("Bob's", land(bob.id)!!.version, era = 2)).status)
        assertEquals(HttpStatusCode.OK, put(dan.token, "/online/land", LandUpload("Dan's", land(dan.id)!!.version, era = 1)).status)
        clock.now += day
        assertEquals(2, calendar(dan).freeMachines)
    }

    @Test
    fun noFreeItemWhenAhead() = testApplication {
        val (_, bob, _, dan) = world()
        assertEquals(HttpStatusCode.OK, choose(bob, takeCapital(bob, dan.id), ChoiceMade("Vassal")).status)
        gift(dan, Gift(machines = 1))
        useMachine(dan)
        clock.now += day
        assertEquals(0, calendar(dan).freeMachines)
        assertEquals(0, calendar(dan).freeAccelerators)
    }

    @Test
    fun aFreeMachineStopsAtTheMastersYear() = testApplication {
        val (_, bob, _, dan) = world()
        danServesBobAhead(dan, bob)
        clock.now += day
        assertEquals(1, calendar(dan).freeMachines)
        settings(WorldSettings(machineYears = 150))
        assertEquals(HttpStatusCode.OK, useMachine(dan).status)
        assertEquals(calendar(bob).year, calendar(dan).year)
        assertEquals(0, calendar(dan).freeMachines)
    }

    @Test
    fun aFreeAcceleratorKeepsAPaidOneRunning() = testApplication {
        val (_, bob, _, dan) = world()
        danServesBobAhead(dan, bob)
        // a gap under a machine's years: the free item is an accelerator; the paid one would run past the master's year
        settings(WorldSettings(machineYears = 150, acceleratorHours = 24 * 30))
        gift(dan, Gift(accelerators = 1))
        assertEquals(HttpStatusCode.OK, client.postJson("/online/calendar/accelerator", "", dan.token).status)
        val paidUntil = calendar(dan).acceleratorUntil
        clock.now += day
        assertEquals(1, calendar(dan).freeAccelerators)
        assertEquals(HttpStatusCode.OK, client.postJson("/online/calendar/accelerator", "", dan.token).status)
        assertEquals(0, calendar(dan).freeAccelerators)
        assertTrue(calendar(dan).acceleratorUntil >= paidUntil)
    }

    @Test
    fun aFormerVassalKeepsOrdinaryItems() = testApplication {
        val (_, bob, _, dan) = world()
        danServesBobAhead(dan, bob)
        clock.now += day
        assertEquals(1, calendar(dan).freeMachines)
        assertEquals(HttpStatusCode.OK, client.postJson("/online/revolt", "", dan.token).status)
        settings(WorldSettings(machineYears = 150))
        val before = calendar(dan).year
        assertEquals(HttpStatusCode.OK, useMachine(dan).status)
        assertEquals(before + 150, calendar(dan).year)
        clock.now += day
        assertEquals(0, calendar(dan).freeMachines)
    }

    private suspend fun ApplicationTestBuilder.startOn(attacker: P, defenderId: Long, units: List<Int> = listOf(1)): HttpResponse =
        client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
            StartFight(defenderId, units, 2, "fight save", attacker.id, 1)), attacker.token)

    private suspend fun ApplicationTestBuilder.joinAs(p: P, fightId: Long, role: String, units: List<Int> = listOf(7)): HttpResponse =
        client.postJson("/online/fights/$fightId/join", json.encodeToString(JoinFight.serializer(), JoinFight(role, 4, units)), p.token)

    private suspend fun ApplicationTestBuilder.ask(p: P, targetId: Long): HttpResponse =
        client.postJson("/online/permissions", """{"targetId":$targetId}""", p.token)

    private fun fightIdOf(response: HttpResponse, text: String) = json.decodeFromString(FightInfo.serializer(), text).id

    /** Ana becomes Bob's vassal */
    private suspend fun ApplicationTestBuilder.anaServesBob(ana: P, bob: P) {
        assertEquals(HttpStatusCode.OK, choose(bob, takeCapital(bob, ana.id), ChoiceMade("Vassal")).status)
    }

    /** Ends fight [fightId] with no capital taken, by [by], whose turn it is */
    private suspend fun ApplicationTestBuilder.endFight(by: P, fightId: Long, defenderId: Long) {
        val fight = json.decodeFromString(Fight.serializer(), client.get("/online/fights/$fightId") { header("Authorization", "Bearer ${by.token}") }.bodyAsText())
        val turn = client.postJson("/online/fights/$fightId/turn", json.encodeToString(TurnUpload.serializer(),
            TurnUpload(fight.info.version, "end", defenderId, 1, fight.info.players,
                ending = FightEnding("held", listOf(EndingLand(defenderId, "after", land(defenderId)!!.version))))), by.token)
        assertEquals(turn.bodyAsText(), HttpStatusCode.OK, turn.status)
    }

    @Test
    fun aVassalNeedsPermission() = testApplication {
        val (ana, bob, cleo) = world()
        anaServesBob(ana, bob)
        val refused = startOn(ana, cleo.id)
        assertEquals(HttpStatusCode.Forbidden, refused.status)
        assertEquals("Ask Bob first", problem(refused))
        assertEquals(HttpStatusCode.OK, ask(ana, cleo.id).status)
        assertEquals(HttpStatusCode.Conflict, ask(ana, cleo.id).status)
        val request = ties(bob).requests.single()
        assertEquals(Permission(request.id, ana.id, cleo.id, "Waiting"), request)
        assertEquals(HttpStatusCode.Forbidden, client.postJson("/online/permissions/${request.id}/approve", "", cleo.token).status)
        assertEquals(HttpStatusCode.OK, client.postJson("/online/permissions/${request.id}/approve", "", bob.token).status)
        val started = startOn(ana, cleo.id)
        assertEquals(started.bodyAsText(), HttpStatusCode.OK, started.status)
        assertEquals("Used", ties(ana).myRequests.single().state)
        endFight(ana, fightIdOf(started, started.bodyAsText()), cleo.id)
        assertEquals(HttpStatusCode.Forbidden, startOn(ana, cleo.id, listOf(2)).status)
    }

    @Test
    fun aDeniedRequestStaysClosed() = testApplication {
        val (ana, bob, cleo) = world()
        anaServesBob(ana, bob)
        ask(ana, cleo.id)
        val request = ties(bob).requests.single()
        assertEquals(HttpStatusCode.OK, client.postJson("/online/permissions/${request.id}/deny", "", bob.token).status)
        assertEquals(HttpStatusCode.Conflict, client.postJson("/online/permissions/${request.id}/approve", "", bob.token).status)
        assertEquals("Denied", ties(ana).myRequests.single().state)
        assertEquals(HttpStatusCode.Forbidden, startOn(ana, cleo.id).status)
    }

    @Test
    fun onlyAVassalAsks() = testApplication {
        val (ana, _, cleo) = world()
        assertEquals(HttpStatusCode.Forbidden, ask(ana, cleo.id).status)
    }

    @Test
    fun aVassalDoesNotHelp() = testApplication {
        val (ana, bob, cleo) = world()
        anaServesBob(ana, bob)
        val onCleo = startOn(bob, cleo.id, listOf(2))
        val fightId = fightIdOf(onCleo, onCleo.bodyAsText())
        val helping = joinAs(ana, fightId, "Helper")
        assertEquals(HttpStatusCode.Forbidden, helping.status)
        assertEquals("A vassal does not join other fights", problem(helping))
        assertEquals(HttpStatusCode.Forbidden, joinAs(ana, fightId, "Attacker").status)
        ask(ana, cleo.id)
        client.postJson("/online/permissions/${ties(bob).requests.single().id}/approve", "", bob.token)
        assertEquals(HttpStatusCode.OK, joinAs(ana, fightId, "Attacker").status)
    }

    @Test
    fun aMasterDoesNotAttackTheirVassal() = testApplication {
        val (ana, bob, cleo) = world()
        anaServesBob(ana, bob)
        assertEquals(HttpStatusCode.Forbidden, startOn(bob, ana.id, listOf(2)).status)
        val onAna = startOn(cleo, ana.id)
        assertEquals(HttpStatusCode.Forbidden, joinAs(bob, fightIdOf(onAna, onAna.bodyAsText()), "Attacker").status)
    }

    @Test
    fun aHolderDoesNotAttackTheirTakenLand() = testApplication {
        val (ana, bob) = world()
        deport(bob, takeCapital(bob, ana.id), ana.id)
        val taken = players().single { it.heldBy == bob.id }
        assertEquals(HttpStatusCode.Forbidden, startOn(bob, taken.id, listOf(2)).status)
    }

    @Test
    fun aMasterHelpsTheirVassalFromAfar() = testApplication {
        val (_, bob, cleo, dan) = world()
        // Cleo serves Dan, who does not touch her (a tie made directly: capitals are taken only by neighbours)
        DriverManager.getConnection("jdbc:sqlite:${db.absolutePath}").use { connection ->
            connection.createStatement().use { it.executeUpdate("INSERT INTO ties (vassal_id, master_id, since, lock_until) VALUES (${cleo.id}, ${dan.id}, 0, 0)") }
        }
        val onCleo = startOn(bob, cleo.id)
        val fightId = fightIdOf(onCleo, onCleo.bodyAsText())
        val helping = joinAs(dan, fightId, "Helper")
        assertEquals(helping.bodyAsText(), HttpStatusCode.OK, helping.status)
    }

    @Test
    fun revoltAfterTheLock() = testApplication {
        val (ana, bob) = world()
        anaServesBob(ana, bob)
        val early = client.postJson("/online/revolt", "", ana.token)
        assertEquals(HttpStatusCode.Conflict, early.status)
        assertTrue(problem(early), problem(early).startsWith("You can revolt from "))
        clock.now += 10 * minute
        assertEquals(HttpStatusCode.OK, client.postJson("/online/revolt", "", ana.token).status)
        assertEquals(0L, ties(ana).masterId)
        assertTrue(ties(bob).vassals.isEmpty())
        assertEquals(HttpStatusCode.OK, startOn(bob, ana.id, listOf(2)).status)
        assertEquals(HttpStatusCode.Conflict, client.postJson("/online/revolt", "", ana.token).status)
    }

    /** Owner 2026-12-15: Bob took Ana's land; Eve, next to it and two hexes from Bob, can then be attacked from its side */
    @Test
    fun aTakenLandsNeighbourCanBeAttacked() = testApplication {
        val (ana, bob) = world()
        val eve = player("Eve")
        clock.now += 8 * day
        suspend fun attackEve() = client.postJson("/online/fights", json.encodeToString(StartFight.serializer(),
            StartFight(eve.id, listOf(2), 2, "fight save", bob.id, 1)), bob.token)
        val before = attackEve()
        assertEquals(before.bodyAsText(), HttpStatusCode.BadRequest, before.status)
        assertEquals(HttpStatusCode.OK, deport(bob, takeCapital(bob, ana.id), ana.id).status)
        val after = attackEve()
        assertEquals(after.bodyAsText(), HttpStatusCode.OK, after.status)
    }
}
