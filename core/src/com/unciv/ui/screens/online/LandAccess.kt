package com.unciv.ui.screens.online

import com.unciv.logic.online.Player

/** What I may do with another player's land from its hex on the world map (my own land has its own button) */
enum class LandAccess {
    /** A land I took: I play it, whether or not the computer controller runs it meanwhile */
    Open,
    /** My vassal's land: I look at it, changing nothing (owner 2026-12-15 "why can't i see my vassal's land?") */
    Look,
    None;

    companion object {
        fun of(player: Player, me: Player): LandAccess = when {
            player.id == me.id || me.id == 0L -> None
            player.heldBy == me.id -> Open
            player.masterId == me.id -> Look
            else -> None
        }
    }
}
