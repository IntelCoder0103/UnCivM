package com.unciv.logic.online

import com.unciv.logic.map.HexCoord
import com.unciv.logic.map.TileMap
import com.unciv.models.ruleset.RulesetCache
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    private fun view() = OnlineWorldView(listOf(ana, bob, cid, dan), "Ana")

    @Test
    fun findsPlayerByHex() {
        assertEquals(bob, view().playerAt(HexCoord(1, 1)))
        assertNull(view().playerAt(HexCoord(-2, -2)))
        assertEquals(HexCoord(0, 0), view().myPosition())
    }

    /** Owner 2026-12-11: the world is an endless background with the hexes placed relative to each other, no game
     *  map: players far past any map still touch their neighbours */
    @Test
    fun neighboursNeedNoMap() {
        val far = Player("Far", "Rome", 400, 380)
        val next = Player("Next", "Greece", 401, 381)
        val apart = Player("Apart", "Egypt", 402, 380)
        val view = OnlineWorldView(listOf(far, next, apart), "Far")
        assertEquals(listOf(next), view.neighbours())
        assertEquals(listOf(far), view.touching(next).filter { it == far })
    }

    @Test
    fun neighboursAreTheTouchingPlayers() {
        assertEquals(listOf(bob), view().neighbours()) // Cid is two hexes away
    }

    @Test
    fun newPlayerNextToMeBecomesANeighbour() {
        val eve = Player("Eve", "Japan", -1, -1)
        val later = OnlineWorldView(listOf(ana, bob, cid, dan, eve), "Ana")
        assertEquals(listOf(bob, eve).toSet(), later.neighbours().toSet())
        assertEquals(eve, later.playerAt(HexCoord(-1, -1)))
    }

    @Test
    fun distanceInHexes() {
        assertEquals(1, view().distanceTo(bob))
        assertEquals(2, view().distanceTo(cid))
        assertEquals(3, view().distanceTo(dan))
    }

    // Owner 2026-12-11, world map look 1: "they don't need to have unique color, just different from neighbours"
    private val ring = listOf(HexCoord(0, 0), HexCoord(1, 0), HexCoord(0, 1), HexCoord(1, 1), HexCoord(-1, 0),
        HexCoord(0, -1), HexCoord(-1, -1)).mapIndexed { i, at -> Player("P$i", "Rome", at.x, at.y, id = i + 1L) }

    private fun touching(view: OnlineWorldView, a: Player, b: Player) =
        map[a.x, a.y].neighbors.any { it.position == HexCoord(b.x, b.y) }

    @Test
    fun touchingPlayersNeverShareAColour() {
        val view = OnlineWorldView(ring, "P0")
        val colours = view.colours()
        for (a in ring) for (b in ring)
            if (a != b && touching(view, a, b)) assertNotEquals("${a.username} ${b.username}", colours[a.id], colours[b.id])
        assertTrue(colours.values.all { it in 0 until OnlineWorldView.colourCount })
    }

    @Test
    fun aNewcomerLeavesEveryoneElsesColour() {
        val before = OnlineWorldView(ring, "P0").colours()
        val newcomer = Player("New", "Rome", 2, 1, id = 99)
        val after = OnlineWorldView(ring + newcomer, "P0").colours()
        assertEquals(before, after - newcomer.id)
    }

    /** Owner 2026-12-11: "rather than showing all countries, and user names, how about showing my land and neighbors
     *  and vessals only": me, the players touching me, my vassals and the lands I hold; nobody else */
    @Test
    fun onlyMyLandNeighboursAndVassalsAreNamed() {
        val me = Player("Ana", "Rome", 0, 0, id = 1)
        val touching = Player("Bob", "Greece", 1, 1, id = 2)
        val vassal = Player("Vic", "Egypt", 5, 5, id = 3, masterId = 1)
        val taken = Player("Tia", "China", -6, 2, id = 4, heldBy = 1)
        val stranger = Player("Sam", "Korea", 9, 0, id = 5)
        val othersVassal = Player("Oli", "India", 9, 1, id = 6, masterId = 5)
        val view = OnlineWorldView(listOf(me, touching, vassal, taken, stranger, othersVassal), "Ana")
        assertEquals(setOf(1L, 2L, 3L, 4L), view.named().map { it.id }.toSet())
        assertEquals(emptyList<Player>(), OnlineWorldView(listOf(stranger), "Ana").named())   // not in the world yet
    }

    /** Owner 2026-12-15: "show country icons on other tiles (which is not neighbors), currently it is empty so no way to
     *  know if it's empty or some user on that land": everyone not named shows just their country */
    @Test
    fun everyoneElseShowsOnlyTheirCountry() {
        val me = Player("Ana", "Rome", 0, 0, id = 1)
        val touching = Player("Bob", "Greece", 1, 1, id = 2)
        val stranger = Player("Sam", "Korea", 9, 0, id = 5)
        val othersVassal = Player("Oli", "India", 9, 1, id = 6, masterId = 5)
        val view = OnlineWorldView(listOf(me, touching, stranger, othersVassal), "Ana")
        assertEquals(listOf(5L, 6L), view.unnamed().map { it.id })
        // not in the world yet: nobody is named, so everyone shows their country
        assertEquals(listOf(5L), OnlineWorldView(listOf(stranger), "Ana").unnamed().map { it.id })
    }

    /** Owner 2026-12-15 "even i conquered and take it, i can't attack its neighbors": a taken land's neighbours are
     *  reached from its side (with my home army), and named on the map like mine */
    @Test
    fun aTakenLandsNeighboursAreReachedFromIt() {
        val me = Player("Ana", "Rome", 0, 0, id = 1)
        val taken = Player("Tia", "China", 1, 1, id = 4, heldBy = 1)
        val beyond = Player("Bea", "Greece", 2, 2, id = 2)        // two hexes from me, next to my taken land
        val touching = Player("Bob", "Egypt", -1, 0, id = 3)
        val stranger = Player("Sam", "Korea", 9, 0, id = 5)
        val view = OnlineWorldView(listOf(me, taken, beyond, touching, stranger), "Ana")
        assertEquals(taken, view.attackFrom(beyond))
        assertEquals(me, view.attackFrom(touching))
        assertNull(view.attackFrom(stranger))
        assertNull(view.attackFrom(me))
        assertTrue(beyond in view.named())
        assertTrue(stranger !in view.named())
    }
}
