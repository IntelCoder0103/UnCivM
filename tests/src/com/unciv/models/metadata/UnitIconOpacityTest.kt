package com.unciv.models.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnitIconOpacityTest {
    @Test
    fun badgesAreSlightlySeeThroughByDefault() {
        // owner 2026-12-16: "maybe around 85% would be good", so the units show through their round badges
        assertEquals(0.85f, GameSettings().unitIconOpacity, 0.001f)
    }

    @Test
    fun usedUnitsStillFadeAtTheDefaultAndAbove() {
        val settings = GameSettings()
        assertTrue(settings.fadesUsedUnitIcons())
        settings.unitIconOpacity = 1f
        assertTrue(settings.fadesUsedUnitIcons())
    }

    @Test
    fun usedUnitsDoNotFadeFurtherWhenThePlayerChoseFainterBadges() {
        val settings = GameSettings()
        settings.unitIconOpacity = 0.5f
        assertFalse(settings.fadesUsedUnitIcons())
    }
}
