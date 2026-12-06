package com.unciv.ui.screens.online.fight

import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.OnlineWorldView
import com.unciv.logic.online.Player
import com.unciv.logic.online.fight.FightSetup

enum class FightAction { Attack, JoinAttack, Help }

/** What I can do to another player's land, from the world as I see it and the running fights */
object FightChoices {
    /**
     * Attack a touching neighbour with no running fight and no protection; JoinAttack or Help when their land is under
     * attack, I am not in that fight and it has room. Nothing for myself, for players who do not touch me, while my own
     * land is under attack (its units stay home), or while I have no unit at home ([unitsAtHome]).
     */
    fun actionsFor(target: Player, me: Player, view: OnlineWorldView, fights: List<FightInfo>, unitsAtHome: Int, now: Long): List<FightAction> {
        if (target.id == me.id || unitsAtHome <= 0) return emptyList()
        if (view.neighbours().none { it.id == target.id }) return emptyList()
        val running = fights.filter { it.state == "Running" }
        if (running.any { it.defenderId == me.id }) return emptyList()
        val onTarget = running.firstOrNull { it.defenderId == target.id }
            ?: return if (target.immuneUntil > now) emptyList() else listOf(FightAction.Attack)
        if (onTarget.players.any { it.id == me.id }) return emptyList()
        if (onTarget.players.count { it.role != "Defender" && !it.left } >= FightSetup.maxPlayers) return emptyList()
        return listOf(FightAction.JoinAttack, FightAction.Help)
    }
}
