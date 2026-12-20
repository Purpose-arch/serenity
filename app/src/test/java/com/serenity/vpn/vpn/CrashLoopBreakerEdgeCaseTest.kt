package com.serenity.vpn.vpn

import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLoopBreakerEdgeCaseTest {
    @Test
    fun backwardClockJump_clearsBreakerSoServiceNeverWedges() {
        val breaker = CrashLoopBreaker(maxFailures = 2, windowMs = 60_000L)
        val t0 = 1_000_000L
        assertFalse(breaker.recordFailure(t0))
        assertTrue(breaker.recordFailure(t0 + 1_000L))
        assertTrue(breaker.isTripped(t0 + 2_000L))
        // Simulate NTP jumping clock backwards by 10 seconds
        assertFalse(breaker.isTripped(t0 - 10_000L))
    }

    @Test
    fun forwardClockJump_expiresOldFailures() {
        val breaker = CrashLoopBreaker(maxFailures = 2, windowMs = 60_000L)
        val t0 = 1_000_000L
        breaker.recordFailure(t0)
        breaker.recordFailure(t0 + 500L)
        assertTrue(breaker.isTripped(t0 + 1_000L))
        assertFalse(breaker.isTripped(t0 + 61_000L))
    }

    @Test
    fun loadFromDisk_ignoresFutureTimestamps() {
        val dir = createTempDirectory("clb_future").toFile()
        try {
            val file = dir.resolve("crash.log")
            val farFuture = System.currentTimeMillis() + 86_400_000L
            file.writeText("$farFuture\n$farFuture\n$farFuture\n")
            val breaker = CrashLoopBreaker(maxFailures = 3, windowMs = 60_000L, storageFile = file)
            assertFalse(breaker.isTripped())
        } finally {
            dir.deleteRecursively()
        }
    }
}
