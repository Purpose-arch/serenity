package com.serenity.vpn.vpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLoopBreakerTest {
    @Test
    fun tripsOnThreeFailuresWithinWindowAndResetsAfterWindow() {
        val breaker = CrashLoopBreaker(maxFailures = 3, windowMs = 60_000L)
        assertFalse(breaker.recordFailure(nowMs = 1_000L))
        assertFalse(breaker.recordFailure(nowMs = 20_000L))
        assertTrue(breaker.recordFailure(nowMs = 59_000L))
        assertTrue(breaker.isTripped(nowMs = 60_000L))
        assertFalse(breaker.isTripped(nowMs = 121_000L))
    }

    @Test
    fun resetClearsFailures() {
        val breaker = CrashLoopBreaker(maxFailures = 3, windowMs = 60_000L)
        breaker.recordFailure(1_000L)
        breaker.recordFailure(2_000L)
        breaker.recordFailure(3_000L)
        assertTrue(breaker.isTripped(4_000L))
        breaker.reset()
        assertFalse(breaker.isTripped(4_000L))
    }
}
