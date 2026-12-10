package com.unciv.logic.online.fight

import com.badlogic.gdx.Gdx
import com.unciv.UncivGame
import com.unciv.logic.GameInfo
import com.unciv.logic.battle.Battle
import com.unciv.logic.battle.CityCombatant
import com.unciv.logic.battle.MapUnitCombatant
import com.unciv.logic.city.City
import com.unciv.logic.map.mapunit.MapUnit
import com.unciv.logic.files.UncivFiles
import com.unciv.models.metadata.GameSettings
import com.unciv.models.ruleset.RulesetCache

/** Shared setup for the online fight tests: a game object with files and empty settings, as GameSerializationTests
 *  does, and the stored general settings put back afterwards (starting a game saves them) */
object FightTestKit {
    private var settingsBackup: GameSettings? = null

    fun prepare() {
        RulesetCache.loadRulesets(noMods = true)
        UncivGame.Current = UncivGame()
        UncivGame.Current.files = UncivFiles(Gdx.files)
        settingsBackup = UncivGame.Current.files.getGeneralSettings()
        UncivGame.Current.settings = GameSettings()
    }

    /** Starter lands by player ID, made once per test class run (making one takes a moment) */
    private val lands = HashMap<String, String>()

    /** A fresh starter land of [nation] for [playerId] */
    fun land(playerId: String, nation: String = "Rome", seed: Long = 1L): GameInfo {
        val saved = lands.getOrPut("$playerId/$nation/$seed") {
            // a land played a little: its capital founded
            UncivFiles.gameInfoToString(StarterLand.create(nation, playerId, seed).also { StarterLand.foundCapital(it, playerId) }, forceZip = true)
        }
        return UncivFiles.gameInfoFromString(saved)
    }

    fun unitIds(land: GameInfo, playerId: String): List<Int> =
        land.getCivilization(playerId).units.getCivUnits().map { it.id }.toList()

    /** A fight on [defenderId]'s starter land, with [attackers] joined from sides 2, 4, 6... with all their units */
    fun fight(defenderId: String = "d", attackers: List<String> = listOf("a1"), helpers: List<String> = emptyList(),
              defenderLand: GameInfo = land(defenderId)): FightState {
        val state = FightSetup.start(defenderLand, defenderId, FightSettings())
        for ((i, id) in (attackers + helpers).withIndex()) {
            val land = land(id, seed = 2L + i)
            val role = if (id in attackers) FightRole.Attacker else FightRole.Helper
            FightSetup.join(state, land, id, unitIds(land, id), 2 + 2 * (i % 6), role)
        }
        return state
    }

    /** [attackerId]'s Warrior stands next to [city], which is down to 1 health, and attacks it */
    fun takeTown(state: FightState, city: City, attackerId: String = "a1"): MapUnit {
        FightTurns.beginTurn(state)
        val warrior = state.game.getCivilization(attackerId).units.getCivUnits().first { it.name == "Warrior" }
        val next = city.getCenterTile().neighbors.first { it.isLand && !it.isImpassible() && it.getUnits().none() }
        warrior.removeFromTile()
        warrior.putInTile(next)
        warrior.currentMovement = 2f
        city.health = 1
        Battle.attack(MapUnitCombatant(warrior), CityCombatant(city))
        return warrior
    }

    fun restore() {
        settingsBackup?.save()
        settingsBackup = null
    }
}
