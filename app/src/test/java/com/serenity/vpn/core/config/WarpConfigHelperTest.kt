package com.serenity.vpn.core.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WarpConfigHelperTest {
    @Test
    fun buildsOptInWarpSpecWithClampedMtuAndPrivacyNotice() {
        val spec = WarpConfigHelper.buildOptInFallbackSpec(detourTag = "bridge", mtu = 1600)
        assertEquals(WarpConfigHelper.DEFAULT_ENDPOINT_HOST, spec.endpointHost)
        assertEquals(2408, spec.endpointPort)
        assertEquals(1420, spec.mtu)
        assertEquals("bridge", spec.detourTag)
        assertTrue(spec.privacyNoticeEn.contains("cloudflare"))
        assertTrue(spec.privacyNoticeRu.contains("cloudflare"))
    }
}
