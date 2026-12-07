package com.unciv.ui.screens.online.fight

import com.unciv.logic.online.FightInfo
import com.unciv.models.metadata.OnlineSettings

/** Which fight results to show: each once per device, remembered in the settings so a restart does not lose them */
object FightResults {
    /** How many shown results the settings keep */
    private const val kept = 20

    /**
     * The fights in [mine] that ended and whose result this device has not shown, now marked shown in [settings]
     * (save them afterwards). The first look for an account shows nothing: fights that ended before then are old news.
     */
    fun toShow(mine: List<FightInfo>, settings: OnlineSettings): List<FightInfo> {
        val ended = mine.filter { it.state != "Running" }
        if (settings.resultsUser != settings.username) {
            settings.resultsUser = settings.username
            settings.shownResults = newest(ended.map { it.id })
            return emptyList()
        }
        val new = ended.filter { it.id !in settings.shownResults }
        settings.shownResults = newest(settings.shownResults + new.map { it.id })
        return new
    }

    /** The result of fight [id] was shown elsewhere (the fight's own screen), so the world does not show it again */
    fun markShown(id: Long, settings: OnlineSettings) {
        settings.shownResults = newest(settings.shownResults + id)
    }

    /** Fight IDs only grow: the newest are the highest */
    private fun newest(ids: List<Long>) = ArrayList(ids.distinct().sorted().takeLast(kept))
}
