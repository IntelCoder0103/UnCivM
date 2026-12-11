package com.unciv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-10: "use suitable button style for purpose not just brown for all": the skin's metals by what a
 *  button does - leaving dark bronze
 *  (owner, same day: "don't use silver button, doesn't look good", then picked L4 dark bronze), going ahead emerald, spending gold, destroying crimson, the rest bronze */
class ButtonPurposeTest {
    @Test
    fun everyPurposeHasItsMetal() {
        assertEquals("default", ButtonPurpose.Normal.styleName)
        assertEquals("darkbronze", ButtonPurpose.Leave.styleName)
        assertEquals("positive", ButtonPurpose.Confirm.styleName)
        assertEquals("gold", ButtonPurpose.Buy.styleName)
        assertEquals("negative", ButtonPurpose.Danger.styleName)
    }

    @Test
    fun purposesLookDifferent() {
        assertEquals(ButtonPurpose.entries.size, ButtonPurpose.entries.map { it.styleName }.toSet().size)
    }
}
