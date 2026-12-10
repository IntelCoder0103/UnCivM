package com.unciv.logic.online

import com.unciv.logic.automation.civilization.NextTurnAutomation
import com.unciv.logic.online.fight.FightSettings
import com.unciv.logic.online.fight.FightSetup
import com.unciv.logic.online.fight.FightTestKit
import com.unciv.logic.online.fight.StarterLand
import com.unciv.logic.online.vassal.LandTransfer
import com.unciv.logic.online.vassal.RestartPackage
import com.unciv.models.metadata.GameParameters
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class OnlineBarbariansTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private fun camps(game: com.unciv.logic.GameInfo) = game.tileMap.values.filter { it.isBarbarianEncampment() }

    @Test
    fun aStarterLandHasCampsTheSettlerCanWalkTo() {
        for (seed in 1L..4L) {
            val land = StarterLand.create("Rome", "p1", seed)
            val capital = land.getCivilization("p1").units.getCivUnits().first { it.name == "Settler" }.getTile()
            val camps = camps(land)
            assertTrue("seed $seed: ${camps.size} camps", camps.isNotEmpty())
            for (camp in camps) {
                assertEquals(capital.getContinent(), camp.getContinent())
                assertTrue(camp.aerialDistanceTo(capital) > 4)
            }
            assertTrue(land.gameParameters.barbarianCampsAtStartOnly)
            assertEquals(camps.size, OnlineBarbarians.count(land).camps)
        }
    }

    @Test
    fun noCampAppearsAfterTheStart() {
        val land = StarterLand.create("Rome", "p1", 2L)
        val start = camps(land).map { it.position }.toSet()
        // every tenth turn chooses music
        com.unciv.UncivGame.Current.musicController = com.unciv.ui.audio.MusicController()
        repeat(15) {
            NextTurnAutomation.automateCivMoves(land.getCivilization("p1"))
            land.nextTurn()
        }
        assertTrue(camps(land).all { it.position in start })
    }

    @Test
    fun aLandWithNoCampAndNoBarbarianIsClear() {
        val land = StarterLand.create("Rome", "p1", 1L)
        assertFalse(OnlineBarbarians.count(land).clear)
        for (tile in camps(land)) tile.removeImprovement()
        for (unit in land.getBarbarianCivilization().units.getCivUnits().toList()) unit.destroy()
        val count = OnlineBarbarians.count(land)
        assertEquals(0, count.camps)
        assertEquals(0, count.units)
        assertTrue(count.clear)
    }

    @Test
    fun withNoCampLeftTheLastBarbariansFlee() {
        val land = StarterLand.create("Rome", "p1", 1L)
        val barbarians = land.getBarbarianCivilization()
        val camp = camps(land).first()
        barbarians.units.placeUnitNearTile(camp.position, "Brute")
        // a camp still stands: its units stay
        assertFalse(OnlineBarbarians.fleeWithoutCamps(land))
        assertTrue(OnlineBarbarians.count(land).units > 0)
        for (tile in camps(land)) tile.removeImprovement()
        assertTrue(OnlineBarbarians.fleeWithoutCamps(land))
        assertTrue(OnlineBarbarians.count(land).clear)
        assertTrue(land.getCivilization("p1").notifications.any { it.text == "The last barbarians have fled your land" })
    }

    @Test
    fun aRestartLandHasCampsToo() {
        val land = LandTransfer.restartLand("Rome", "p1", 3L, RestartPackage(emptyList(), 1, emptyList()))
        assertTrue(camps(land).isNotEmpty())
        assertTrue(land.gameParameters.barbarianCampsAtStartOnly)
    }

    @Test
    fun aLandWithoutATownTellsNoCountSoItStaysClearing() {
        val land = StarterLand.create("Rome", "p1", 1L)
        for (tile in camps(land)) tile.removeImprovement()
        assertTrue(OnlineBarbarians.count(land).clear)
        assertEquals(null, OnlineBarbarians.report(land))
        StarterLand.foundCapital(land, "p1")
        assertTrue(OnlineBarbarians.report(land)!!.clear)
    }

    @Test
    fun aFightCopyHasNoBarbarians() {
        val land = FightTestKit.land("d")
        val state = FightSetup.start(land, "d", FightSettings())
        assertTrue(camps(state.game).isEmpty())
        assertTrue(state.game.civilizations.filter { it.isBarbarian }.all { it.units.getCivUnits().none() })
        // the land itself is not changed
        assertTrue(camps(land).isNotEmpty())
    }

    @Test
    fun offlineGamesKeepNewCamps() {
        assertFalse(GameParameters().barbarianCampsAtStartOnly)
    }
}
