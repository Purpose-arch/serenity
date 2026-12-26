package com.serenity.vpn.core.network

import com.serenity.vpn.core.model.NetworkKind

/**
 * Resolves optimal TUN MTU based on active network type (`P1-03`).
 * On cellular networks (LTE/5G), lowering MTU to 1360 avoids packet fragmentation and drops.
 */
object AutoMtuPolicy {
    const val MIN_MTU = 1280
    const val MAX_MTU = 1500
    const val CELLULAR_MTU = 1360

    fun resolveEffectiveMtu(
        baseMtu: Int,
        networkKind: NetworkKind,
        autoCellularMtuEnabled: Boolean,
    ): Int {
        val clampedBase = baseMtu.coerceIn(MIN_MTU, MAX_MTU)
        if (!autoCellularMtuEnabled) return clampedBase
        return when (networkKind) {
            NetworkKind.CELLULAR -> minOf(clampedBase, CELLULAR_MTU)
            NetworkKind.WIFI, NetworkKind.OTHER, NetworkKind.CAPTIVE_PORTAL -> clampedBase
        }
    }

    fun shouldRestartTunnel(
        previousNetwork: NetworkKind,
        newNetwork: NetworkKind,
        baseMtu: Int,
        autoCellularMtuEnabled: Boolean,
    ): Boolean {
        if (!autoCellularMtuEnabled) return false
        val prevMtu = resolveEffectiveMtu(baseMtu, previousNetwork, autoCellularMtuEnabled = true)
        val nextMtu = resolveEffectiveMtu(baseMtu, newNetwork, autoCellularMtuEnabled = true)
        return prevMtu != nextMtu
    }
}
