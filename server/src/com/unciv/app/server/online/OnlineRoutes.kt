package com.unciv.app.server.online

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentLength
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** Usernames: 3 to 20 letters, digits or _, unique ignoring case. Passwords: at least 6 characters. */
private val usernamePattern = Regex("[A-Za-z0-9_]{3,20}")
private const val minPasswordLength = 6
private const val maxPasswordLength = 256
/** Every online request body is a few short fields; anything bigger is refused before it is read into memory */
private const val maxBodyBytes = 4096L
private val json = Json { ignoreUnknownKeys = true }

/** The online game's calls, all under /online. A logged-in call sends `Authorization: Bearer <token>`. */
fun Route.onlineRoutes(store: OnlineStore, world: OnlineWorld) {
    route("/online") {
        post("/register") {
            val credentials = call.receiveSmall(Credentials.serializer()) ?: return@post
            problemWith(credentials)?.let { return@post call.respond(HttpStatusCode.BadRequest, Problem(it)) }
            val token = store.register(credentials.username, credentials.password)
                ?: return@post call.respond(HttpStatusCode.Conflict, Problem("That name is taken"))
            call.respond(Login(token))
        }
        post("/login") {
            val credentials = call.receiveSmall(Credentials.serializer()) ?: return@post
            if (credentials.username.length > 20 || credentials.password.length > maxPasswordLength)
                return@post call.respond(HttpStatusCode.BadRequest, Problem("Wrong name or password"))
            val token = store.login(credentials.username, credentials.password)
                ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Wrong name or password"))
            call.respond(Login(token))
        }
        get("/me") {
            val account = call.account(store)
                ?: return@get call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
            call.respond(me(store, account))
        }
        post("/country") {
            val account = call.account(store)
                ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
            val nation = call.receiveSmall(CountryChoice.serializer())?.nation ?: return@post
            if (nation !in world.nations) return@post call.respond(HttpStatusCode.BadRequest, Problem("Unknown country"))
            when (store.chooseCountry(account, nation, world::nextSlot)) {
                is Choice.Chosen -> call.respond(me(store, account))
                Choice.AlreadyChosen -> call.respond(HttpStatusCode.Conflict, Problem("You already have a country"))
                Choice.WorldFull -> call.respond(HttpStatusCode.ServiceUnavailable, Problem("The world is full"))
            }
        }
        route("/world") {
            get("/map") { call.respondText(world.mapText) }
            get("/nations") { call.respond(world.nations) }
            get("/players") { call.respond(Players(store.players())) }
        }
    }
}

private fun me(store: OnlineStore, account: Account): Me {
    val country = store.countryOf(account)
    return Me(account.username, country?.nation, country?.x, country?.y)
}

private fun problemWith(credentials: Credentials): String? = when {
    !usernamePattern.matches(credentials.username) -> "A name has 3 to 20 letters, digits or _"
    credentials.password.length < minPasswordLength -> "A password has at least $minPasswordLength characters"
    credentials.password.length > maxPasswordLength -> "A password has at most $maxPasswordLength characters"
    else -> null
}

/** Reads a JSON body of at most [maxBodyBytes]; answers 413 or 400 itself and returns null when it is too big or broken */
private suspend fun <T> ApplicationCall.receiveSmall(serializer: KSerializer<T>): T? {
    val declared = request.contentLength()
    if (declared != null && declared > maxBodyBytes) {
        respond(HttpStatusCode.PayloadTooLarge, Problem("Request too large"))
        return null
    }
    val bytes = receiveChannel().readRemaining(maxBodyBytes + 1).readByteArray()
    if (bytes.size > maxBodyBytes) {
        respond(HttpStatusCode.PayloadTooLarge, Problem("Request too large"))
        return null
    }
    return try {
        json.decodeFromString(serializer, bytes.decodeToString())
    } catch (_: Exception) {
        respond(HttpStatusCode.BadRequest, Problem("Unreadable request"))
        null
    }
}

internal fun ApplicationCall.account(store: OnlineStore): Account? {
    val token = request.headers["Authorization"]?.removePrefix("Bearer")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return store.accountOf(token)
}
