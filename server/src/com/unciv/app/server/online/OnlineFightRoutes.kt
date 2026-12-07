package com.unciv.app.server.online

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/** The fight calls, under /online (mounted by [onlineRoutes]). All need a login. */
fun Route.onlineFightRoutes(store: OnlineStore, fights: OnlineFightStore, clock: () -> Long) {
    post("/fights") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val request = call.receiveSmall(StartFight.serializer(), maxSaveBodyBytes) ?: return@post
        call.answer(fights.start(account, request, clock()))
    }
    get("/fights") {
        val account = call.account(store) ?: return@get call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        call.respond(fights.fightsOf(account.id))
    }
    get("/fights/running") {
        call.account(store) ?: return@get call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        call.respond(fights.running())
    }
    get("/fights/{id}") {
        val account = call.account(store) ?: return@get call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val fight = call.parameters["id"]?.toLongOrNull()?.let { fights.fight(it, account.id, clock()) }
            ?: return@get call.respond(HttpStatusCode.NotFound, Problem("No such fight"))
        call.respond(fight)
    }
    post("/fights/{id}/join") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["id"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such fight"))
        val request = call.receiveSmall(JoinFight.serializer()) ?: return@post
        call.answer(fights.join(account, id, request, clock()))
    }
    post("/fights/{id}/support") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["id"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such fight"))
        val ask = call.receiveSmall(SupportAsk.serializer()) ?: return@post
        call.answer(fights.askSupport(account, id, ask.vassalId, clock()))
    }
    post("/fights/{id}/support/send") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["id"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such fight"))
        val send = call.receiveSmall(SupportSend.serializer()) ?: return@post
        call.answer(fights.sendSupport(account, id, send))
    }
    post("/fights/{id}/support/{vassalId}/late") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["id"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such fight"))
        val vassalId = call.parameters["vassalId"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such vassal"))
        val send = call.receiveSmall(SupportSend.serializer()) ?: return@post
        call.answer(fights.sendLateSupport(account, id, vassalId, send, clock()))
    }
    post("/fights/{id}/turn") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["id"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such fight"))
        // an ending carries up to seven lands
        val upload = call.receiveSmall(TurnUpload.serializer(), 8 * maxSaveBodyBytes) ?: return@post
        call.answer(fights.turn(account, id, upload, clock()))
    }
}

private suspend inline fun <reified T : Any> ApplicationCall.answer(answer: FightAnswer<T>) = when (answer) {
    is FightAnswer.Done -> respond(answer.value)
    is FightAnswer.Refused -> respond(HttpStatusCode.fromValue(answer.status), Problem(answer.message))
}
