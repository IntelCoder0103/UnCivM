package com.unciv.logic.online.vassal

import com.unciv.logic.civilization.Civilization
import com.unciv.logic.online.time.TechGate
import com.unciv.models.ruleset.tech.Technology

/**
 * A master giving a tech to a vassal or a taken land. The engine's addTechnology checks nothing, so the rules are here:
 * the giver has it, the receiver does not, it is not past the receiver's era (the gate era, so Vanilla's late techs count
 * in their gate eras), and the receiver has its prerequisites.
 */
object TechTransfer {
    /** Why [tech] cannot go from [giver] to [receiver], or null when it can; [gate] gives the eras (null: the ruleset's) */
    fun problem(tech: Technology, giver: Civilization, receiver: Civilization, gate: TechGate?): String? {
        val receiverEra = eraIndex(receiver, gate)
        return when {
            !giver.tech.isResearched(tech.name) -> "You do not have [${tech.name}]"
            receiver.tech.isResearched(tech.name) -> "They have [${tech.name}] already"
            eraOf(tech, receiver, gate) > receiverEra -> "[${tech.name}] is past their era"
            else -> tech.prerequisites.firstOrNull { !receiver.tech.isResearched(it) }?.let { "They need [$it] first" }
        }
    }

    /** [civ]'s era: the latest gate era among its techs, by index in the ruleset's eras */
    fun eraIndex(civ: Civilization, gate: TechGate?): Int = civ.tech.researchedTechnologies.maxOfOrNull { eraOf(it, civ, gate) } ?: 0

    private fun eraOf(tech: Technology, civ: Civilization, gate: TechGate?) =
        civ.gameInfo.ruleset.eras.keys.indexOf(gate?.gateEra(tech) ?: tech.era())

    /** What [giver] can give [receiver] now, in the order of the tech tree */
    fun givable(giver: Civilization, receiver: Civilization, gate: TechGate?): List<Technology> =
        giver.tech.researchedTechnologies.filter { problem(it, giver, receiver, gate) == null }
            .sortedWith(compareBy({ it.column?.columnNumber ?: 0 }, { it.row }))
}
