package com.unciv.ui.screens.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.pow

/**
 * Owner, 10 Dec 2026: "please improve country selection screen.. add background, and enhance icon etc"; picked C2 (the
 * war table, shield emblems) with the G1 golden filigree frame from Codex mock-ups. Today's grid ran off the screen.
 */
class ChooseCountryLayoutTest {
    private val step = ChooseCountryScreen.cardWidth + ChooseCountryScreen.cardGap

    @Test
    fun theCardsFitTheScreenWidth() {
        for (stageWidth in listOf(600f, 800f, 960f, 1066f, 1333f, 1600f)) {
            val columns = ChooseCountryScreen.columnsFor(stageWidth)
            assertTrue("$stageWidth: $columns columns are ${columns * step} wide",
                columns * step + 2 * ChooseCountryScreen.sideMargin <= stageWidth)
        }
    }

    @Test
    fun aPhoneInLandscapeShowsFourOrMoreColumns() {
        assertEquals(4, ChooseCountryScreen.columnsFor(960f))
        assertEquals(5, ChooseCountryScreen.columnsFor(1333f))
        // no wider than five: 25 countries make five even rows
        assertEquals(5, ChooseCountryScreen.columnsFor(2000f))
    }

    @Test
    fun aNarrowScreenStillShowsTwoColumns() {
        assertEquals(2, ChooseCountryScreen.columnsFor(600f))
    }

    @Test
    fun theBackgroundIsAWidePaintingAndTheCardTextStaysReadable() {
        val file = File("ExtraImages/${ChooseCountryScreen.backgroundFile}")
        assertTrue("$file is missing", file.exists())
        val image = ImageIO.read(file)
        assertTrue("${image.width}x${image.height}", image.width >= 1536 && image.height >= 1024 && image.width > image.height)
        // the title and the bottom bar sit on plates over the painting: light text on them reads at 7:1 anywhere
        val plate = ChooseCountryScreen.plateColor
        var worst = Double.MAX_VALUE
        for (y in 0 until image.height step 4) for (x in 0 until image.width step 4) {
            val rgb = image.getRGB(x, y)
            val behind = listOf(rgb shr 16 and 255, rgb shr 8 and 255, rgb and 255).map { it / 255.0 }
            val seen = listOf(plate.r, plate.g, plate.b).zip(behind) { p, b -> p * plate.a + b * (1 - plate.a) }
            worst = minOf(worst, 1.05 / (luminance(seen) + 0.05))
        }
        assertTrue("light text on a plate: $worst:1 at worst", worst >= 7.0)
    }

    private fun luminance(c: List<Double>): Double {
        val l = c.map { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * l[0] + 0.7152 * l[1] + 0.0722 * l[2]
    }
}
