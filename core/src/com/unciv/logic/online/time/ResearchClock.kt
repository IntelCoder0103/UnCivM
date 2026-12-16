package com.unciv.logic.online.time

import com.unciv.logic.GameInfo

/** A land's research counted by time: from its saved clock to now, at its calendar's pace */
object ResearchClock {
    /**
     * Counts the land player's research from [GameInfo.researchClock] to [now] (server ms) and moves the clock there.
     * A clock of 0 (a land from before research in real time) starts at [now]; a clock ahead of [now] waits for it.
     * Nothing without a pace (offline, fights). Call it where [game] is not being played meanwhile. The science added.
     */
    fun countTo(game: GameInfo, now: Long): Int {
        val pace = game.researchPace ?: return 0
        if (game.researchClock <= 0) { game.researchClock = now; return 0 }
        if (now <= game.researchClock) return 0
        val added = pace.count(game.getCurrentPlayerCivilization(), game.researchClock, now)
        game.researchClock = now
        return added
    }
}
