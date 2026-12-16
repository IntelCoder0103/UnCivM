package com.unciv.logic.map.mapunit

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.HexMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-15: "units facing the direction it moved (left -> right, facing right, and move right to left,
 *  facing left)". Left and right are on the screen: the hex's world x. */
class UnitFacingTest {
    private fun worldX(c: HexCoord) = HexMath.hex2WorldCoords(c).x

    @Test
    fun aStepToTheRightFacesRight() {
        val from = HexCoord.Zero
        val to = HexCoord.of(0, 1)
        assertTrue(worldX(to) > worldX(from))
        assertEquals(false, UnitFacing.facingLeftAfterStep(from, to))
    }

    @Test
    fun aStepToTheLeftFacesLeft() {
        val from = HexCoord.Zero
        val to = HexCoord.of(1, 0)
        assertTrue(worldX(to) < worldX(from))
        assertEquals(true, UnitFacing.facingLeftAfterStep(from, to))
    }

    @Test
    fun aStraightUpOrDownStepKeepsTheFacing() {
        val from = HexCoord.Zero
        val to = HexCoord.of(1, 1)
        assertEquals(worldX(from), worldX(to), 0.001f)
        assertEquals(null, UnitFacing.facingLeftAfterStep(from, to))
    }

    @Test
    fun aStepRightAcrossTheWrappedEdgeFacesRight() {
        // map radius 10: longitude -10 is the right edge, one step further right lands at longitude 9 on the far side
        val from = HexCoord.of(-5, 5)
        val to = HexCoord.of(5, -4)
        assertEquals(true, UnitFacing.facingLeftAfterStep(from, to))  // unwrapped, it looks like a long way left
        assertEquals(false, UnitFacing.facingLeftAfterStep(from, to, wrapRadius = 10))
    }
}
