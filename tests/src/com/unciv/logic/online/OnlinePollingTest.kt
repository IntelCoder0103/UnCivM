package com.unciv.logic.online

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class OnlinePollingTest {
    @Test
    fun pollingStopsOnceTheScreenIsGone() = runBlocking {
        var ticks = 0
        var shown = true
        pollWhile(intervalMillis = 1, shown = { shown }) {
            ticks++
            if (ticks == 2) shown = false
        }
        assertEquals(2, ticks)
    }

    @Test
    fun pollingNeverStartsForAScreenAlreadyGone() = runBlocking {
        var ticks = 0
        pollWhile(intervalMillis = 1, shown = { false }) { ticks++ }
        assertEquals(0, ticks)
    }
}
