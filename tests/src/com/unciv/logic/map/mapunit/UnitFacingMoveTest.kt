package com.unciv.logic.map.mapunit

import com.unciv.logic.battle.Battle
import com.unciv.logic.battle.MapUnitCombatant
import com.unciv.logic.civilization.Civilization
import com.unciv.testing.GdxTestRunner
import com.unciv.testing.TestGame
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Owner 2026-12-15: units face the way they last moved; see [UnitFacingTest] for which way is left */
@RunWith(GdxTestRunner::class)
class UnitFacingMoveTest {
    private val testGame = TestGame()
    private lateinit var civ: Civilization

    @Before
    fun setUp() {
        testGame.makeHexagonalMap(4)
        civ = testGame.addCiv()
    }

    private fun MapUnit.step(x: Int, y: Int) {
        currentMovement = 2f
        movement.moveToTile(testGame.getTile(x, y))
    }

    @Test
    fun aNewUnitFacesRight() {
        assertFalse(testGame.addUnit("Warrior", civ, testGame.getTile(0, 0)).facingLeft)
    }

    @Test
    fun aUnitFacesTheWayItLastMovedAndKeepsItOnStraightUpOrDownSteps() {
        val unit = testGame.addUnit("Warrior", civ, testGame.getTile(0, 0))
        unit.step(1, 0)   // left
        assertTrue(unit.facingLeft)
        unit.step(2, 1)   // straight up: keeps facing left
        assertTrue(unit.facingLeft)
        unit.step(1, 1)   // right
        assertFalse(unit.facingLeft)
    }

    @Test
    fun theFacingIsKeptWhenTheUnitIsCopied() {
        val unit = testGame.addUnit("Warrior", civ, testGame.getTile(0, 0))
        unit.facingLeft = true
        assertTrue(unit.clone().facingLeft)
    }

    @Test
    fun anAttackerTurnsTowardItsTarget() {
        val enemy = testGame.addCiv()
        val archer = testGame.addUnit("Archer", civ, testGame.getTile(0, 0))
        archer.currentMovement = 2f
        val target = testGame.addUnit("Warrior", enemy, testGame.getTile(1, 0))   // to the left
        Battle.attack(MapUnitCombatant(archer), MapUnitCombatant(target))
        assertTrue(archer.facingLeft)
    }
}
