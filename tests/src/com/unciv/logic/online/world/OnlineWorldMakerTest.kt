package com.unciv.logic.online.world

import com.unciv.logic.files.MapSaver
import com.unciv.logic.map.HexCoord
import com.unciv.models.ruleset.RulesetCache
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class OnlineWorldMakerTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    companion object {
        /** Making a world takes a few seconds: once per test class */
        private val world: OnlineWorldFile by lazy { OnlineWorldMaker.make(3L) }
    }

    private fun loadMap() = MapSaver.mapFromSavedString(world.map).apply { setTransients(RulesetCache.getVanillaRuleset(), false) }

    @Test
    fun slotsAreLandOnOneLandmass() {
        val map = loadMap()
        assertTrue("a world has room for many players", world.slots.size > 500)
        val tiles = world.slots.map { map[HexCoord.of(it.x, it.y)] }
        assertTrue(tiles.all { it.isLand && !it.isImpassible() })
        assertEquals(1, tiles.map { it.getContinent() }.toSet().size)
    }

    @Test
    fun slotsAreConnected() {
        val map = loadMap()
        val slots = world.slots.map { HexCoord.of(it.x, it.y) }.toSet()
        val reached = HashSet<HexCoord>()
        val queue = ArrayDeque(listOf(slots.first()))
        while (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            if (!reached.add(next)) continue
            map[next].neighbors.map { it.position }.filter { it in slots && it !in reached }.forEach { queue.add(it) }
        }
        assertEquals(slots.size, reached.size)
    }

    @Test
    fun nationsAreTheVanillaMajors() {
        assertEquals(25, world.nations.size)
        assertTrue("Rome" in world.nations)
        assertTrue(world.nations.none { it == "Barbarians" || it == "Spectator" || it == "Venice" })
    }

    @Test
    fun sameSeedSameWorld() {
        val again = OnlineWorldMaker.make(3L)
        assertEquals(world.slots, again.slots)
        assertEquals(world.nations, again.nations)
    }

    @Test
    fun survivesJson() {
        val read = OnlineWorldMaker.fromJson(OnlineWorldMaker.toJson(world))
        assertEquals(world.map, read.map)
        assertEquals(world.slots, read.slots)
        assertEquals(world.nations, read.nations)
    }
}
