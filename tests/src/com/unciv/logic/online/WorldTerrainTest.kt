package com.unciv.logic.online

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import com.unciv.logic.online.WorldTerrain.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-11: "background is natural infinite world terrain including ocean, forests, rivers, snowy desert and
 *  all" and "so terrain expands as number of users grow": land wherever players live, running out into the sea past
 *  them, its kinds of terrain changing from region to region. */
class WorldTerrainTest {
    /** The first [count] hexes of a world filled ring by ring from the middle, as the server places players */
    private fun settled(count: Int): List<HexCoord> {
        val hexes = mutableListOf<HexCoord>()
        var radius = 0
        while (hexes.size < count) {
            for (x in -radius..radius) for (y in -radius..radius)
                if (distance(HexCoord(0, 0), HexCoord(x, y)) == radius && hexes.size < count) hexes += HexCoord(x, y)
            radius++
        }
        return hexes
    }

    private fun distance(a: HexCoord, b: HexCoord) = HexMath.getDistance(a, b)

    private fun centre(hex: HexCoord) = HexMath.hex2WorldCoords(hex)

    @Test
    fun everyPlayerLivesOnLand() {
        val players = settled(400)
        val terrain = WorldTerrain(players)
        for (hex in players) assertFalse("$hex", terrain.isWater(hex))
    }

    @Test
    fun theLandRunsOutIntoTheSeaPastThePlayers() {
        val players = settled(60)   // radius 4
        val terrain = WorldTerrain(players)
        val far = (0 until 360 step 5).map { angle ->
            val a = Math.toRadians(angle.toDouble())
            terrain.kind((40 * Math.cos(a)).toFloat(), (40 * Math.sin(a)).toFloat())   // about 23 hexes out
        }
        val sea = far.count { it == Kind.DeepSea || it == Kind.Shallows }
        assertTrue("$sea of ${far.size}", sea >= far.size * 0.85)
    }

    @Test
    fun theLandGrowsWithThePlayers() {
        val few = settled(20)
        val outside = HexCoord(8, 0)
        assertTrue(WorldTerrain(few).isWater(outside))
        val many = settled(300)
        assertTrue(outside in many)
        assertFalse(WorldTerrain(many).isWater(outside))
    }

    @Test
    fun aBigWorldHasManyKindsOfLand() {
        val terrain = WorldTerrain(settled(3000))
        val kinds = mutableSetOf<Kind>()
        for (x in -50..50 step 2) for (y in -50..50 step 2) kinds += terrain.kind(x.toFloat(), y.toFloat())
        val land = kinds - setOf(Kind.DeepSea, Kind.Shallows)
        assertTrue("$land", land.size >= 5)
        assertTrue("$kinds", Kind.DeepSea in kinds || Kind.Shallows in kinds)
    }

    @Test
    fun theWeightsShareOutEachPoint() {
        val terrain = WorldTerrain(settled(500))
        val weights = FloatArray(Kind.entries.size)
        for (x in -30..30 step 3) for (y in -30..30 step 3) {
            terrain.weights(x.toFloat(), y.toFloat(), weights)
            assertTrue(weights.all { it >= 0f })
            assertEquals(1f, weights.sum(), 1e-4f)
            assertEquals(terrain.kind(x.toFloat(), y.toFloat()).ordinal, weights.indices.maxBy { weights[it] })
        }
    }

    @Test
    fun theSameWorldEveryTime() {
        val players = settled(200)
        val a = WorldTerrain(players)
        val b = WorldTerrain(players.reversed())
        for (x in -20..20) for (y in -20..20)
            assertEquals(a.kind(x * 0.7f, y * 0.7f), b.kind(x * 0.7f, y * 0.7f))
        val hex = players.last()
        assertFalse(a.isWater(hex))
        assertEquals(a.kind(centre(hex).x, centre(hex).y), b.kind(centre(hex).x, centre(hex).y))
    }

    /** Owner 2026-12-11 "it looks very repeating.. can we use better more dynamic background like you generated for
     *  mock-up before? (in dark light)": the world has heights for light and shade; mountains stand above the plains */
    @Test
    fun mountainsStandAboveThePlains() {
        val terrain = WorldTerrain(settled(3000))
        val weights = FloatArray(Kind.entries.size)
        val mountain = mutableListOf<Float>()
        val plain = mutableListOf<Float>()
        for (x in -50..50) for (y in -50..50) {
            val height = terrain.sample(x.toFloat(), y.toFloat(), weights)
            when (weights.indices.maxBy { weights[it] }) {
                Kind.Mountains.ordinal -> mountain += height
                Kind.Grass.ordinal -> plain += height
            }
            val again = FloatArray(Kind.entries.size)
            terrain.weights(x.toFloat(), y.toFloat(), again)
            assertTrue(again.contentEquals(weights))
        }
        assertTrue(mountain.isNotEmpty() && plain.isNotEmpty())
        assertTrue("${mountain.average()} vs ${plain.average()}", mountain.average() > plain.average() + 0.3)
    }

    /** The sea floor sinks smoothly away from the coast, with no step where the land's reach ends (a step shows as a
     *  dark ring in the sea once the slopes are lit) */
    @Test
    fun theSeaFloorHasNoStep() {
        val terrain = WorldTerrain(listOf(HexCoord(0, 0)))
        val weights = FloatArray(Kind.entries.size)
        for (angle in 0 until 360 step 15) {
            val dx = kotlin.math.cos(Math.toRadians(angle.toDouble())).toFloat()
            val dy = kotlin.math.sin(Math.toRadians(angle.toDouble())).toFloat()
            var last = terrain.sample(0f, 0f, weights)
            var r = 0.05f
            while (r < 30f) {
                val height = terrain.sample(dx * r, dy * r, weights)
                if (height < 0f && last < 0f) assertTrue("step at $r, angle $angle: $last to $height", kotlin.math.abs(height - last) < 0.08f)
                last = height
                r += 0.05f
            }
        }
    }
}
