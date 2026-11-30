package com.unciv.models.metadata

import com.badlogic.gdx.Gdx
import com.unciv.Constants
import com.unciv.UncivGame
import com.unciv.logic.GameStarter
import com.unciv.logic.LoadGameTest
import com.unciv.logic.RulesetNotAvailableException
import com.unciv.logic.civilization.PlayerType
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.map.MapParameters
import com.unciv.logic.map.MapSize
import com.unciv.models.ruleset.RulesetCache
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(GdxTestRunner::class)
class PinnedRulesetTest {
    private val vanilla = BaseRuleset.Civ_V_Vanilla.fullName
    private val gnk = BaseRuleset.Civ_V_GnK.fullName

    @Before
    fun setUp() {
        RulesetCache.loadRulesets(noMods = true)
        UncivGame.Current = UncivGame()
        UncivGame.Current.files = UncivFiles(Gdx.files)
        UncivGame.Current.settings = GameSettings()
        PinnedRuleset.active = true
    }

    @After
    fun tearDown() {
        PinnedRuleset.active = false
    }

    private fun gnkParameters() = GameParameters().apply {
        baseRuleset = gnk
        mods.add("Some Mod")
        players = arrayListOf(
            Player("The Maya").apply { playerType = PlayerType.Human },
            Player("Rome"),
            Player(Constants.spectator),
            Player(Constants.random)
        )
        randomNationsPool = arrayListOf("The Maya", "Rome")
        victoryTypes = arrayListOf("Domination", "No such victory")
    }

    @Test
    fun enforceSetsVanillaWithoutMods() {
        val parameters = gnkParameters()
        PinnedRuleset.enforce(parameters)
        assertEquals(vanilla, parameters.baseRuleset)
        assertTrue(parameters.mods.isEmpty())
    }

    @Test
    fun enforceReplacesWhatVanillaDoesNotHave() {
        val parameters = gnkParameters()
        PinnedRuleset.enforce(parameters)
        assertEquals(listOf(Constants.random, "Rome", Constants.spectator, Constants.random), parameters.players.map { it.chosenCiv })
        assertEquals(PlayerType.Human, parameters.players[0].playerType)
        assertEquals(listOf("Rome"), parameters.randomNationsPool.toList())
        assertEquals(listOf("Domination"), parameters.victoryTypes.toList())
    }

    @Test
    fun enforceSetsVanillaOnMaps() {
        val parameters = MapParameters().apply { baseRuleset = gnk; mods.add("Some Mod") }
        PinnedRuleset.enforce(parameters)
        assertEquals(vanilla, parameters.baseRuleset)
        assertTrue(parameters.mods.isEmpty())
    }

    @Test
    fun onlyVanillaWithoutModsIsAllowed() {
        assertTrue(PinnedRuleset.isAllowed(vanilla, emptyList()))
        assertFalse(PinnedRuleset.isAllowed(gnk, emptyList()))
        assertFalse(PinnedRuleset.isAllowed(vanilla, listOf("Some Mod")))
    }

    @Test
    fun nothingChangesWhenInactive() {
        PinnedRuleset.active = false
        val parameters = gnkParameters()
        PinnedRuleset.enforce(parameters)
        assertEquals(gnk, parameters.baseRuleset)
        assertEquals("The Maya", parameters.players[0].chosenCiv)
        assertTrue(PinnedRuleset.isAllowed(gnk, listOf("Some Mod")))
        assertEquals(gnk, PinnedRuleset.defaultRuleset().name)
    }

    @Test
    fun defaultRulesetIsVanilla() = assertEquals(vanilla, PinnedRuleset.defaultRuleset().name)

    @Test
    fun rememberedSetupBecomesVanilla() {
        UncivGame.Current.settings.lastGameSetup = GameSetupInfo(gnkParameters(), MapParameters())
        val setup = GameSetupInfo.fromSettings()
        assertEquals(vanilla, setup.gameParameters.baseRuleset)
        assertEquals(vanilla, setup.mapParameters.baseRuleset)
        assertTrue(setup.gameParameters.mods.isEmpty())
    }

    @Test
    fun firstSetupIsVanilla() =
        assertEquals(vanilla, GameSetupInfo.fromSettings().gameParameters.baseRuleset)

    @Test
    fun newGameIsVanillaEvenWhenAskedForAnother() {
        val setup = GameSetupInfo(gnkParameters(), MapParameters().apply { mapSize = MapSize.Tiny; seed = 42L })
        val game = GameStarter.startNewGame(setup)
        assertEquals(vanilla, game.gameParameters.baseRuleset)
        assertEquals(setOf(vanilla), game.ruleset.mods.toSet())
        assertEquals(vanilla, game.tileMap.mapParameters.baseRuleset)
        assertTrue(game.civilizations.none { it.civName == "The Maya" })
    }

    @Test
    fun godsAndKingsSaveIsRefused() {
        val exception = assertThrows(RulesetNotAvailableException::class.java) {
            UncivFiles.gameInfoFromString(LoadGameTest().gnkWithReligion)
        }
        assertFalse("Players should not read the other ruleset's name", exception.message!!.contains("Gods"))
    }

    @Test
    fun vanillaSaveLoads() {
        assertEquals(vanilla, UncivFiles.gameInfoFromString(LoadGameTest().vanillaGameWithCityStates).gameParameters.baseRuleset)
    }

    /** Autosave loading falls back to older autosaves - that must not hide why the latest one cannot be used */
    @Test
    fun refusedAutosaveReportsTheRealReason() {
        val files = autosaveFolder("Autosave" to LoadGameTest().gnkWithReligion)
        assertThrows(RulesetNotAvailableException::class.java) { files.autosaves.loadLatestAutosave() }
    }

    @Test
    fun refusedAutosaveDoesNotSilentlyOpenAnOlderGame() {
        val files = autosaveFolder(
            "Autosave" to LoadGameTest().gnkWithReligion,
            "Autosave" + "-Old-1" to LoadGameTest().vanillaGameWithCityStates
        )
        assertThrows(RulesetNotAvailableException::class.java) { files.autosaves.loadLatestAutosave() }
    }

    @Test
    fun unreadableOnlyAutosaveReportsTheRealReason() {
        val files = autosaveFolder("Autosave" to "this is not a save")
        val exception = assertThrows(Exception::class.java) { files.autosaves.loadLatestAutosave() }
        assertFalse("The original problem was lost", exception is NoSuchElementException)
    }

    @Test
    fun unreadableAutosaveStillFallsBackToAnOlderOne() {
        val files = autosaveFolder(
            "Autosave" to "this is not a save",
            "Autosave" + "-Old-1" to LoadGameTest().vanillaGameWithCityStates
        )
        assertEquals(vanilla, files.autosaves.loadLatestAutosave().gameParameters.baseRuleset)
    }

    private fun autosaveFolder(vararg saves: Pair<String, String>): UncivFiles {
        val folder = File.createTempFile("unciv-autosaves", "").apply { delete(); mkdirs(); deleteOnExit() }
        val files = UncivFiles(Gdx.files, folder.path)
        for ((name, content) in saves) files.getSave(name).writeString(content, false, Charsets.UTF_8.name())
        return files
    }

    /** Saves omit default values, so a Gods & Kings save has no ruleset name: changing the default would turn it into Vanilla. */
    @Test
    fun storedDefaultsStayGodsAndKings() {
        assertEquals(gnk, GameParameters().baseRuleset)
        assertEquals(gnk, MapParameters().baseRuleset)
    }
}
