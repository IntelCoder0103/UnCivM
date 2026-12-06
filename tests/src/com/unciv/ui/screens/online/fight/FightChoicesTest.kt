package com.unciv.ui.screens.online.fight

import com.unciv.logic.map.TileMap
import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.FightPlayer
import com.unciv.logic.online.OnlineWorldView
import com.unciv.logic.online.Player
import com.unciv.logic.online.WorldSettings
import com.unciv.models.ruleset.RulesetCache
import com.unciv.testing.GdxTestRunner
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(GdxTestRunner::class)
class FightChoicesTest {
    private val map: TileMap by lazy {
        RulesetCache.loadRulesets(noMods = true)
        val ruleset = RulesetCache.getVanillaRuleset()
        TileMap(4, ruleset).apply { setTransients(ruleset, false) }
    }
    private val now = 1_000_000L

    private val ana = Player("Ana", "Rome", 0, 0, id = 1)
    private val bob = Player("Bob", "Greece", 1, 1, id = 2)
    private val cid = Player("Cid", "Egypt", 2, 0, id = 3) // two hexes from Ana, next to Bob
    private val eve = Player("Eve", "Japan", -1, -1, id = 5)

    private fun view(players: List<Player> = listOf(ana, bob, cid, eve)) = OnlineWorldView(map, players, "Ana")

    /** A running fight on [defender]'s land with [attackers] */
    private fun fightOn(defender: Player, vararg attackers: Player) = FightInfo(9, defender.id, "Running", 3, defender.id, now + 60_000, 1,
        listOf(FightPlayer(defender.id, "Defender")) + attackers.map { FightPlayer(it.id, "Attacker") }, WorldSettings())

    private fun actions(target: Player, fights: List<FightInfo> = emptyList(), unitsAtHome: Int = 3, players: List<Player> = listOf(ana, bob, cid, eve)) =
        FightChoices.actionsFor(target, ana, view(players), fights, unitsAtHome, now)

    @Test
    fun attackOnlyTouchingNeighbours() {
        assertEquals(listOf(FightAction.Attack), actions(bob))
        assertEquals(emptyList<FightAction>(), actions(cid))
        assertEquals(emptyList<FightAction>(), actions(ana))
    }

    @Test
    fun noAttackOnImmuneOrBusyLand() {
        val immuneBob = bob.copy(immuneUntil = now + 1)
        assertEquals(emptyList<FightAction>(), actions(immuneBob, players = listOf(ana, immuneBob, cid, eve)))
        // under attack by someone else: join or help instead
        assertEquals(listOf(FightAction.JoinAttack, FightAction.Help), actions(bob, listOf(fightOn(bob, cid))))
    }

    @Test
    fun joinOrHelpALandUnderAttack() {
        assertEquals(listOf(FightAction.JoinAttack, FightAction.Help), actions(eve, listOf(fightOn(eve, cid))))
        // already in that fight
        assertEquals(emptyList<FightAction>(), actions(bob, listOf(fightOn(bob, ana))))
    }

    @Test
    fun noActionsWithoutUnitsAtHome() {
        assertEquals(emptyList<FightAction>(), actions(bob, unitsAtHome = 0))
        // my own land is under attack: its units stay home
        assertEquals(emptyList<FightAction>(), actions(bob, listOf(fightOn(ana, eve))))
    }

    @Test
    fun fullFightOffersNothing() {
        val others = (10L..15L).map { Player("P$it", "Rome", 9, 9, id = it) }
        assertEquals(emptyList<FightAction>(), actions(bob, listOf(fightOn(bob, *others.toTypedArray()))))
    }
}
