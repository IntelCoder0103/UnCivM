package com.unciv.app.server.online

import com.unciv.logic.files.MapSaver
import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.logic.online.world.OnlineWorldMaker
import com.unciv.models.ruleset.RulesetCache
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The server copies the game's hex maths; this pins the copy to the game on a real world */
@RunWith(GdxTestRunner::class)
class OnlineWorldHexTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    @Test
    fun neighboursMatchTheGame() {
        val made = OnlineWorldMaker.make(5L)
        val file = File.createTempFile("world", ".json").apply { deleteOnExit(); writeText(OnlineWorldMaker.toJson(made)) }
        val world = OnlineWorld(file)
        val map = MapSaver.mapFromSavedString(made.map).apply { setTransients(RulesetCache.getVanillaRuleset(), false) }
        val slots = world.slots.toSet()
        for (slot in world.slots) {
            val tile = map[HexCoord.of(slot.x, slot.y)]
            val game = tile.neighbors.map { Slot(it.position.x, it.position.y) }.filter { it in slots }.toSet()
            assertEquals("neighbours of $slot", game, world.neighbours(slot).filter { it in slots }.toSet())
            for (other in game) assertEquals(1, world.distance(slot, other))
        }
        val far = map[HexCoord.of(world.slots.first().x, world.slots.first().y)]
        for (slot in world.slots.take(50))
            assertEquals(far.aerialDistanceTo(map[HexCoord.of(slot.x, slot.y)]), world.distance(world.slots.first(), slot))
    }
}
