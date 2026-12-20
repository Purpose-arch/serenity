package com.serenity.vpn.vpn

import android.net.VpnService

/**
 * Dynamically detects `io.nekohasekai.libbox.Libbox` when `libbox.aar` is placed in `app/libs/`.
 * Keeps debug/CI builds compiling cleanly even before the native AAR is bundled.
 */
object LibboxBridgeLoader {
    @Volatile
    private var cachedLibboxPresent: Boolean? = null

    fun isLibboxPresent(): Boolean {
        cachedLibboxPresent?.let { return it }
        // Use initialize = false so the UI process never runs Libbox's static initializer
        // (which loads libbox.so ~104ms and consumes native heap) on cold start.
        val present = runCatching {
            Class.forName(
                "io.nekohasekai.libbox.Libbox",
                false,
                LibboxBridgeLoader::class.java.classLoader,
            )
            true
        }.getOrDefault(false)
        cachedLibboxPresent = present
        return present
    }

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
