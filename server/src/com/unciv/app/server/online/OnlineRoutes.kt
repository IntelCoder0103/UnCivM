package com.unciv.app.server.online

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.DefaultJson
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.plugins.compression.minimumSize
import io.ktor.server.request.contentLength
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.security.MessageDigest

/** Usernames: 3 to 20 letters, digits or _, unique ignoring case. Passwords: at least 6 characters. */
private val usernamePattern = Regex("[A-Za-z0-9_]{3,20}")
private const val minPasswordLength = 6
private const val maxPasswordLength = 256
/** Every online request body is a few short fields; anything bigger is refused before it is read into memory */
private const val maxBodyBytes = 4096L
/** Land and fight saves are zipped games: a starter land is a few KB, a grown one more */
internal const val maxSaveBodyBytes = 1_048_576L
private val json = Json { ignoreUnknownKeys = true }
/** Answers smaller than this go unpacked */
private const val minPackedBytes = 1024L

/** A strong HTTP tag for [text]: equal texts, equal tags */
private fun tagOf(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
    return "\"" + digest.take(12).joinToString("") { "%02x".format(it) } + "\""
}

/** The online game's calls, all under /online. A logged-in call sends `Authorization: Bearer <token>`. */
fun Route.onlineRoutes(store: OnlineStore, world: OnlineWorld, adminKey: String? = null,
                       clock: () -> Long = System::currentTimeMillis) {
    val clocks = OnlineClockStore(store)
    val vassals = OnlineVassalStore(store, world, clocks)
    val fights = OnlineFightStore(store, world, vassals)
    get("/admin") { call.respondText(adminPageHtml, ContentType.Text.Html) }
    // no login: counts only, read from the database, so a broken database fails here too
    get("/health") { call.respond(Health("ok", store.players().size, fights.running().size, clock())) }
    route("/online") {
        // Big answers (the player list, saves) go packed to apps that ask; tiny ones are not worth it
        install(Compression) { gzip { minimumSize(minPackedBytes) } }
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
            when (store.chooseCountry(account, nation, clock(), world::nextSlot)) {
                is CountryPick.Chosen -> call.respond(me(store, account))
                CountryPick.AlreadyChosen -> call.respond(HttpStatusCode.Conflict, Problem("You already have a country"))
                CountryPick.WorldFull -> call.respond(HttpStatusCode.ServiceUnavailable, Problem("The world is full"))
            }
        }
        post("/country/change") {
            val account = call.account(store)
                ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
            val nation = call.receiveSmall(CountryChoice.serializer())?.nation ?: return@post
            if (nation !in world.nations) return@post call.respond(HttpStatusCode.BadRequest, Problem("Unknown country"))
            when (val answer = clocks.changeCountry(account, nation)) {
                is FightAnswer.Done -> call.respond(me(store, account))
                is FightAnswer.Refused -> call.respond(HttpStatusCode.fromValue(answer.status), Problem(answer.message))
            }
        }
        get("/lands/{id}") {
            val id = call.parameters["id"]?.toLongOrNull()
                ?: return@get call.respond(HttpStatusCode.BadRequest, Problem("Unknown player"))
            val land = store.land(id) ?: return@get call.respond(HttpStatusCode.NotFound, Problem("No land yet"))
            call.respond(land)
        }
        /** What waits to come home from fights, without the land save: an open land asks often */
        get("/land/deliveries") {
            val account = call.account(store)
                ?: return@get call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
            call.respond(store.deliveries(account.id))
        }
        put("/land") {
            val account = call.account(store)
                ?: return@put call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
            val upload = call.receiveSmall(LandUpload.serializer(), maxSaveBodyBytes) ?: return@put
            when (val answer = fights.putLand(account, upload, clock())) {
                is FightAnswer.Done -> call.respond(answer.value)
                is FightAnswer.Refused -> call.respond(HttpStatusCode.fromValue(answer.status), Problem(answer.message))
            }
        }
        onlineFightRoutes(store, fights, clock)
        onlineVassalRoutes(store, vassals, fights, clock)
        get("/settings") { call.respond(store.settings()) }
        onlineCalendarRoutes(store, clocks, clock)
        onlineAdminRoutes(store, clocks, adminKey, clock)
        route("/world") {
            get("/map") { call.respondText(world.mapText) }
            get("/nations") { call.respond(world.nations) }
            get("/players") {
                // Apps ask every 30 seconds: an unchanged list answers "not modified" with no body
                val text = DefaultJson.encodeToString(Players.serializer(), Players(store.players()))
                val tag = tagOf(text)
                call.response.header(HttpHeaders.ETag, tag)
                if (call.request.headers[HttpHeaders.IfNoneMatch]?.removePrefix("W/") == tag)
                    return@get call.respond(HttpStatusCode.NotModified)
                call.respondText(text, ContentType.Application.Json)
            }
        }
    }
}

private fun me(store: OnlineStore, account: Account): Me {
    val country = store.countryOf(account)
    val (camps, units) = store.barbariansOf(account.id)
    return Me(account.username, country?.nation, country?.x, country?.y, account.id, country?.immuneUntil ?: 0,
        country?.masterId ?: 0, country?.heldBy ?: 0, country?.clearing ?: false, camps, units)
}

private fun problemWith(credentials: Credentials): String? = when {
    !usernamePattern.matches(credentials.username) -> "A name has 3 to 20 letters, digits or _"
    credentials.password.length < minPasswordLength -> "A password has at least $minPasswordLength characters"
    credentials.password.length > maxPasswordLength -> "A password has at most $maxPasswordLength characters"
    else -> null
}

/** Reads a JSON body of at most [maxBodyBytes]; answers 413 or 400 itself and returns null when it is too big or broken */
internal suspend fun <T> ApplicationCall.receiveSmall(serializer: KSerializer<T>, maxBytes: Long = maxBodyBytes): T? {
    val declared = request.contentLength()
    if (declared != null && declared > maxBytes) {
        respond(HttpStatusCode.PayloadTooLarge, Problem("Request too large"))
        return null
    }
    val bytes = receiveChannel().readRemaining(maxBytes + 1).readByteArray()
    if (bytes.size > maxBytes) {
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
