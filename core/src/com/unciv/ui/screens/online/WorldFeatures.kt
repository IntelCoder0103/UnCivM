package com.unciv.ui.screens.online

import com.unciv.logic.map.HexCoord
import com.unciv.logic.online.WorldTerrain
import com.unciv.logic.online.WorldTerrain.Kind

/** Owner 2026-12-11 "it looks very repeating.. can we use better more dynamic background like you generated for
 *  mock-up before?": one of Codex's painted features (tools/ui-skin/skinart/world_features.py) on many of the world's
 *  hexes, chosen by what the land is at the hex's middle: woods in forests, peaks on mountains, dunes in the desert,
 *  now and then a hill on the grass; nothing on the sea or the beaches. The same hex always gets the same one. */
object WorldFeatures {
    const val folder = "OnlineScreen/Feature/"
    val names = listOf("Peaks", "SnowPeaks", "Crags", "Grove", "Woods", "Pines", "SnowPines", "Hills", "Dunes", "Mesa", "Oasis", "Rocks")

    /** Of land this much snow or more, the trees and peaks are snowy */
    private const val snowy = 0.25f

    /** The feature for land with [shares] (by [Kind]), or none; [roll] says whether it gets one, [variant] which, both
     *  in [0, 1) */
    fun pick(shares: FloatArray, roll: Float, variant: Float): String? {
        var main = 0
        for (i in shares.indices) if (shares[i] > shares[main]) main = i
        val snow = shares[Kind.Snow.ordinal] >= snowy
        return when (Kind.entries[main]) {
            Kind.DeepSea, Kind.Shallows, Kind.Beach -> null
            Kind.Mountains -> if (roll >= 0.95f) null else if (snow) "SnowPeaks" else if (variant < 0.6f) "Peaks" else "Crags"
            Kind.Forest -> if (roll >= 0.9f) null else if (snow) "SnowPines" else when {
                variant < 0.45f -> "Woods"
                variant < 0.75f -> "Pines"
                else -> "Grove"
            }
            Kind.Snow -> if (roll >= 0.45f) null else "SnowPines"
            Kind.Desert -> if (roll >= 0.5f) null else when {
                variant < 0.6f -> "Dunes"
                variant < 0.85f -> "Mesa"
                else -> "Oasis"
            }
            Kind.Grass -> if (roll >= 0.35f) null else when {
                variant < 0.4f -> "Hills"
                variant < 0.75f -> "Grove"
                else -> "Rocks"
            }
        }
    }

    /** A number in [0, 1) for the hex ([x], [y]), different for each [seed], the same on every machine */
    fun roll(x: Int, y: Int, seed: Int): Float {
        var h = x * 73856093 + y * 19349663 + seed * 83492791
        h = (h xor (h ushr 15)) * 739474621
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xffffff) / 16777216f
    }

    private val scratch = FloatArray(Kind.entries.size)

    /** The feature on [hex] of [world], or none. Not thread safe: for the GL thread */
    fun at(world: WorldTerrain, hex: HexCoord): String? {
        world.weights(WorldTerrain.centreX(hex.x, hex.y), WorldTerrain.centreY(hex.x, hex.y), scratch)
        return pick(scratch, roll(hex.x, hex.y, 1), roll(hex.x, hex.y, 2))
    }
}
