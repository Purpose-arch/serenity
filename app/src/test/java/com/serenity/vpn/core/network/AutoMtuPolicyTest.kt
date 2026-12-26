package com.serenity.vpn.core.network

import com.serenity.vpn.core.model.NetworkKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMtuPolicyTest {

    @Test
    fun cellularUses1360WhenAutoEnabled() {
        val mtu = AutoMtuPolicy.resolveEffectiveMtu(
            baseMtu = 1400,
            networkKind = NetworkKind.CELLULAR,
            autoCellularMtuEnabled = true,
        )
        assertEquals(AutoMtuPolicy.CELLULAR_MTU, mtu)
    }

    @Test
    fun wifiKeepsConfiguredBaseMtu() {
        val mtu = AutoMtuPolicy.resolveEffectiveMtu(
            baseMtu = 1450,
            networkKind = NetworkKind.WIFI,
            autoCellularMtuEnabled = true,
        )
        assertEquals(1450, mtu)
    }

    @Test
    fun respectsDisabledAutoCellularMtu() {
        val mtu = AutoMtuPolicy.resolveEffectiveMtu(
            baseMtu = 1420,
            networkKind = NetworkKind.CELLULAR,
            autoCellularMtuEnabled = false,
        )
        assertEquals(1420, mtu)
    }

    @Test
    fun clampsOutOfRangeBaseMtu() {
        assertEquals(
            AutoMtuPolicy.MIN_MTU,
            AutoMtuPolicy.resolveEffectiveMtu(900, NetworkKind.WIFI, true),
        )
        assertEquals(
            AutoMtuPolicy.MAX_MTU,
            AutoMtuPolicy.resolveEffectiveMtu(1800, NetworkKind.WIFI, true),
        )
    }

    @Test
    fun detectsWhenTunnelRestartIsNeeded() {
        assertTrue(
            AutoMtuPolicy.shouldRestartTunnel(
                previousNetwork = NetworkKind.WIFI,
                newNetwork = NetworkKind.CELLULAR,
                baseMtu = 1400,
                autoCellularMtuEnabled = true,
            ),
        )
        assertFalse(
            AutoMtuPolicy.shouldRestartTunnel(
                previousNetwork = NetworkKind.WIFI,
                newNetwork = NetworkKind.CELLULAR,
                baseMtu = 1320,
                autoCellularMtuEnabled = true,
            ),
        )
        assertFalse(
            AutoMtuPolicy.shouldRestartTunnel(
                previousNetwork = NetworkKind.WIFI,
                newNetwork = NetworkKind.CELLULAR,
                baseMtu = 1400,
                autoCellularMtuEnabled = false,
            ),
        )
    }
}
