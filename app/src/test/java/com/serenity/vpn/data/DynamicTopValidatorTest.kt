package com.serenity.vpn.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicTopValidatorTest {
    @Test
    fun speedVerdict_preservesFlags() {
        val ok = DynamicTopValidator.SpeedVerdict(
            throughputKbps = 5_000,
            stabilityPassed = true,
            dropDetected = false,
        )
        assertEquals(5_000, ok.throughputKbps)
        assertTrue(ok.stabilityPassed)
        assertFalse(ok.dropDetected)

        val dropped = DynamicTopValidator.SpeedVerdict(
            throughputKbps = 800,
            stabilityPassed = false,
            dropDetected = true,
        )
        assertFalse(dropped.stabilityPassed)
        assertTrue(dropped.dropDetected)
    }

    @Test
    fun probeActiveTunnelSpeed_returnsNullOnInvalidUrl() = runBlocking {
        assertNull(DynamicTopValidator.probeActiveTunnelSpeed("not-a-valid-url"))
    }
}
