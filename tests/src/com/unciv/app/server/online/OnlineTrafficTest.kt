package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

/** The world's player list is the biggest answer a player keeps asking for: it is packed, and not sent again unchanged */
class OnlineTrafficTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }

    private suspend fun ApplicationTestBuilder.joined(name: String, nation: String = "Rome") {
        val token = Json.decodeFromString(Login.serializer(),
            client.postJson("/online/register", """{"username":"$name","password":"secret1"}""").bodyAsText()).token
        client.postJson("/online/country", """{"nation":"$nation"}""", token)
    }

    private suspend fun ApplicationTestBuilder.tenPlayers() {
        for (i in 1..10) joined("Player$i", if (i % 2 == 0) "Rome" else "Greece")
    }

    @Test
    fun aBigAnswerIsGzippedForAnAppThatAsks() = testApplication {
        onlineServer(db, testWorld())
        tenPlayers()
        val plain = client.get("/online/world/players").bodyAsText()
        assertTrue("the list should be big enough to pack, was ${plain.length} bytes", plain.length > 1024)

        val packed = client.get("/online/world/players") { header(HttpHeaders.AcceptEncoding, "gzip") }
        assertEquals("gzip", packed.headers[HttpHeaders.ContentEncoding])
        val bytes = packed.bodyAsBytes()
        assertTrue("packed ${bytes.size} should be well under plain ${plain.length}", bytes.size * 2 < plain.length)
        assertEquals(plain, GZIPInputStream(bytes.inputStream()).readBytes().decodeToString())
    }

    @Test
    fun aTinyAnswerIsNotPacked() = testApplication {
        onlineServer(db, testWorld())
        val nations = client.get("/online/world/nations") { header(HttpHeaders.AcceptEncoding, "gzip") }
        assertNull(nations.headers[HttpHeaders.ContentEncoding])
        assertEquals("""["Rome","Greece"]""", nations.bodyAsText())
    }

    @Test
    fun anUnchangedPlayerListIsNotSentAgain() = testApplication {
        onlineServer(db, testWorld())
        tenPlayers()
        val first = client.get("/online/world/players")
        val tag = first.headers[HttpHeaders.ETag]
        assertNotNull(tag)

        val again = client.get("/online/world/players") { header(HttpHeaders.IfNoneMatch, tag!!) }
        assertEquals(HttpStatusCode.NotModified, again.status)
        assertEquals(0, again.bodyAsBytes().size)
    }

    @Test
    fun aChangedPlayerListComesBackInFull() = testApplication {
        onlineServer(db, testWorld())
        joined("Ana")
        val tag = client.get("/online/world/players").headers[HttpHeaders.ETag]!!

        joined("Bob", "Greece")
        val changed = client.get("/online/world/players") { header(HttpHeaders.IfNoneMatch, tag) }
        assertEquals(HttpStatusCode.OK, changed.status)
        assertNotEquals(tag, changed.headers[HttpHeaders.ETag])
        val players = Json.decodeFromString(Players.serializer(), changed.bodyAsText()).players
        assertEquals(listOf("Ana", "Bob"), players.map { it.username }.sorted())
    }

    @Test
    fun aPackedListStillAnswersNotModified() = testApplication {
        onlineServer(db, testWorld())
        tenPlayers()
        val tag = client.get("/online/world/players") { header(HttpHeaders.AcceptEncoding, "gzip") }.headers[HttpHeaders.ETag]!!
        val again = client.get("/online/world/players") {
            header(HttpHeaders.AcceptEncoding, "gzip")
            header(HttpHeaders.IfNoneMatch, tag)
        }
        assertEquals(HttpStatusCode.NotModified, again.status)
    }
}
