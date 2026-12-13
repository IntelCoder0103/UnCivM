package com.unciv.ui.images

import com.unciv.json.json
import com.unciv.models.ruleset.nation.Nation
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import javax.imageio.ImageIO

/** Owner 2026-12-11: "i like the nation icons like this ... redesign with Codex": every major nation has a full-colour
 *  emblem (glossy enamel in its colour, a gold rim, its symbol in raised gold) as its portrait, which the portrait code
 *  draws whole, with no tinted disc behind it */
@RunWith(GdxTestRunner::class)
class NationEmblemsTest {
    private val folder = File("../Images.NationIcons/NationPortraits")  // tests run in android/assets

    private fun majorNations(): List<String> {
        @Suppress("UNCHECKED_CAST")
        val nations = json().fromJson(Array<Nation>::class.java, File("jsons/Civ V - Gods & Kings/Nations.json").readText())
        return nations.filter { !it.isCityState && it.name != "Spectator" }.map { it.name }
    }

    @Test
    fun everyMajorNationHasARoundEmblem() {
        val names = majorNations()
        assertTrue(names.size >= 30)
        for (name in names) {
            val file = File(folder, "$name.png")
            assertTrue(name, file.exists())
            val image = ImageIO.read(file)
            assertEquals(name, image.width, image.height)
            assertEquals(name, 0, image.getRGB(0, 0) ushr 24)                              // round: the corners clear
            assertEquals(name, 255, image.getRGB(image.width / 2, image.height / 2) ushr 24)  // the middle solid
        }
    }

    @Test
    fun emblemsAreFullColourSoNoDiscIsDrawnBehindThem() {
        val listed = json().fromJson(Array<String>::class.java, File("jsons/FullColourIcons.json").readText()).toSet()
        for (name in majorNations())
            assertTrue(name, "NationPortraits/$name" in listed)
    }
}
