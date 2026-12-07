package com.unciv.logic.online.vassal

import com.unciv.utils.Log

/**
 * Runs [send] (a master's [OnlineVassalPlay.sendLateSupport]) at most once every [everyMillis], from whichever screen
 * the master is on: a land's or a fight's poll calls [poll] each time it looks at the server.
 */
class LateSupportCheck(private val everyMillis: Long = 60_000L, private val send: suspend () -> Int) {
    private var last: Long? = null

    suspend fun poll(now: Long) {
        last?.let { if (now - it < everyMillis) return }
        last = now
        try { send() } catch (e: Exception) { Log.error("Late support could not be sent", e) }
    }
}
