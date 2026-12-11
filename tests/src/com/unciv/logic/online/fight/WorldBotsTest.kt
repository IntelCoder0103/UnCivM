package com.unciv.logic.online.fight

import com.unciv.app.server.online.OnlineStore
import com.unciv.app.server.online.TestClock
import com.unciv.app.server.online.WorldSettings
import com.unciv.app.server.online.onlineServer
import com.unciv.app.server.online.testWorld
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.fight.OnlineBot.Companion.ok
import com.unciv.testing.GdxTestRunner
import io.ktor.server.testing.testApplication
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(GdxTestRunner::class)
class WorldBotsTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()

    @Test
    fun aWorldBotCanBeAttackedAtOnceAndPlaysItsOwnDefence() = testApplication {
        // the real server's rules: new players are protected for a week, and lands with barbarians cannot fight
        OnlineStore(db).saveSettings(WorldSettings(immuneHours = 168))
        onlineServer(db, testWorld(), clock = clock, clearBarbariansFirst = true)
        val ana = WorldBots.open(OnlineClient("http://localhost", "", client), "Ana", "Rome", db)
        val bob = WorldBots.open(OnlineClient("http://localhost", "", client), "Bob", "Greece", db)
        assertEquals(0L, bob.player().immuneUntil)
        assertTrue("Bob's camps are gone", !bob.player().clearing)

        // no waiting for the protection to run out
        val fight = ana.attack(bob)
        var info = fight
        var bobPlayed = 0
        var rounds = 0
        while (info.state == "Running") {
            val happened = WorldBots.serveOnce(listOf(ana, bob), clock.now)
            bobPlayed += happened.count { it.startsWith("Bob played") }
            info = ok(ana.play.latest(fight.id))
            assertTrue("the fight never ended", ++rounds < 200)
        }
        assertTrue("Bob defended by himself", bobPlayed > 0)
        assertEquals("Ended", info.state)
    }
}
