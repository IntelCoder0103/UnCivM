package com.unciv.app.server.online

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import kotlinx.serialization.json.Json
import java.io.File

/** The online routes as the real server installs them, on [db] and [world] */
fun ApplicationTestBuilder.onlineServer(db: File, world: File = testWorld(), adminKey: String? = null,
                                       clock: () -> Long = System::currentTimeMillis, clearBarbariansFirst: Boolean = false) {
    application {
        install(ContentNegotiation) { json() }
        routing { onlineRoutes(OnlineStore(db, clearBarbariansFirst), OnlineWorld(world), adminKey, clock) }
    }
}

/** A clock a test can move */
class TestClock(var now: Long = 1_000_000_000L) : () -> Long {
    override fun invoke() = now
}

/** A world file whose player hexes are every hex within [radius] of the middle; countries Rome and Greece */
fun testWorld(radius: Int = 3): File {
    val slots = ArrayList<Slot>()
    for (x in -radius..radius) for (y in -radius..radius) {
        val distance = if (x * y >= 0) maxOf(Math.abs(x), Math.abs(y)) else Math.abs(x) + Math.abs(y)
        if (distance <= radius) slots += Slot(x, y)
    }
    val file = File.createTempFile("world", ".json").apply { deleteOnExit() }
    file.writeText(Json.encodeToString(WorldFile.serializer(), WorldFile("test map", slots, listOf("Rome", "Greece"))))
    return file
}

suspend fun HttpClient.postJson(path: String, body: String, token: String? = null): HttpResponse = post(path) {
    contentType(ContentType.Application.Json)
    if (token != null) header("Authorization", "Bearer $token")
    setBody(body)
}

suspend fun problem(response: HttpResponse): String = Json.decodeFromString(Problem.serializer(), response.bodyAsText()).message
