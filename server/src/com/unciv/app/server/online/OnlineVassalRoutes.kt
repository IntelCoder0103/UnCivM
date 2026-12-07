package com.unciv.app.server.online

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put

/** Choices, ties and taken lands, under /online (mounted by [onlineRoutes]). All need a login. */
fun Route.onlineVassalRoutes(store: OnlineStore, vassals: OnlineVassalStore, fights: OnlineFightStore, clock: () -> Long) {
    get("/ties") {
        val account = call.account(store) ?: return@get call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        call.respond(vassals.ties(account.id, clock()))
    }
    post("/choices/{fightId}/reserve") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["fightId"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such choice"))
        call.answer(vassals.reserve(account, id, clock()))
    }
    post("/choices/{fightId}") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["fightId"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such choice"))
        // a Deport or Merge carries two lands
        val made = call.receiveSmall(ChoiceMade.serializer(), 2 * maxSaveBodyBytes) ?: return@post
        call.answer(vassals.choose(account, id, made, clock()))
    }
    post("/held/{id}/controller") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["id"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such land"))
        val switch = call.receiveSmall(ControllerSwitch.serializer()) ?: return@post
        call.answer(vassals.setController(account, id, switch.on))
    }
    post("/permissions") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val request = call.receiveSmall(PermissionRequest.serializer()) ?: return@post
        call.answer(vassals.ask(account, request.targetId))
    }
    for ((path, approve) in listOf("approve" to true, "deny" to false))
        post("/permissions/{id}/$path") {
            val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
            val id = call.parameters["id"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such request"))
            call.answer(vassals.decide(account, id, approve))
        }
    post("/revolt") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        call.answer(vassals.revolt(account, clock()))
    }
    post("/vassals/{id}/tribute") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["id"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("No such vassal"))
        val setting = call.receiveSmall(TributeSetting.serializer()) ?: return@post
        call.answer(vassals.setTribute(account, id, setting.percent))
    }
    post("/techs") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val gift = call.receiveSmall(TechGift.serializer()) ?: return@post
        call.answer(vassals.giveTech(account, gift, clock()))
    }
    /** A taken land, written by its holder like their own land */
    put("/lands/{id}") {
        val account = call.account(store) ?: return@put call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val id = call.parameters["id"]?.toLongOrNull() ?: return@put call.respond(HttpStatusCode.NotFound, Problem("No such land"))
        val upload = call.receiveSmall(LandUpload.serializer(), maxSaveBodyBytes) ?: return@put
        call.answer(fights.putHeldLand(account, id, upload, clock()))
    }
}

private suspend inline fun <reified T : Any> ApplicationCall.answer(answer: FightAnswer<T>) = when (answer) {
    is FightAnswer.Done -> respond(answer.value)
    is FightAnswer.Refused -> respond(HttpStatusCode.fromValue(answer.status), Problem(answer.message))
}
