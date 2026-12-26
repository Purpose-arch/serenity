package com.serenity.vpn.vpn.plugin

import java.util.Locale

/**
 * External plugin-core descriptors following the strict single-active-core `PluginContract` (`P2-02`).
 * Each backend stays unavailable until its matching external plugin package or binary is installed.
 */
object ExternalPluginCatalog {
    val amneziaWg31 = CorePluginDescriptor(
        id = "plugin-amneziawg-3.1",
        displayName = "amneziawg 3.1",
        supportedProtocols = setOf("awg", "amneziawg"),
        isBuiltIn = false,
    )

    val naiveProxy = CorePluginDescriptor(
        id = "plugin-naiveproxy",
        displayName = "naiveproxy",
        supportedProtocols = setOf("naive", "naiveproxy"),
        isBuiltIn = false,
    )

    val mieru = CorePluginDescriptor(
        id = "plugin-mieru",
        displayName = "mieru",
        supportedProtocols = setOf("mieru"),
        isBuiltIn = false,
    )

    val finalMask = CorePluginDescriptor(
        id = "plugin-finalmask",
        displayName = "finalmask",
        supportedProtocols = setOf("finalmask"),
        isBuiltIn = false,
    )

    val all: List<CorePluginDescriptor> = listOf(
        amneziaWg31,
        naiveProxy,
        mieru,
        finalMask,
    )

    fun findByProtocol(protocol: String): CorePluginDescriptor? {
        val normalized = protocol.trim().lowercase(Locale.ROOT)
        return all.firstOrNull { normalized in it.supportedProtocols }
    }
}

class ExternalPluginBackend(
    override val descriptor: CorePluginDescriptor,
    private val availabilityCheck: () -> Boolean,
    private val starter: (String) -> Result<Unit>,
    private val stopper: () -> Result<Unit>,
) : VpnCoreBackend {
    override val isAvailable: Boolean
        get() = runCatching { availabilityCheck() }.getOrDefault(false)

    override fun start(configJson: String): Result<Unit> {
        if (!isAvailable) {
            return Result.failure(IllegalStateException("plugin not installed: ${descriptor.displayName}"))
        }
        return starter(configJson)
    }

    override fun stop(): Result<Unit> = stopper()
}
