package com.serenity.vpn.vpn

import java.io.File

/**
 * Circuit breaker preventing infinite `:bg` restart loops.
 * Trips after [maxFailures] within [windowMs], resilient to wall-clock jumps
 * and OS process kills when backed by [storageFile].
 */
class CrashLoopBreaker(
    maxFailures: Int = 3,
    windowMs: Long = 60_000L,
    private val storageFile: File? = null,
) {
    private val maxFailureCount = maxFailures.coerceAtLeast(1)
    private val windowDurationMs = windowMs.coerceAtLeast(1_000L)
    private val failureTimestamps = ArrayDeque<Long>()

    init {
        loadFromDisk()
    }

    @Synchronized
    fun recordFailure(nowMs: Long = System.currentTimeMillis()): Boolean {
        pruneOld(nowMs)
        failureTimestamps.addLast(nowMs)
        persistToDisk()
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
        runCatching { storageFile?.delete() }
    }

    private fun pruneOld(nowMs: Long) {
        val newest = failureTimestamps.lastOrNull()
        if (newest != null && nowMs < newest) {
            // Clock jumped backwards (NTP/timezone); clear stale timestamps so breaker won't wedge.
            failureTimestamps.clear()
            persistToDisk()
            return
        }
        val cutoff = nowMs - windowDurationMs
        var removed = false
        while (failureTimestamps.isNotEmpty() && failureTimestamps.first() < cutoff) {
            failureTimestamps.removeFirst()
            removed = true
        }
        if (removed) persistToDisk()
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        if (!file.exists()) return
        runCatching {
            file.readLines(Charsets.UTF_8)
                .mapNotNull { it.trim().toLongOrNull() }
                .sorted()
                .takeLast(maxFailureCount)
                .forEach { failureTimestamps.addLast(it) }
        }
    }

    private fun persistToDisk() {
        val file = storageFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            if (failureTimestamps.isEmpty()) {
                file.delete()
            } else {
                file.writeText(failureTimestamps.joinToString("\n"), Charsets.UTF_8)
            }
        }
    }
}
