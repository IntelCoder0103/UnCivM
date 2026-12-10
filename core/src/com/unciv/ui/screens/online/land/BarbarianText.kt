package com.unciv.ui.screens.online.land

import com.unciv.logic.online.Me

/** What the screens say about a land's barbarians: they keep a player out of world fights until all are gone */
object BarbarianText {
    /** My own line while my home land still has barbarians, else null */
    fun mine(me: Me): String? = when {
        !me.clearing -> null
        // nothing told yet: the land has no town
        me.campsLeft < 0 || me.barbarianUnits < 0 -> "Found your capital and clear your land of barbarians to fight on the world map"
        else -> "Clear your land of barbarians to fight on the world map: [${me.campsLeft}] camps and [${me.barbarianUnits}] units left"
    }

    /** About another player still clearing theirs */
    const val theirs = "Still clearing their land of barbarians: cannot be attacked yet"

    /** Told once in my land when the last barbarian is gone */
    const val cleared = "Your land is clear of barbarians"
}
