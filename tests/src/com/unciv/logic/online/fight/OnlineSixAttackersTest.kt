package com.unciv.logic.online.fight

import com.unciv.app.server.online.TestClock
import com.unciv.app.server.online.onlineServer
import com.unciv.app.server.online.testWorld
import com.unciv.logic.online.OnlineClient
import com.unciv.logic.online.OnlineLands
import com.unciv.logic.online.OnlineResult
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
class OnlineSixAttackersTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val db = File.createTempFile("online", ".db").apply { delete(); deleteOnExit() }
    private val clock = TestClock()

    @Test
    fun sixAttackersAndADefenderFinish() = testApplication {
        onlineServer(db, testWorld(), clock = clock)
        // Ana gets the middle hex; the six others all touch her
        val bots = listOf("Ana", "Bob", "Carl", "Dan", "Eve", "Fay", "Gus").map { OnlineBot.create(OnlineClient("http://localhost", "", client), it) }
        clock.now += 8 * 24 * 3_600_000L
        val ana = bots.first()
        val attackers = bots.drop(1)
        val fight = attackers.first().attack(ana)
        for (bot in attackers.drop(1)) bot.join(fight, ana)

        var info = fight
        var uploads = 0
        while (info.state == "Running") {
            val bot = bots.first { it.id == info.currentPlayer }
            val played = bot.playIfDue(fight.id, clock.now)
            assertTrue("$played", played is OnlineResult.Ok)
            info = (played as OnlineResult.Ok).value
            assertTrue("the fight never ended", ++uploads < 200)
        }

        for (bot in bots) {
            val waiting = ok(bot.client.land(bot.id))
            // version 2 is each bot's founded capital; then the defender's land is written once, at the end, and the
            // others moved on once when their units left
            assertEquals(3, waiting.version)
            if (bot.id != info.defenderId) {
                assertEquals("${bot.me.username}: a delivery waits", 1, waiting.deliveries.size)
                ok(OnlineLands.settle(bot.client, bot.id))
            }
            val land = ok(bot.client.land(bot.id))
            assertEquals(emptyList<Int>(), land.away)
            val units = OnlineLands.open(land).getCivilization(bot.id.toString()).units.getCivUnits().map { it.id }.toList()
            assertEquals("${bot.me.username}: a unit in two places", units.distinct(), units)
            assertTrue("${bot.me.username} has more units than they had", units.size <= 3)
        }
        assertTrue("${info.result}", info.result!!.startsWith("The attackers won.") || info.result!!.startsWith("The defence won."))
    }
}
