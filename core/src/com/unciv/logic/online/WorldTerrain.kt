package com.unciv.logic.online

import com.badlogic.gdx.math.Vector2
import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The online world's natural terrain (owner 2026-12-11: "background is natural infinite world terrain including ocean,
 * forests, rivers, snowy desert and all", "so terrain expands as number of users grow"). Land lies wherever players
 * live and runs out into the sea a few hexes past them, so the continent grows as players join at its edge; far out
 * the endless sea has the odd island. Inside the land the kind of terrain changes from region to region (forest,
 * plains, desert, snow, mountains). The same players give the same world on every phone: plain arithmetic, no random.
 *
 * Points are in hex radii, the frame of [HexMath.hex2WorldCoords] (neighbouring hexes' middles are √3 apart).
 */
class WorldTerrain(players: Collection<HexCoord>) {
    /** Drawing order: each kind is painted over the ones before it, its share of the point as its opacity */
    enum class Kind { DeepSea, Shallows, Beach, Grass, Forest, Desert, Snow, Mountains }

    private val players: Set<Long> = players.mapTo(HashSet()) { key(it.x, it.y) }
    /** Which [bucket]-sized squares of hexes hold a player: far out at sea, one look says nobody is near */
    private val buckets: Set<Long> = players.mapTo(HashSet()) { key(Math.floorDiv(it.x, bucket), Math.floorDiv(it.y, bucket)) }
    private val nearest = HashMap<Long, Long>()

    /** The share of each [Kind] at ([x], [y]), into [out] (indexed by [Kind.ordinal]); the shares add up to 1 */
    fun weights(x: Float, y: Float, out: FloatArray) {
        sample(x, y, out)
    }

    /** [weights] into [out], and the ground's height there for light and shade (owner 2026-12-11 "it looks very
     *  repeating.. more dynamic background like you generated for mock-up before? (in dark light)"): the sea's depth
     *  below 0, the land rising from its coast, gentle hills, mountains standing well above */
    fun sample(x: Float, y: Float, out: FloatArray): Float {
        out.fill(0f)
        val e = elevation(x, y)
        val land = smooth(e, 0f, 0.04f)
        val water = 1 - land
        val shallows = water * smooth(e, -0.22f, -0.1f)
        out[Kind.Shallows.ordinal] = shallows
        out[Kind.DeepSea.ordinal] = water - shallows
        val beach = land * (1 - smooth(e, 0.07f, 0.13f))
        out[Kind.Beach.ordinal] = beach
        val inland = land - beach
        if (inland <= 0f) return e

        val warmth = fractal(x / 26f, y / 26f, 3)
        val wetness = fractal(x / 18f, y / 18f, 5)
        val snow = smooth(-warmth, 0.12f, 0.3f)
        val desert = smooth(warmth, 0.2f, 0.35f) * smooth(-wetness, 0.05f, 0.2f)
        val forest = smooth(wetness, 0f, 0.2f) * (1 - snow) * (1 - desert)
        val mountains = 2f * smooth(fractal(x / 11f, y / 11f, 9), 0.42f, 0.55f) * smooth(e, 0.5f, 0.8f)
        val grass = 0.35f * (1 - snow) * (1 - desert)
        val total = snow + desert + forest + mountains + grass + 1e-6f
        out[Kind.Snow.ordinal] = inland * snow / total
        out[Kind.Desert.ordinal] = inland * desert / total
        out[Kind.Forest.ordinal] = inland * forest / total
        out[Kind.Mountains.ordinal] = inland * mountains / total
        out[Kind.Grass.ordinal] = inland * (grass + 1e-6f) / total
        val hills = 0.25f * fractal(x / 2.5f, y / 2.5f, 21) * inland
        return min(e, 1.2f) + 1.3f * out[Kind.Mountains.ordinal] + hills
    }

    private val scratch = FloatArray(Kind.entries.size)

    /** The kind with the largest share at ([x], [y]) */
    fun kind(x: Float, y: Float): Kind {
        weights(x, y, scratch)
        return Kind.entries[scratch.indices.maxBy { scratch[it] }]
    }

    fun isWater(hex: HexCoord): Boolean {
        val k = kind(centreX(hex.x, hex.y), centreY(hex.x, hex.y))
        return k == Kind.DeepSea || k == Kind.Shallows
    }

    /** Above 0 is land: high near players, falling into the sea past them; lakes and islands from noise */
    private fun elevation(x: Float, y: Float): Float {
        val d = stepsToPlayers(x, y)
        // the odd island out at sea
        val island = (fractal(x / 12f, y / 12f, 7) - 0.66f) * 2.5f
        // nobody within reach: open sea, but for islands
        if (d >= reach + 1) return max(farSea, island)
        // how far past the players the coast lies wanders along it (bays and headlands), never under a player
        val coast = 3.5f + 7f * fractal(x / 18f, y / 18f, 13) + 1.5f * fractal(x / 5f, y / 5f, 17)
        val reachHere = coast.coerceIn(1.4f, reach - 1f)
        val detail = 0.2f * fractal(x / 2.5f, y / 2.5f, 1) * smooth(d, 0.9f, 1.6f)
        // the sea floor levels out at the open sea's depth before the reach ends, so it has no step there
        var e = max(max((reachHere - d) * 0.35f + detail, island), farSea)
        // a few lakes, never over a hex's middle, where a player's town stands
        // (on land only, fading in from the shore so the ground has no step)
        if (e <= 0f) return e
        val lake = max(0f, fractal(x / 4f, y / 4f, 11) - 0.5f) * 3f * smooth(e, 0f, 0.3f)
        if (lake > 0f) e -= lake * smooth(stepsToNearestMiddle(x, y), 0.3f, 0.5f)
        return e
    }

    /** How many hex steps (of length root 3) ([x], [y]) is in a straight line from the nearest player's middle, at
     *  most [reach] + 1: the nearest of the players nearest to its hex and that hex's neighbours, so it changes
     *  smoothly from hex to hex */
    private fun stepsToPlayers(x: Float, y: Float): Float {
        val hex = hexAt(x, y)
        var best = nearestFrom(x, y, nearestPlayer(hex.x, hex.y))
        for ((dx, dy) in neighbourOffsets) best = min(best, nearestFrom(x, y, nearestPlayer(hex.x + dx, hex.y + dy)))
        return min(best, (reach + 1).toFloat())
    }

    private fun nearestFrom(x: Float, y: Float, player: Long): Float =
        if (player == none) Float.MAX_VALUE else dist(x, y, (player shr 32).toInt(), player.toInt()) / root3

    /** The player (as [key]) nearest in a straight line to hex ([hx], [hy])'s middle, within [reach] steps, or [none];
     *  counted once per hex */
    private fun nearestPlayer(hx: Int, hy: Int): Long {
        val k = key(hx, hy)
        nearest[k]?.let { return it }
        val found = findNearest(hx, hy)
        nearest[k] = found
        return found
    }

    private fun findNearest(hx: Int, hy: Int): Long {
        if (key(hx, hy) in players) return key(hx, hy)
        var near = false
        for (bx in Math.floorDiv(hx - reach, bucket)..Math.floorDiv(hx + reach, bucket))
            for (by in Math.floorDiv(hy - reach, bucket)..Math.floorDiv(hy + reach, bucket))
                if (key(bx, by) in buckets) near = true
        if (!near) return none
        // a straight line may be shortest to a player a ring or so further out in steps than the first one found
        var best = none
        var bestDistance = Float.MAX_VALUE
        var lastRing = reach
        for (i in ringDx.indices) {
            if (ringOf[i] > lastRing) break
            val px = hx + ringDx[i]
            val py = hy + ringDy[i]
            if (key(px, py) !in players) continue
            val d = dist(centreX(hx, hy), centreY(hx, hy), px, py)
            if (d < bestDistance) {
                bestDistance = d
                best = key(px, py)
                lastRing = min(reach, (ringOf[i] * 1.16f).toInt() + 1)
            }
        }
        return best
    }

    private fun stepsToNearestMiddle(x: Float, y: Float): Float {
        val hex = hexAt(x, y)
        return dist(x, y, hex.x, hex.y) / root3
    }

    private fun dist(x: Float, y: Float, hx: Int, hy: Int): Float {
        val dx = x - centreX(hx, hy)
        val dy = y - centreY(hx, hy)
        return sqrt(dx * dx + dy * dy)
    }

    private fun hexAt(x: Float, y: Float): HexCoord {
        // the inverse of centreX/centreY, then the game's own rounding to the nearest hex
        val fx = (inverseA * x + inverseB * y)
        val fy = (inverseC * x + inverseD * y)
        val rounded = HexMath.roundHexCoords(Vector2(fx, fy))
        return HexCoord(rounded.x.toInt(), rounded.y.toInt())
    }

    companion object {
        private val root3 = sqrt(3f)
        /** How far (in hexes) the land reaches past the players before it is all sea */
        private const val reach = 10
        private val neighbourOffsets = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 0, -1 to -1, 0 to -1)
        private const val bucket = 8
        private const val farSea = -0.5f
        /** No player near */
        private const val none = Long.MIN_VALUE

        private fun key(x: Int, y: Int): Long = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)

        // the hex grid's axes, as HexMath.hex2WorldCoords lays them, worked out once (it uses trigonometry per call)
        private val axisX = HexMath.hex2WorldCoords(HexCoord(1, 0))
        private val axisY = HexMath.hex2WorldCoords(HexCoord(0, 1))
        fun centreX(hx: Int, hy: Int) = axisX.x * hx + axisY.x * hy
        fun centreY(hx: Int, hy: Int) = axisX.y * hx + axisY.y * hy
        private val determinant = axisX.x * axisY.y - axisY.x * axisX.y
        private val inverseA = axisY.y / determinant
        private val inverseB = -axisY.x / determinant
        private val inverseC = -axisX.y / determinant
        private val inverseD = axisX.x / determinant

        // every offset within [reach] hexes, nearest first
        private val rings = (1..reach).flatMap { ring ->
            (-ring..ring).flatMap { dx -> (-ring..ring).map { dy -> Triple(dx, dy, ring) } }
                .filter { (dx, dy, r) -> HexMath.getDistance(0, 0, dx, dy) == r }
        }
        private val ringDx = rings.map { it.first }.toIntArray()
        private val ringDy = rings.map { it.second }.toIntArray()
        private val ringOf = rings.map { it.third }.toIntArray()

        /** 0 below [from], 1 above [to], smooth between */
        fun smooth(v: Float, from: Float, to: Float): Float {
            val t = ((v - from) / (to - from)).coerceIn(0f, 1f)
            return t * t * (3 - 2 * t)
        }

        /** A value in [-1, 1] for each whole point of the grid, the same on every machine */
        private fun lattice(ix: Int, iy: Int, seed: Int): Float {
            var h = ix * 374761393 + iy * 668265263 + seed * 1442695041
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return (h and 0xffffff) / 16777215f * 2f - 1f
        }

        /** Smooth noise in [-1, 1] that changes over about one unit */
        fun noise(x: Float, y: Float, seed: Int): Float {
            val ix = floor(x).toInt()
            val iy = floor(y).toInt()
            val fx = x - ix
            val fy = y - iy
            val sx = fx * fx * (3 - 2 * fx)
            val sy = fy * fy * (3 - 2 * fy)
            val top = lattice(ix, iy, seed) * (1 - sx) + lattice(ix + 1, iy, seed) * sx
            val bottom = lattice(ix, iy + 1, seed) * (1 - sx) + lattice(ix + 1, iy + 1, seed) * sx
            return top * (1 - sy) + bottom * sy
        }

        /** Four octaves of [noise], still about in [-1, 1] */
        fun fractal(x: Float, y: Float, seed: Int): Float {
            var sum = 0f
            var amplitude = 0.5f
            var frequency = 1f
            for (octave in 0 until 4) {
                sum += amplitude * noise(x * frequency, y * frequency, seed + octave * 101)
                amplitude *= 0.5f
                frequency *= 2.03f
            }
            return sum / 0.9375f
        }
    }
}
