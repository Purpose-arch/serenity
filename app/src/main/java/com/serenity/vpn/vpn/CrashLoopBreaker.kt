package com.serenity.vpn.vpn

/**
 * Circuit breaker preventing infinite `:bg` restart loops.
 * Trips after [maxFailures] within [windowMs].
 */
class CrashLoopBreaker(
    private val maxFailures: Int = 3,
    private val windowMs: Long = 60_000L,
) {
    private val failureTimestamps = ArrayDeque<Long>()

    @Synchronized
    fun recordFailure(nowMs: Long = System.currentTimeMillis()): Boolean {
        pruneOld(nowMs)
        failureTimestamps.addLast(nowMs)
        return failureTimestamps.size >= maxFailures
    }

    @Synchronized
    fun isTripped(nowMs: Long = System.currentTimeMillis()): Boolean {
        pruneOld(nowMs)
        return failureTimestamps.size >= maxFailures
    }

    @Synchronized
    fun reset() {
        failureTimestamps.clear()
    }

    private fun pruneOld(nowMs: Long) {
        val cutoff = nowMs - windowMs
        while (failureTimestamps.isNotEmpty() && failureTimestamps.first() < cutoff) {
            failureTimestamps.removeFirst()
        }
    }
}
