package com.unciv.logic.online.time

/**
 * The server's time as of now: [serverNow] as the server said it, moved on by the time the phone has been running since
 * ([nanoAtReceipt], a monotonic clock), so changing the phone's own clock counts nothing.
 */
class ServerTime(private val serverNow: Long, private val nanoAtReceipt: Long = System.nanoTime()) {
    fun now(nanoNow: Long = System.nanoTime()): Long = serverNow + (nanoNow - nanoAtReceipt) / 1_000_000
}
