package com.unciv.models.ruleset

import com.unciv.models.ruleset.validation.RulesetValidator
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BuiltInTilesetsTest {
    /** Every built-in tileset config must be treated as vanilla when validating combined rulesets (#13537),
     *  or switching the default tileset silently re-introduces "Mod has no graphics for configured tilesets". */
    @Test
    fun everyBuiltInTilesetConfigIsKnownToTheValidator() {
        val configs = File("jsons/TileSets").listFiles()!!.filter { it.extension == "json" }.map { it.nameWithoutExtension }
        assertTrue(configs.isNotEmpty())
        for (name in configs)
            assertTrue("$name missing from RulesetValidator.builtInTilesets", name in RulesetValidator.builtInTilesets)
    }
}
