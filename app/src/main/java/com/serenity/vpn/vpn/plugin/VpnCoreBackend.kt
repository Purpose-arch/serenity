package com.serenity.vpn.vpn.plugin

/**
 * Plugin backend contract modeled after Exclave/shadowsocks-android (`P3-04`).
 * Strict invariant: only ONE core backend may be active at a time (zero double RAM overhead).
 */
data class CorePluginDescriptor(
    val id: String,
    val displayName: String,
    val supportedProtocols: Set<String>,
    val isBuiltIn: Boolean = false,
)

interface VpnCoreBackend {
    val descriptor: CorePluginDescriptor
    val isAvailable: Boolean
    fun start(configJson: String): Result<Unit>
    fun stop(): Result<Unit>
}

class CoreBackendRegistry(
    backends: List<VpnCoreBackend> = emptyList(),
) {
    private val registered = LinkedHashMap<String, VpnCoreBackend>()
    private var activeId: String? = null

    init {
        backends.forEach { register(it) }
    }

    fun register(backend: VpnCoreBackend) {
        registered[backend.descriptor.id] = backend
    }

    fun listAll(): List<CorePluginDescriptor> = registered.values.map { it.descriptor }

    fun activeBackend(): VpnCoreBackend? = activeId?.let { registered[it] }

    /**
     * Switches to [backendId], stopping any previously active backend first so only
     * a single proxy core runs at any time.
     */
    fun activate(backendId: String, configJson: String): Result<Unit> {
        val next = registered[backendId]
            ?: return Result.failure(IllegalArgumentException("unknown backend: $backendId"))
        if (!next.isAvailable) {
            return Result.failure(IllegalStateException("backend unavailable: $backendId"))
        }
        val current = activeBackend()
        if (current != null && current.descriptor.id != backendId) {
            current.stop()
            activeId = null
        }
        return next.start(configJson).onSuccess {
            activeId = backendId
        }
    }

    fun stopActive(): Result<Unit> {
        val current = activeBackend() ?: return Result.success(Unit)
        activeId = null
        return current.stop()
    }
}
