package com.serenity.vpn.vpn

/**
 * Circuit breaker preventing infinite `:bg` restart loops.
 * Trips after [maxFailures] within [windowMs], resilient to wall-clock jumps.
 */
class CrashLoopBreaker(
    maxFailures: Int = 3,
    windowMs: Long = 60_000L,
) {
    private val maxFailureCount = maxFailures.coerceAtLeast(1)
    private val windowDurationMs = windowMs.coerceAtLeast(1_000L)
    private val failureTimestamps = ArrayDeque<Long>()

    @Synchronized
    fun recordFailure(nowMs: Long = System.currentTimeMillis()): Boolean {
        pruneOld(nowMs)
        failureTimestamps.addLast(nowMs)
        return failureTimestamps.size >= maxFailureCount
    }

    @Synchronized
    fun isTripped(nowMs: Long = System.currentTimeMillis()): Boolean {
        pruneOld(nowMs)
        return failureTimestamps.size >= maxFailureCount
    }

    @Synchronized
    fun remainingCooldownMs(nowMs: Long = System.currentTimeMillis()): Long {
        pruneOld(nowMs)
        if (failureTimestamps.size < maxFailureCount) return 0L
        val oldest = failureTimestamps.firstOrNull() ?: return 0L
        return (oldest + windowDurationMs - nowMs).coerceAtLeast(0L)
    }

    @Synchronized
    fun reset() {
        failureTimestamps.clear()
    }

    private fun pruneOld(nowMs: Long) {
        val newest = failureTimestamps.lastOrNull()
        if (newest != null && nowMs < newest) {
            // Clock jumped backwards (NTP/timezone); clear stale timestamps so breaker won't wedge.
            failureTimestamps.clear()
            return
        }
        val cutoff = nowMs - windowDurationMs
        while (failureTimestamps.isNotEmpty() && failureTimestamps.first() < cutoff) {
            failureTimestamps.removeFirst()
        }
    }
}
