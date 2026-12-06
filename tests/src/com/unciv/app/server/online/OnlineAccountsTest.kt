package com.unciv.app.server.online

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

class OnlineAccountsTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }

    @Test
    fun registerThenLogin() = testApplication {
        onlineServer(db)
        val registered = client.postJson("/online/register", """{"username":"Ana","password":"secret1"}""")
        assertEquals(HttpStatusCode.OK, registered.status)
        val loggedIn = client.postJson("/online/login", """{"username":"Ana","password":"secret1"}""")
        assertEquals(HttpStatusCode.OK, loggedIn.status)
        val token = Json.decodeFromString(Login.serializer(), loggedIn.bodyAsText()).token
        assertNotEquals("", token)
        val me = client.get("/online/me") { header("Authorization", "Bearer $token") }
        assertEquals(HttpStatusCode.OK, me.status)
        assertEquals(Me("Ana", id = 1), Json.decodeFromString(Me.serializer(), me.bodyAsText()))
    }

    @Test
    fun wrongPasswordRefused() = testApplication {
        onlineServer(db)
        client.postJson("/online/register", """{"username":"Ana","password":"secret1"}""")
        val response = client.postJson("/online/login", """{"username":"Ana","password":"secret2"}""")
        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals("Wrong name or password", problem(response))
    }

    @Test
    fun usernameIsUniqueIgnoringCase() = testApplication {
        onlineServer(db)
        client.postJson("/online/register", """{"username":"Bob","password":"secret1"}""")
        val response = client.postJson("/online/register", """{"username":"bob","password":"secret1"}""")
        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals("That name is taken", problem(response))
    }

    @Test
    fun badNamesRefused() = testApplication {
        onlineServer(db)
        for (body in listOf("""{"username":"ab","password":"secret1"}""", """{"username":"a b","password":"secret1"}""",
                """{"username":"${"a".repeat(21)}","password":"secret1"}""", """{"username":"Cleo","password":"12345"}"""))
            assertEquals(body, HttpStatusCode.BadRequest, client.postJson("/online/register", body).status)
    }

    @Test
    fun meNeedsAToken() = testApplication {
        onlineServer(db)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/online/me").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/online/me") { header("Authorization", "Bearer made-up") }.status)
    }

    @Test
    fun passwordIsNotStoredInClear() = testApplication {
        onlineServer(db)
        client.postJson("/online/register", """{"username":"Ana","password":"verysecret"}""")
        assertFalse(String(db.readBytes(), Charsets.ISO_8859_1).contains("verysecret"))
    }

    @Test
    fun oversizedRequestIsRefused() = testApplication {
        onlineServer(db)
        val huge = """{"username":"Ana","password":"${"x".repeat(100_000)}"}"""
        assertEquals(HttpStatusCode.PayloadTooLarge, client.postJson("/online/register", huge).status)
        assertEquals(HttpStatusCode.PayloadTooLarge, client.postJson("/online/login", huge).status)
    }

    @Test
    fun overlongCredentialsRefused() = testApplication {
        onlineServer(db)
        val longPassword = "p".repeat(300)
        val register = client.postJson("/online/register", """{"username":"Ana","password":"$longPassword"}""")
        assertEquals(HttpStatusCode.BadRequest, register.status)
        val login = client.postJson("/online/login", """{"username":"${"A".repeat(100)}","password":"secret1"}""")
        assertEquals(HttpStatusCode.BadRequest, login.status)
    }

    @Test
    fun brokenJsonIsABadRequest() = testApplication {
        onlineServer(db)
        assertEquals(HttpStatusCode.BadRequest, client.postJson("/online/register", "{not json").status)
    }
}
