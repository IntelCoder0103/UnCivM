package com.unciv.models.ruleset

import com.unciv.json.json
import com.unciv.models.ruleset.nation.Nation
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/** Owner 2026-12-15: "i just wanna have better nation colors" - one designed set of map colours (borders, town banners,
 *  unit flags and trim), the same in both rulesets, every town name readable on its banner and no two nations alike */
@RunWith(GdxTestRunner::class)
class NationColoursTest {
    private fun majorNations(ruleset: String): List<Nation> {
        @Suppress("UNCHECKED_CAST")
        val nations = json().fromJson(Array<Nation>::class.java, File("jsons/$ruleset/Nations.json").readText())
        return nations.filter { !it.isCityState && it.name != "Spectator" }
    }

    private fun linear(c: Int): Double = (c / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
    private fun luminance(rgb: List<Int>) = 0.2126 * linear(rgb[0]) + 0.7152 * linear(rgb[1]) + 0.0722 * linear(rgb[2])
    private fun contrast(a: List<Int>, b: List<Int>): Double {
        val (dark, light) = listOf(luminance(a), luminance(b)).sorted()
        return (light + 0.05) / (dark + 0.05)
    }

    private fun lab(rgb: List<Int>): DoubleArray {
        val (r, g, b) = rgb.map { linear(it) }
        val x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047
        val y = 0.2126 * r + 0.7152 * g + 0.0722 * b
        val z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883
        fun f(t: Double) = if (t > 0.008856) cbrt(t) else 7.787 * t + 16.0 / 116
        return doubleArrayOf(116 * f(y) - 16, 500 * (f(x) - f(y)), 200 * (f(y) - f(z)))
    }
    private fun distance(a: List<Int>, b: List<Int>): Double {
        val (p, q) = lab(a) to lab(b)
        return sqrt((0..2).sumOf { (p[it] - q[it]).pow(2) })
    }

    @Test
    fun everyTownNameIsReadableOnItsBanner() {
        for (ruleset in listOf("Civ V - Vanilla", "Civ V - Gods & Kings"))
            for (nation in majorNations(ruleset)) {
                val ratio = contrast(nation.outerColor, nation.innerColor!!)
                assertTrue("$ruleset ${nation.name}: $ratio", ratio >= 4.5)
            }
    }

    @Test
    fun noTwoNationsLookAlike() {
        val nations = majorNations("Civ V - Gods & Kings")
        for ((i, a) in nations.withIndex()) for (b in nations.drop(i + 1)) {
            val apart = sqrt(distance(a.outerColor, b.outerColor).pow(2) + distance(a.innerColor!!, b.innerColor!!).pow(2))
            assertTrue("${a.name} and ${b.name}: $apart", apart >= 25)
        }
    }

    @Test
    fun bothRulesetsUseTheSameColours() {
        val gk = majorNations("Civ V - Gods & Kings").associateBy { it.name }
        for (nation in majorNations("Civ V - Vanilla")) {
            assertEquals(nation.name, gk[nation.name]!!.outerColor, nation.outerColor)
            assertEquals(nation.name, gk[nation.name]!!.innerColor, nation.innerColor)
        }
    }
}
