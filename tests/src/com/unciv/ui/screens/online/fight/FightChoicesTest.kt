package com.unciv.ui.screens.online.fight

import com.unciv.logic.map.TileMap
import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.FightPlayer
import com.unciv.logic.online.OnlineWorldView
import com.unciv.logic.online.Permission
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

    private fun view(players: List<Player> = listOf(ana, bob, cid, eve)) = OnlineWorldView(players, "Ana")

    /** A running fight on [defender]'s land with [attackers] */
    private fun fightOn(defender: Player, vararg attackers: Player) = FightInfo(9, defender.id, "Running", 3, defender.id, now + 60_000, 1,
        listOf(FightPlayer(defender.id, "Defender")) + attackers.map { FightPlayer(it.id, "Attacker") }, WorldSettings())

    private fun actions(target: Player, fights: List<FightInfo> = emptyList(), unitsAtHome: Int = 3, players: List<Player> = listOf(ana, bob, cid, eve),
                        me: Player = ana, requests: List<Permission> = emptyList(), waiting: Boolean = false) =
        FightChoices.actionsFor(target, me, view(players), fights, unitsAtHome, now, requests, waiting)

    private val vassalAna = ana.copy(masterId = eve.id)
    private val vassalWorld = listOf(vassalAna, bob, cid, eve)
    private fun request(target: Player, state: String) = Permission(1, ana.id, target.id, state)

    @Test
    fun aLoserWaitingForTheChoiceDoesNothing() {
        assertEquals(emptyList<FightAction>(), actions(bob, waiting = true))
        assertEquals(emptyList<FightAction>(), actions(bob, fights = listOf(fightOn(bob, cid)), waiting = true))
    }

    @Test
    fun aVassalAsksFirst() {
        assertEquals(listOf(FightAction.AskToAttack), actions(bob, players = vassalWorld, me = vassalAna))
        assertEquals(emptyList<FightAction>(), actions(bob, players = vassalWorld, me = vassalAna, requests = listOf(request(bob, "Waiting"))))
        assertEquals(listOf(FightAction.AskToAttack), actions(bob, players = vassalWorld, me = vassalAna, requests = listOf(request(bob, "Used"))))
        // never their own master
        assertEquals(emptyList<FightAction>(), actions(eve, players = vassalWorld, me = vassalAna))
    }

    @Test
    fun aVassalWithPermissionAttacks() {
        val approved = listOf(request(bob, "Approved"))
        assertEquals(listOf(FightAction.Attack), actions(bob, players = vassalWorld, me = vassalAna, requests = approved))
        // joins as attacker with it, and never helps
        assertEquals(listOf(FightAction.JoinAttack), actions(bob, listOf(fightOn(bob, cid)), players = vassalWorld, me = vassalAna, requests = approved))
        assertEquals(listOf(FightAction.AskToAttack), actions(bob, listOf(fightOn(bob, cid)), players = vassalWorld, me = vassalAna))
    }

    @Test
    fun aMasterDoesNotAttackTheirVassal() {
        val vassalBob = bob.copy(masterId = ana.id)
        val world = listOf(ana, vassalBob, cid, eve)
        assertEquals(emptyList<FightAction>(), actions(vassalBob, players = world))
        assertEquals(listOf(FightAction.Help), actions(vassalBob, listOf(fightOn(vassalBob, cid)), players = world))
        val heldBob = bob.copy(heldBy = ana.id)
        assertEquals(emptyList<FightAction>(), actions(heldBob, players = listOf(ana, heldBob, cid, eve)))
    }

    @Test
    fun aMasterHelpsFromAfar() {
        val vassalCid = cid.copy(masterId = ana.id)
        val world = listOf(ana, bob, vassalCid, eve)
        assertEquals(listOf(FightAction.Help), actions(vassalCid, listOf(fightOn(vassalCid, bob)), players = world))
        assertEquals(emptyList<FightAction>(), actions(vassalCid, players = world))
    }

    @Test
    fun attackOnlyTouchingNeighbours() {
        assertEquals(listOf(FightAction.Attack), actions(bob))
        assertEquals(emptyList<FightAction>(), actions(cid))
        assertEquals(emptyList<FightAction>(), actions(ana))
    }

    @Test
    fun noAttackOnALandStillClearingItsBarbarians() {
        val clearingBob = bob.copy(clearing = true)
        assertEquals(emptyList<FightAction>(), actions(clearingBob, players = listOf(ana, clearingBob, cid, eve)))
    }

    @Test
    fun nothingWhileMyOwnLandHasBarbarians() {
        val clearingAna = ana.copy(clearing = true)
        assertEquals(emptyList<FightAction>(), actions(bob, me = clearingAna, players = listOf(clearingAna, bob, cid, eve)))
        assertEquals(emptyList<FightAction>(), actions(bob, listOf(fightOn(bob, cid)), me = clearingAna, players = listOf(clearingAna, bob, cid, eve)))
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

    /** Owner 2026-12-15: a neighbour of my taken land can be attacked from its side, the taken land itself never */
    @Test
    fun attackFromATakenLandsSide() {
        val takenBob = bob.copy(heldBy = ana.id)
        val dan = Player("Dan", "China", 2, 2, id = 6)   // next to Bob, two hexes from Ana
        val players = listOf(ana, takenBob, dan, eve)
        assertEquals(emptyList<FightAction>(), actions(dan))
        assertEquals(listOf(FightAction.Attack), actions(dan, players = players))
        assertEquals(emptyList<FightAction>(), actions(takenBob, players = players))
    }
}
