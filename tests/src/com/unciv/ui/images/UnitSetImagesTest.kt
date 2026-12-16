package com.unciv.ui.images

import com.unciv.Constants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitSetImagesTest {
    @Test
    fun aSecondUnitSetFallsBackToTheDefaultOne() {
        assertEquals(listOf("Realistic", Constants.defaultUnitset), UnitSetImages.setsToTry("Realistic"))
    }

    @Test
    fun theDefaultUnitSetIsLookedInOnce() {
        assertEquals(listOf(Constants.defaultUnitset), UnitSetImages.setsToTry(Constants.defaultUnitset))
    }

    @Test
    fun noUnitSetStaysNone() {
        assertEquals(listOf<String?>(null), UnitSetImages.setsToTry(null))
    }

    @Test
    fun aUnitSetKeepsItsPortraitsInItsOwnFolder() {
        assertEquals("TileSets/Realistic/UnitPortraits/Warrior", UnitSetImages.portraitPath("Realistic", "Warrior"))
    }

    // Owner 2026-12-15: units face the way they moved, so a set's base facing must be known
    @Test
    fun onlyRightFacingSetsAreMirroredForALeftFacingUnit() {
        assertTrue(UnitSetImages.mirrored("TileSets/Modern/Units/Archer", facingLeft = true))
        assertTrue(UnitSetImages.mirrored("TileSets/Realistic/Units/Knight", facingLeft = true))
        assertFalse(UnitSetImages.mirrored("TileSets/Modern/Units/Archer", facingLeft = false))
        assertFalse(UnitSetImages.mirrored("TileSets/HexaRealm/Units/Archer", facingLeft = true))  // facing unknown
        assertFalse(UnitSetImages.mirrored("", facingLeft = true))
    }

    @Test
    fun theMirrorTurnsAboutTheUnitNotTheHex() {
        // Archer: 144 px of a 384 px canvas, 233 px from its left edge (military units stand on the hex's right)
        assertEquals((233f + 72f) / 384f, UnitSetImages.mirrorAxis(233f, 144, 384), 0.0001f)
        assertEquals(0.5f, UnitSetImages.mirrorAxis(0f, 384, 384), 0.0001f)
    }

    @Test
    fun aMirroredUnitKeepsItsCentreWhereItWas() {
        // scene2d draws image point u at x + originX + (u - originX) * scaleX
        val x = 10f; val originX = 50f; val centre = 79f
        for (scale in listOf(1f, 1.25f)) {
            val shift = UnitSetImages.mirrorShift(centre, originX, scale)
            val unmirrored = x + originX + (centre - originX) * scale
            val mirrored = x + shift + originX + (centre - originX) * -scale
            assertEquals(unmirrored, mirrored, 0.0001f)
        }
    }
}
