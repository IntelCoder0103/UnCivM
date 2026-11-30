package com.unciv.models.metadata

import com.unciv.Constants
import com.unciv.logic.map.MapParameters
import com.unciv.models.ruleset.Ruleset
import com.unciv.models.ruleset.RulesetCache

/**
 *  The one ruleset players of this game can use: Vanilla, without mods.
 *
 *  Do **not** instead change the field defaults of [GameParameters.baseRuleset] or [MapParameters.baseRuleset]:
 *  saves omit default values, so a Gods & Kings save stores no ruleset name at all and would then silently load as Vanilla.
 */
object PinnedRuleset {
    /** Turned off in unit tests, as most of them use Gods & Kings */
    var active = true

    val name = BaseRuleset.Civ_V_Vanilla.fullName

    /** The ruleset to show or use when nothing else decides */
    fun defaultRuleset(): Ruleset = RulesetCache[defaultName()]!!

    fun defaultName(): String = if (active) name else BaseRuleset.Civ_V_GnK.fullName

    fun isAllowed(baseRuleset: String, mods: Collection<String>) =
        !active || baseRuleset == name && mods.isEmpty()

    /** Makes [parameters] use the pinned ruleset, replacing choices it does not have */
    fun enforce(parameters: GameParameters) {
        if (!active) return
        parameters.baseRuleset = name
        parameters.mods.clear()
        val ruleset = RulesetCache[name] ?: return
        val special = setOf(Constants.random, Constants.spectator)
        for (player in parameters.players)
            if (player.chosenCiv !in special && player.chosenCiv !in ruleset.nations)
                player.chosenCiv = Constants.random
        parameters.randomNationsPool.removeAll { it !in ruleset.nations }
        parameters.victoryTypes.removeAll { it !in ruleset.victories }
        parameters.difficulty = RenamedObjects.newName(parameters.difficulty)
        parameters.espionageEnabled = false  // Vanilla has no spies, only empty screens for them
        if (parameters.difficulty !in ruleset.difficulties) parameters.difficulty = GameParameters().difficulty
        if (parameters.speed !in ruleset.speeds) parameters.speed = GameParameters().speed
        if (parameters.startingEra !in ruleset.eras) parameters.startingEra = ruleset.eras.keys.first()
    }

    fun enforce(parameters: MapParameters) {
        if (!active) return
        parameters.baseRuleset = name
        parameters.mods.clear()
    }

    fun enforce(setup: GameSetupInfo) {
        enforce(setup.gameParameters)
        enforce(setup.mapParameters)
    }
}
