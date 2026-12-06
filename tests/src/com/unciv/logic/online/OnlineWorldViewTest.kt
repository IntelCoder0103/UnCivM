package com.unciv.logic.online

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.TileMap
import com.unciv.models.ruleset.RulesetCache
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class OnlineWorldViewTest {
    private val map: TileMap by lazy {
        RulesetCache.loadRulesets(noMods = true)
        val ruleset = RulesetCache.getVanillaRuleset()
        TileMap(4, ruleset).apply { setTransients(ruleset, false) }
    }

    private val ana = Player("Ana", "Rome", 0, 0)
    private val bob = Player("Bob", "Greece", 1, 1)
    private val cid = Player("Cid", "Egypt", 2, 0)
    private val dan = Player("Dan", "China", 2, -1)

    private fun view() = OnlineWorldView(map, listOf(ana, bob, cid, dan), "Ana")

    @Test
    fun findsPlayerByHex() {
        assertEquals(bob, view().playerAt(HexCoord(1, 1)))
        assertNull(view().playerAt(HexCoord(-2, -2)))
        assertEquals(HexCoord(0, 0), view().myPosition())
    }

    @Test
    fun neighboursAreTheTouchingPlayers() {
        assertEquals(listOf(bob), view().neighbours()) // Cid is two hexes away
    }

    @Test
    fun newPlayerNextToMeBecomesANeighbour() {
        val eve = Player("Eve", "Japan", -1, -1)
        val later = OnlineWorldView(map, listOf(ana, bob, cid, dan, eve), "Ana")
        assertEquals(listOf(bob, eve).toSet(), later.neighbours().toSet())
        assertEquals(eve, later.playerAt(HexCoord(-1, -1)))
    }

    @Test
    fun distanceInHexes() {
        assertEquals(1, view().distanceTo(bob))
        assertEquals(2, view().distanceTo(cid))
        assertEquals(3, view().distanceTo(dan))
    }
}
