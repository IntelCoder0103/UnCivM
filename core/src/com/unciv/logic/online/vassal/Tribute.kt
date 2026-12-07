package com.unciv.logic.online.vassal

import com.unciv.logic.civilization.Civilization

/** A vassal's tribute: a share of the gold their land gained in a turn */
object Tribute {
    /**
     * Takes [percent] of what [civ] gained since [goldBefore] (nothing after a loss), rounded down, out of its gold;
     * returns the amount, which goes to the master
     */
    fun take(civ: Civilization, goldBefore: Int, percent: Int): Int {
        val gain = civ.gold - goldBefore
        if (gain <= 0 || percent <= 0) return 0
        val share = gain * percent.coerceAtMost(100) / 100
        civ.addGold(-share)
        return share
    }
}
