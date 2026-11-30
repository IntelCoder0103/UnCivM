package com.unciv.models.metadata

import com.badlogic.gdx.Gdx
import com.unciv.UncivGame
import com.unciv.json.json
import com.unciv.logic.GameInfo
import com.unciv.logic.LoadGameTest
import com.unciv.logic.files.FileConversions
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.map.MapParameters
import com.unciv.models.ruleset.RulesetCache
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(GdxTestRunner::class)
class RenamedObjectsTest {
    private lateinit var oldSave: String

    @Before
    fun setUp() {
        RulesetCache.loadRulesets(noMods = true)
        UncivGame.Current = UncivGame()
        UncivGame.Current.files = UncivFiles(Gdx.files)
        UncivGame.Current.settings = GameSettings()
        PinnedRuleset.active = true
        oldSave = FileConversions.unzip(LoadGameTest().vanillaGameWithCityStates)
    }

    @After
    fun tearDown() {
        PinnedRuleset.active = false
    }

    private fun allNames() = PinnedRuleset.defaultRuleset().allRulesetObjects().map { it.name }.toSet() +
        PinnedRuleset.defaultRuleset().difficulties.keys

    @Test
    fun everyOldNameIsGoneAndEveryNewNameExists() {
        val names = allNames()
        assertEquals(emptyList<String>(), RenamedObjects.names.keys.filter { it in names })
        assertEquals(emptyList<String>(), RenamedObjects.names.values.filter { it !in names })
    }

    @Test
    fun removedObjectsAreGone() {
        val ruleset = PinnedRuleset.defaultRuleset()
        assertFalse("Holy site" in ruleset.tileImprovements)
        assertFalse("Contest Faith" in ruleset.quests)
        assertFalse("Spread Religion" in ruleset.quests)
        assertFalse("Religious" in ruleset.cityStateTypes)
        assertTrue(ruleset.quests.values.none { "Religious" in it.weightForCityStateType })
    }

    @Test
    fun oldSaveIsConverted() {
        assertTrue(oldSave.contains("\"Temple\"") && oldSave.contains("\"Theology\""))
        val game = UncivFiles.gameInfoFromString(oldSave)
        val buildings = game.civilizations.flatMap { it.cities }.flatMap { it.cityConstructions.builtBuildings }
        assertEquals(12, buildings.count { it == "Amphitheater" })
        assertEquals(15, game.civilizations.count { it.tech.isResearched("Drama and Poetry") })
        assertFalse(json().toJson(game).contains("\"Temple\""))
    }

    /** The conversion must reach every field that can hold a name, not only the common ones */
    @Test
    fun oldNamesAnywhereInTheSaveAreConverted() {
        val save = oldSave
            .replaceFirst("\"builtBuildings\":[", "\"builtBuildings\":[\"Sistine Chapel\",\"Statue of Zeus\",\"Monastery\",")
            .replaceFirst("\"inProgressConstructions\":{", "\"inProgressConstructions\":{\"Cristo Redentor\":40,")
            .replaceFirst("\"constructionQueue\":[", "\"constructionQueue\":[\"Temple of Artemis\",")
            .replaceFirst("\"adoptedPolicies\":[", "\"adoptedPolicies\":[\"Piety\",\"Organized Religion\",")
            .replaceFirst("\"gameParameters\":{", "\"gameParameters\":{\"difficulty\":\"Deity\",")
        assertFalse("The sample save changed, adapt this test", save == oldSave)
        val game = UncivFiles.gameInfoFromString(save)
        assertEquals("Legendary", game.gameParameters.difficulty)
        val text = json().toJson(game)
        for ((old, new) in RenamedObjects.names) assertFalse("$old should now be $new", text.contains("\"$old\""))
        val adopted = game.civilizations.any { it.policies.isAdopted("Heritage") && it.policies.isAdopted("Public Festivals") }
        assertTrue(adopted)
        assertTrue(game.civilizations.flatMap { it.cities }.any { "Alhambra" in it.cityConstructions.builtBuildings })
    }

    @Test
    fun removedImprovementOnAnOldMapDoesNotBreakLoading() {
        val save = oldSave.replaceFirst("\"improvement\":\"", "\"improvement\":\"Holy site\",\"unused\":\"")
        val game = UncivFiles.gameInfoFromString(save)
        assertTrue(game.tileMap.values.none { it.improvement == "Holy site" })
    }

    @Test
    fun oldSaveOnDiskIsConverted() {
        val folder = File.createTempFile("unciv-renamed", "").apply { delete(); mkdirs(); deleteOnExit() }
        val files = UncivFiles(Gdx.files, folder.path)
        files.getSave("Old").writeString(oldSave, false, Charsets.UTF_8.name())
        val game = files.loadGameByName("Old")
        assertTrue(game.civilizations.any { it.tech.isResearched("Drama and Poetry") })
    }

    @Test
    fun convertedGamesAreNotConvertedAgain() {
        val game = UncivFiles.gameInfoFromString(oldSave)
        assertEquals(RenamedObjects.CONTENT_VERSION, game.contentVersion)
        val again = UncivFiles.gameInfoFromString(UncivFiles.gameInfoToString(game))
        assertEquals(RenamedObjects.CONTENT_VERSION, again.contentVersion)
        assertEquals(RenamedObjects.CONTENT_VERSION, game.clone().contentVersion)
    }

    @Test
    fun gamesOfOtherRulesetsAreLeftAlone() {
        PinnedRuleset.active = false
        val game: GameInfo = UncivFiles.gameInfoFromString(LoadGameTest().gnkWithReligion)
        assertEquals(0, game.contentVersion)
    }

    @Test
    fun rememberedDifficultyIsConverted() {
        val parameters = GameParameters().apply { difficulty = "Deity"; espionageEnabled = true }
        PinnedRuleset.enforce(GameSetupInfo(parameters, MapParameters()))
        assertEquals("Legendary", parameters.difficulty)
        assertFalse("Vanilla has no spies", parameters.espionageEnabled)
    }

    @Test
    fun everyRenamedObjectHasItsIcon() {
        val ruleset = PinnedRuleset.defaultRuleset()
        fun icon(path: String) = File("../Images.$path.png").exists()
        val missing = RenamedObjects.names.values.filterNot {
            when (it) {
                in ruleset.buildings -> icon("ConstructionIcons/BuildingIcons/$it")
                in ruleset.technologies -> icon("Tech/TechIcons/$it")
                in ruleset.policyBranches -> icon("PolicyIcons/PolicyBranchIcons/$it")
                in ruleset.policies -> it.endsWith(" Complete") || icon("PolicyIcons/PolicyIcons/$it")
                else -> it in ruleset.difficulties
            }
        }
        assertEquals(emptyList<String>(), missing)
    }
}
