package com.unciv.logic.online.fight

import com.unciv.logic.GameInfo
import com.unciv.logic.battle.Battle
import com.unciv.logic.battle.MapUnitCombatant
import com.unciv.logic.battle.TargetHelper
import com.unciv.logic.files.UncivFiles
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.map.tile.Tile
import com.unciv.logic.online.fight.FightTestKit.land
import com.unciv.logic.online.fight.FightTestKit.unitIds
import com.unciv.testing.GdxTestRunner
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Whole fights where only the save text passes between players, as it will between phones */
@RunWith(GdxTestRunner::class)
class WholeFightTest {
    @Before fun setUp() = FightTestKit.prepare()
    @After fun tearDown() = FightTestKit.restore()

    private val attackers = (1..6).map { "a$it" }

    /** A fight with six attackers of 2 units each; also returns their real lands, units already moved out */
    private fun sixAttackers(): Pair<FightState, Map<String, GameInfo>> {
        val state = FightSetup.start(land("d"), "d", FightSettings())
        val lands = attackers.withIndex().associate { (i, id) ->
            val home = land(id, seed = 2L + i)
            val joined = FightSetup.join(state, home, id, unitIds(home, id).take(2), 2 + 2 * i, FightRole.Attacker)
            FightSetup.removeSentUnits(home, id, joined.entered)
            id to home
        }
        return state to lands
    }

    /** Everything a hand-off must keep: units, towns, gold, war and the fight's own fields */
    private fun snapshot(state: FightState): String {
        val game = state.game
        val civs = game.civilizations.sortedBy { it.civID }.joinToString("\n") { civ ->
            val units = civ.units.getCivUnits().sortedBy { it.id }.joinToString { u ->
                "${u.id}:${u.name}@${u.getTile().position} hp${u.health} m${u.currentMovement} a${u.attacksThisTurn} " +
                    "f${u.turnsFortified} act${u.action} xp${u.promotions.XP} ${u.promotions.promotions.sorted()}"
            }
            val towns = civ.cities.joinToString { "${it.id} hp${it.health} att${it.attackedThisTurn}" }
            val war = civ.diplomacy.mapValues { "${it.value.diplomaticStatus}/${it.value.hasOpenBorders}" }.toSortedMap()
            "${civ.civID} gold${civ.gold} [$units] [$towns] $war"
        }
        val fight = with(state) {
            "r$round t$turnIndex v$version att$attackerIds help$helperIds pend$pendingJoins sw$pendingSwitchIds left$leftIds " +
                "absent$absentIds owners${townOwners.toSortedMap()} lastGold${goldAtLastCheck.toSortedMap()}"
        }
        return "$fight\n$civs"
    }

    /** Saves and loads the fight, checks nothing was lost, and returns the loaded copy */
    private fun handOff(state: FightState): FightState {
        val loaded = FightState.fromSaveString(state.toSaveString())
        assertEquals(snapshot(state), snapshot(loaded))
        return loaded
    }

    @Test
    fun sixAttackersHandOffEveryTurn() {
        var (state, _) = sixAttackers()
        var handOffs = 0
        while (state.result == null) {
            val id = state.currentPlayerId()
            when {
                state.round == 2 && id == "a3" && state.sideOf("a3") == FightRole.Attacker -> {
                    FightTurns.beginTurn(state)
                    FightSides.switchSide(state, "a3") // 1:6 becomes 2:5
                }
                state.round == 3 && id == "a5" -> {
                    FightTurns.beginTurn(state)
                    FightEnd.leave(state, "a5") // 2:4
                }
                else -> FightStandIn.playTurn(state)
            }
            state = handOff(state)
            handOffs++
            assertTrue("the fight ends within its rounds", state.round <= state.settings.rounds + 1)
        }
        assertTrue(handOffs > 7)
        assertEquals(FightRole.Helper, state.sideOf("a3"))
        assertTrue("a5" in state.leftIds)
        assertNotNull(state.result!!.players["a5"])
    }

    /** As the spike's live orders: each unit attacks the weakest enemy in reach, or moves towards [target] */
    private fun order(unit: MapUnit, target: Tile) {
        if (unit.isDestroyed) return
        if (unit.canAttack()) {
            val enemy = TargetHelper.getAttackableEnemies(unit, unit.movement.getDistanceToTiles())
                .filter { it.combatant != null }.minByOrNull { it.combatant!!.getHealth() }
            if (enemy != null && Battle.movePreparingAttack(MapUnitCombatant(unit), enemy)) {
                Battle.attackOrNuke(MapUnitCombatant(unit), enemy)
                return
            }
        }
        if (unit.hasMovement() && unit.movement.canReach(target)) unit.movement.headTowards(target)
    }

    @Test
    fun liveDefenderOrders() {
        var (state, _) = sixAttackers()
        while (state.result == null) {
            if (state.currentPlayerId() == "d") {
                FightTurns.beginTurn(state)
                val defender = state.game.getCivilization("d")
                val enemies = state.game.civilizations.filter { it.isAtWarWith(defender) }.flatMap { it.units.getCivUnits().toList() }
                for (unit in defender.units.getCivUnits().toList()) repeat(2) {
                    val nearest = enemies.filter { !it.isDestroyed }.minByOrNull { it.getTile().aerialDistanceTo(unit.getTile()) }
                    if (nearest != null && state.result == null) { order(unit, nearest.getTile()); FightEnd.checkAfterOrder(state) }
                }
                if (state.result == null) FightTurns.endTurn(state)
            } else FightStandIn.playTurn(state)
            state = handOff(state)
        }
        assertNotNull(state.result)
    }

    @Test
    fun sameSaveSameLuck() {
        val (state, _) = sixAttackers()
        val saved = state.toSaveString()
        val damage = (1..2).map {
            val copy = FightState.fromSaveString(saved)
            val game = copy.game
            val warrior = game.getCivilization("a1").units.getCivUnits().first { it.name == "Warrior" }
            val target = game.getCivilization("d").units.getCivUnits().first { it.name == "Warrior" }
            val next = target.getTile().neighbors.first { it.isLand && !it.isImpassible() && it.getUnits().none() && !it.isCityCenter() }
            warrior.removeFromTile()
            warrior.putInTile(next)
            Battle.attack(MapUnitCombatant(warrior), MapUnitCombatant(target))
        }
        assertEquals(damage[0], damage[1])
    }

    @Test
    fun endToEndApply() {
        var (state, lands) = sixAttackers()
        val defenderLand = land("d")
        val before = (lands.mapValues { it.value.getCivilization(it.key).units.getCivUnits().count() } +
            ("d" to defenderLand.getCivilization("d").units.getCivUnits().count()))
        while (state.result == null) { FightStandIn.playTurn(state); state = handOff(state) }
        val result = state.result!!
        FightResultApplier.apply(result, defenderLand, lands)
        for ((id, land) in lands + ("d" to defenderLand)) {
            val loaded = UncivFiles.gameInfoFromString(UncivFiles.gameInfoToString(land, forceZip = true))
            val count = loaded.getCivilization(id).units.getCivUnits().count()
            val expected = if (id == "d") result.players["d"]!!.survivors.size else before[id]!! + result.players[id]!!.survivors.size
            assertEquals("units of $id", expected, count)
        }
    }
}
