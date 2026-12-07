package com.unciv.logic.online.vassal

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LateSupportCheckTest {
    @Test
    fun itSendsAtMostOnceAMinute() = runBlocking {
        var sends = 0
        val check = LateSupportCheck(everyMillis = 60_000L) { sends++; 0 }
        check.poll(1_000L)
        check.poll(30_000L)
        assertEquals(1, sends)
        check.poll(61_000L)
        assertEquals(2, sends)
    }

    @Test
    fun aFailedSendDoesNotStopLaterOnes() = runBlocking {
        var sends = 0
        val check = LateSupportCheck(everyMillis = 10L) { sends++; throw IllegalStateException("no server") }
        check.poll(0L)
        check.poll(20L)
        assertEquals(2, sends)
    }
}
