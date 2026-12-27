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
    val nativeLibName: String? = null,
    val packageCandidates: Set<String> = emptySet(),
    val providerIds: Set<String> = emptySet(),
    val downloadUrl: String? = null,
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
    private val lock = Any()
    private val registered = LinkedHashMap<String, VpnCoreBackend>()
    private var activeId: String? = null

    init {
        backends.forEach { register(it) }
    }

    fun register(backend: VpnCoreBackend) {
        synchronized(lock) {
            val id = backend.descriptor.id
            if (activeId == id && registered[id] !== backend) {
                val previous = registered[id]
                previous?.stop()
                activeId = null
            }
            registered[id] = backend
        }
    }

    fun listAll(): List<CorePluginDescriptor> = synchronized(lock) {
        registered.values.map { it.descriptor }
    }

    fun activeBackend(): VpnCoreBackend? = synchronized(lock) {
        activeId?.let { registered[it] }
    }

    /**
     * Switches to [backendId], stopping any previously active backend first so only
     * a single proxy core runs at any time.
     */
    fun activate(backendId: String, configJson: String): Result<Unit> = synchronized(lock) {
        val next = registered[backendId]
            ?: return@synchronized Result.failure(IllegalArgumentException("unknown backend: $backendId"))
        if (!next.isAvailable) {
            return@synchronized Result.failure(IllegalStateException("backend unavailable: $backendId"))
        }
        val current = activeId?.let { registered[it] }
        if (current != null) {
            val stopRes = current.stop()
            if (stopRes.isFailure) {
                return@synchronized Result.failure(
                    stopRes.exceptionOrNull()
                        ?: IllegalStateException("failed to stop active backend: ${current.descriptor.id}"),
                )
            }
            activeId = null
        }
        next.start(configJson).onSuccess {
            activeId = backendId
        }
    }

    fun stopActive(): Result<Unit> = synchronized(lock) {
        val current = activeId?.let { registered[it] } ?: return@synchronized Result.success(Unit)
        val res = current.stop()
        if (res.isSuccess) {
            activeId = null
        }
        res
    }
}
