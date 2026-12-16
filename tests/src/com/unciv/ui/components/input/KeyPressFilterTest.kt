package com.unciv.ui.components.input

import com.badlogic.gdx.Input
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner's phone and the emulator 2026-12-15: one Back press reached the app as down, down, up — the repeat closed a second
 * screen (online world map, then the main menu asked to exit). A press counts once until its key is released.
 */
class KeyPressFilterTest {
    @Test
    fun aRepeatedDownBeforeTheUpIsIgnored() {
        val filter = KeyPressFilter()
        assertTrue(filter.down(Input.Keys.BACK))
        assertFalse(filter.down(Input.Keys.BACK))
        filter.up(Input.Keys.BACK)
        assertTrue(filter.down(Input.Keys.BACK))
    }

    @Test
    fun otherKeysAreNotHeldBack() {
        val filter = KeyPressFilter()
        assertTrue(filter.down(Input.Keys.BACK))
        assertTrue(filter.down(Input.Keys.ENTER))
    }

    @Test
    fun anUpWithoutADownIsHarmless() {
        val filter = KeyPressFilter()
        filter.up(Input.Keys.ESCAPE)
        assertTrue(filter.down(Input.Keys.ESCAPE))
    }
}
