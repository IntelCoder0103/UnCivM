package com.unciv.ui.screens.cityscreen

import com.badlogic.gdx.graphics.Color
import com.unciv.ui.components.PaperInk
import org.junit.Assert.assertTrue
import org.junit.Test

/** A construction the city cannot build ("Requires at least 2 population") is written on the bronze row. Plain red
 *  measured 1.8:1 there; mobile labels need 4.5:1 */
class RejectedConstructionColorTest {
    /** The brightest part of the Modern bronze row face, measured from the city screen at 1280x800 */
    private val bronzeFace = Color(106 / 255f, 85 / 255f, 59 / 255f, 1f)

    @Test
    fun rejectedTextReadsOnTheBronzeRow() {
        val ratio = PaperInk.contrast(CityConstructionsTable.rejectedTextColor, bronzeFace)
        assertTrue("contrast $ratio", ratio >= PaperInk.minContrast)
    }

    @Test
    fun rejectedTextStillLooksLikeAWarning() {
        val c = CityConstructionsTable.rejectedTextColor
        assertTrue("red leads", c.r > c.g && c.g > c.b)
    }
}
