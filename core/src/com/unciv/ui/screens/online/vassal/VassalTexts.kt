package com.unciv.ui.screens.online.vassal

import com.unciv.logic.online.Choice
import com.unciv.logic.online.Decided
import com.unciv.logic.online.Permission
import com.unciv.logic.online.Player
import com.unciv.logic.online.SupportRequest
import com.unciv.logic.online.fight.PlayerFightResult
import kotlin.math.ceil

/** The texts of masters, vassals and taken lands; [names] are usernames by player ID */
object VassalTexts {
    private const val minute = 60_000.0

    fun choiceText(choice: Choice, names: Map<Long, String>) = "You took [${nameOf(choice.loserId, names)}]'s capital"

    fun waitingText(choice: Choice, names: Map<Long, String>) =
        "[${nameOf(choice.takerId, names)}] took your capital and chooses what happens to your land"

    /** What the taker chose for my capital, as the loser is told */
    fun decidedText(decided: Decided, names: Map<Long, String>): String {
        val taker = nameOf(decided.choice.takerId, names)
        return when (decided.made) {
            "Vassal" -> "[$taker] made you their vassal"
            "Freed" -> "[$taker] lost their own capital before choosing: you are free"
            else -> "[$taker] took your land: you start again elsewhere with your techs, settlers and army"
        }
    }

    fun timeLeftText(choice: Choice, now: Long) = "${duration(choice.deadline - now)} left to choose"

    fun lockText(lockUntil: Long, now: Long) = if (lockUntil <= now) "You can revolt now" else "You can revolt in ${duration(lockUntil - now)}"

    /** A vassal's request, as their master sees it */
    fun requestText(permission: Permission, names: Map<Long, String>) = "Wants to attack [${nameOf(permission.targetId, names)}]"

    /** My own request, with its state */
    fun myRequestText(permission: Permission, names: Map<Long, String>) =
        "Attack [${nameOf(permission.targetId, names)}]: [${permission.state}]"

    fun tributeText(percent: Int) = "Tribute: [$percent]%"

    fun myTributeText(percent: Int, masterId: Long, names: Map<Long, String>) = "Tribute to [${nameOf(masterId, names)}]: [$percent]%"

    /** Support my master asked of me, as I see it */
    fun supportText(request: SupportRequest, names: Map<Long, String>, now: Long): String {
        val master = nameOf(request.masterId, names)
        val defender = nameOf(request.defenderId, names)
        return when (request.state) {
            "Sent" -> "Units sent against [$defender]"
            "Dropped" -> "Support against [$defender] was dropped"
            else -> "[$master] asks for units against [$defender]: " +
                if (request.deadline > now) "${duration(request.deadline - now)} left" else "late, [$master] picks them"
        }
    }

    /** Support I asked of a vassal, as their master sees it */
    fun askingText(request: SupportRequest, names: Map<Long, String>) =
        "[${nameOf(request.vassalId, names)}] against [${nameOf(request.defenderId, names)}]: [${request.state}]"

    /** What arrived in my land: tribute, given techs, or units home from a fight */
    fun deliveryText(result: PlayerFightResult) = when {
        result.techs.isNotEmpty() -> "[${result.techs.joinToString(", ")}] arrived"
        result.goldGained > 0 && result.survivors.isEmpty() && result.lostUnitNames.isEmpty() && result.enteredIds.isEmpty() ->
            "Tribute arrived: [${result.goldGained}] gold"
        else -> "Your units came home from the fight"
    }

    fun techCostText(cost: Int, gems: Int) = "Each tech costs [$cost] gems. You have [$gems]."

    fun freeText(count: Int) = "[$count] free, from your master's lead"

    /** A player's name; a taken land's with its holder's after a dot */
    fun heldLabel(player: Player, names: Map<Long, String>) =
        if (player.heldBy == 0L) player.username else "${player.username} · ${nameOf(player.heldBy, names)}"

    /** The name on a map badge: a taken land shows its holder (the badge marks it as taken) */
    fun badgeText(player: Player, names: Map<Long, String>) = if (player.heldBy == 0L) player.username else nameOf(player.heldBy, names)

    /** "[n] minutes" up to an hour, then "[n] hours", rounded up */
    private fun duration(millis: Long): String {
        val minutes = ceil(millis / minute).toInt().coerceAtLeast(1)
        return if (minutes < 60) "[$minutes] minutes" else "[${ceil(minutes / 60.0).toInt()}] hours"
    }

    private fun nameOf(id: Long, names: Map<Long, String>) = names[id] ?: "?"
}
