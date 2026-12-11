package com.unciv.ui.screens.online

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.pow

/** Owner, 10 Dec 2026: a Codex-painted background for the log-in screen, B4 "valley at dawn" picked from mock-ups */
class OnlineLoginBackgroundTest {
    // the tests run in android/assets
    private val file = File("ExtraImages/${OnlineLoginScreen.backgroundFile}")

    @Test
    fun theBackgroundIsAWidePainting() {
        assertTrue("$file is missing", file.exists())
        val image = ImageIO.read(file)
        assertTrue("${image.width}x${image.height}: too small for a phone", image.width >= 1536 && image.height >= 1024)
        assertTrue("not landscape", image.width > image.height)
    }

    @Test
    fun lightTextStaysReadableOnThePlateEverywhereBehindTheForm() {
        val image = ImageIO.read(file)
        val plate = OnlineLoginScreen.plateColor
        var worst = Double.MAX_VALUE
        // the form sits in the middle half of the screen
        for (y in image.height / 4 until image.height * 3 / 4 step 3) for (x in image.width / 4 until image.width * 3 / 4 step 3) {
            val rgb = image.getRGB(x, y)
            val behind = listOf(rgb shr 16 and 255, rgb shr 8 and 255, rgb and 255).map { it / 255.0 }
            val seen = listOf(plate.r, plate.g, plate.b).zip(behind) { p, b -> p * plate.a + b * (1 - plate.a) }
            worst = minOf(worst, (1.05) / (luminance(seen) + 0.05))   // against white text
        }
        assertTrue("white text on the plate: $worst:1 at worst", worst >= 7.0)
    }

    private fun luminance(c: List<Double>): Double {
        val l = c.map { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * l[0] + 0.7152 * l[1] + 0.0722 * l[2]
    }
}
