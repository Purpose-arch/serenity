package com.serenity.vpn.vpn.privileged

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootTproxyControllerTest {

    @Test
    fun setupIncludesReservedBypassAndOptionalHotspot() {
        val noHotspot = RootTproxyController.buildSetupCommands(tproxyPort = 12345, includeHotspot = false)
        assertTrue(noHotspot.any { it.contains("192.168.0.0/16 -j RETURN") })
        assertTrue(noHotspot.any { it.contains("--on-port 12345") })
        assertFalse(noHotspot.any { it.contains("-i ap+") })

        val withHotspot = RootTproxyController.buildSetupCommands(tproxyPort = 12345, includeHotspot = true)
        assertTrue(withHotspot.any { it.contains("-i ap+") })
        assertTrue(withHotspot.any { it.contains("-i wlan+") })
    }

    @Test
    fun teardownDeletesChainAndRoutingRule() {
        val teardown = RootTproxyController.buildTeardownCommands()
        assertTrue(teardown.any { it.contains("-X ${RootTproxyController.CHAIN_NAME}") })
        assertTrue(teardown.any { it.contains("ip rule del") })
        assertTrue(teardown.any { it.contains("ip route del") })
    }
}
