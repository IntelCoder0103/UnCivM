package com.unciv.logic.map.mapunit

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import yairm210.purity.annotations.Readonly

/** Which way a unit faces on screen after a step (owner 2026-12-15: "units facing the direction it moved").
 *  A hex further right on screen has a smaller longitude ([HexMath.getLongitude]). */
object UnitFacing {
    /** True for a step to the left, false for one to the right, null for one straight up or down (keep the facing).
     *  @param wrapRadius on a wrapped map, half its width in longitude: the step goes the short way round; 0 = no wrap */
    @Readonly
    fun facingLeftAfterStep(from: HexCoord, to: HexCoord, wrapRadius: Int = 0): Boolean? {
        var longitudeChange = HexMath.getLongitude(to) - HexMath.getLongitude(from)
        if (wrapRadius > 0)
            longitudeChange = (longitudeChange + wrapRadius).mod(wrapRadius * 2) - wrapRadius
        return when {
            longitudeChange > 0 -> true
            longitudeChange < 0 -> false
            else -> null
        }
    }
}
