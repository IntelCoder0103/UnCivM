package com.unciv.ui.screens.online

import com.unciv.app.server.online.onlineServer
import com.unciv.app.server.online.testWorld
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineResult
import com.unciv.models.metadata.OnlineSettings
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class OnlineEntryTest {
    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }

    private fun ApplicationTestBuilder.clientFor(settings: OnlineSettings) = OnlineClient("http://localhost", settings.token, client)

    private suspend fun ApplicationTestBuilder.loggedIn(): OnlineSettings {
        val token = (OnlineClient("http://localhost", "", client).register("Ana", "secret1") as OnlineResult.Ok).value.token
        return OnlineSettings().apply { username = "Ana"; this.token = token }
    }

    @Test
    fun noTokenGoesToLogin() = testApplication {
        onlineServer(db, testWorld())
        val settings = OnlineSettings()
        assertEquals(Destination.Login, OnlineEntry.decide(clientFor(settings), settings))
    }

    @Test
    fun noCountryGoesToChoose() = testApplication {
        onlineServer(db, testWorld())
        val settings = loggedIn()
        assertEquals(Destination.ChooseCountry, OnlineEntry.decide(clientFor(settings), settings))
    }

    @Test
    fun countryGoesToWorld() = testApplication {
        onlineServer(db, testWorld())
        val settings = loggedIn()
        clientFor(settings).chooseCountry("Rome")
        assertEquals(Destination.World, OnlineEntry.decide(clientFor(settings), settings))
    }

    @Test
    fun unknownTokenGoesToLoginAndForgetsIt() = testApplication {
        onlineServer(db, testWorld())
        val settings = OnlineSettings().apply { username = "Ana"; token = "made-up" }
        assertEquals(Destination.Login, OnlineEntry.decide(clientFor(settings), settings))
        assertEquals("", settings.token)
        assertEquals("Ana", settings.username) // kept, to fill in the login form
    }

    @Test
    fun downServerGoesToNoConnection() = runBlocking {
        val settings = OnlineSettings().apply { token = "abc" }
        assertEquals(Destination.NoConnection, OnlineEntry.decide(OnlineClient("http://localhost:1", "abc"), settings))
        assertEquals("abc", settings.token) // nothing lost
    }
}
