package com.unciv.logic.online

import kotlinx.coroutines.delay

/** Waits [intervalMillis], then runs [tick], for as long as [shown] says the screen that asked is still up */
suspend fun pollWhile(intervalMillis: Long, shown: () -> Boolean, tick: suspend () -> Unit) {
    while (true) {
        delay(intervalMillis)
        if (!shown()) return
        tick()
    }
}
