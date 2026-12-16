package com.unciv.ui.screens.online.fight

import com.unciv.logic.online.FightInfo
import com.unciv.logic.online.OnlineWorldView
import com.unciv.logic.online.Permission
import com.unciv.logic.online.Player
import com.unciv.logic.online.fight.FightSetup

enum class FightAction { Attack, JoinAttack, Help, AskToAttack }

/** What I can do to another player's land, from the world as I see it and the running fights */
object FightChoices {
    /**
     * Attack a touching neighbour with no running fight and no protection; JoinAttack or Help when their land is under
     * attack, I am not in that fight and it has room. Nothing for myself, for players who touch neither me nor a land I took, while my own
     * land is under attack (its units stay home), or while I have no unit at home ([unitsAtHome]).
     *
     * Masters and vassals: a vassal attacks or joins an attack only with an approved request ([myRequests]), otherwise
     * asks to (AskToAttack, unless a request waits), never helps, and never fights their own master. A master never
     * attacks their own vassal or taken land, and helps their vassal even from afar. A loser waiting for the taker's
     * choice ([waitingForAChoice]) does nothing.
     */
    fun actionsFor(target: Player, me: Player, view: OnlineWorldView, fights: List<FightInfo>, unitsAtHome: Int, now: Long,
                   myRequests: List<Permission> = emptyList(), waitingForAChoice: Boolean = false): List<FightAction> {
        // a player whose home land still has barbarians stays out of world fights
        if (target.id == me.id || unitsAtHome <= 0 || waitingForAChoice || me.clearing) return emptyList()
        val running = fights.filter { it.state == "Running" }
        if (running.any { it.defenderId == me.id }) return emptyList()
        val onTarget = running.firstOrNull { it.defenderId == target.id }
        val canEnter = onTarget != null && onTarget.players.none { it.id == me.id } &&
            onTarget.players.count { it.role != "Defender" && !it.left } < FightSetup.maxPlayers
        if (target.masterId == me.id && canEnter) return listOf(FightAction.Help)
        // a neighbour of my home, or of a land I took (attacked from its side)
        if (view.attackFrom(target) == null) return emptyList()
        val isVassal = me.masterId != 0L
        if (isVassal && target.id == me.masterId) return emptyList()
        val mine = target.masterId == me.id || target.heldBy == me.id
        val attack = when {
            mine -> null
            !isVassal || myRequests.any { it.targetId == target.id && it.state == "Approved" } -> FightAction.Attack
            myRequests.any { it.targetId == target.id && it.state == "Waiting" } -> null
            else -> FightAction.AskToAttack
        }
        if (onTarget == null) return if (target.immuneUntil > now || target.clearing) emptyList() else listOfNotNull(attack)
        if (!canEnter) return emptyList()
        val join = if (attack == FightAction.Attack) FightAction.JoinAttack else attack
        return listOfNotNull(join, FightAction.Help.takeIf { !isVassal })
    }
}
