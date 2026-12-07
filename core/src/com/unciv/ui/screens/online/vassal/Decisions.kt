package com.unciv.ui.screens.online.vassal

import com.unciv.logic.online.Decided
import com.unciv.models.metadata.OnlineSettings

/** Which outcomes of my lost capitals to tell: each once per device, remembered in the settings like fight results */
object Decisions {
    private const val kept = 20

    /**
     * The decisions in [decided] this device has not told, now marked told in [settings] (save them afterwards). The
     * first look for an account tells nothing: what was decided before then is old news.
     */
    fun toShow(decided: List<Decided>, settings: OnlineSettings): List<Decided> {
        val ids = decided.map { it.choice.fightId }
        if (settings.decidedUser != settings.username) {
            settings.decidedUser = settings.username
            settings.shownDecided = newest(ids)
            return emptyList()
        }
        val new = decided.filter { it.choice.fightId !in settings.shownDecided }
        settings.shownDecided = newest(settings.shownDecided + new.map { it.choice.fightId })
        return new
    }

    private fun newest(ids: List<Long>) = ArrayList(ids.distinct().sorted().takeLast(kept))
}
