package com.unciv.logic.online.vassal

import com.unciv.logic.online.fight.FightTestKit
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class TributeTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    @Test
    fun tributeTakesTheShareOfTheGain() {
        val civ = FightTestKit.land("1").getCivilization("1")
        civ.addGold(100 - civ.gold)
        // the turn brought 37 gold: 20% of it, rounded down
        civ.addGold(37)
        assertEquals(7, Tribute.take(civ, goldBefore = 100, percent = 20))
        assertEquals(130, civ.gold)
    }

    @Test
    fun noTributeOnALoss() {
        val civ = FightTestKit.land("1").getCivilization("1")
        civ.addGold(50 - civ.gold)
        assertEquals(0, Tribute.take(civ, goldBefore = 60, percent = 50))
        assertEquals(0, Tribute.take(civ, goldBefore = 40, percent = 0))
        assertEquals(50, civ.gold)
    }
}
