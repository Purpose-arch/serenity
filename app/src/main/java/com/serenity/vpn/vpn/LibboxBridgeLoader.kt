package com.serenity.vpn.vpn

import android.net.VpnService

/**
 * Dynamically detects `io.nekohasekai.libbox.Libbox` when `libbox.aar` is placed in `app/libs/`.
 * Keeps debug/CI builds compiling cleanly even before the native AAR is bundled.
 */
object LibboxBridgeLoader {
    fun isLibboxPresent(): Boolean = runCatching {
        Class.forName("io.nekohasekai.libbox.Libbox")
        true
    }.getOrDefault(false)

    fun createDefaultBridge(): VpnCoreBridge = if (isLibboxPresent()) {
        LibboxAvailabilityBridge()
    } else {
        StubVpnCoreBridge()
    }

    fun createServiceBridge(
        vpnService: VpnService,
        bypassPackagesProvider: () -> List<String> = { emptyList() },
        onOutboundStatusUpdated: (selectedTag: String?, delaysByTag: Map<String, Int>) -> Unit = { _, _ -> },
    ): VpnCoreBridge = if (isLibboxPresent()) {
        LibboxVpnCoreBridge(vpnService, bypassPackagesProvider, onOutboundStatusUpdated)
    } else {
        StubVpnCoreBridge()
    }
}
