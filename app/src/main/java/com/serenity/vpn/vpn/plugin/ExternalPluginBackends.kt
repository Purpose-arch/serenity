package com.serenity.vpn.vpn.plugin

import android.content.Context
import java.io.File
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
        nativeLibName = "libamneziawg.so",
        packageCandidates = setOf(
            "com.serenity.vpn.plugin.amneziawg",
            "org.amnezia.awg",
        ),
        providerIds = setOf("amneziawg", "awg"),
        downloadUrl = "https://github.com/amnezia-vpn/amneziawg-android/releases",
    )

    val naiveProxy = CorePluginDescriptor(
        id = "plugin-naiveproxy",
        displayName = "naiveproxy",
        supportedProtocols = setOf("naive", "naiveproxy"),
        isBuiltIn = false,
        nativeLibName = "libnaive.so",
        packageCandidates = setOf(
            "com.serenity.vpn.plugin.naive",
            "moe.matsuri.plugin.naive",
            "io.nekohasekai.sfa.plugin.naive",
        ),
        providerIds = setOf("naive", "naiveproxy"),
        downloadUrl = "https://github.com/klzgrad/naiveproxy/releases",
    )

    val mieru = CorePluginDescriptor(
        id = "plugin-mieru",
        displayName = "mieru",
        supportedProtocols = setOf("mieru"),
        isBuiltIn = false,
        nativeLibName = "libmieru.so",
        packageCandidates = setOf(
            "com.serenity.vpn.plugin.mieru",
            "moe.matsuri.plugin.mieru",
            "io.nekohasekai.sfa.plugin.mieru",
        ),
        providerIds = setOf("mieru"),
        downloadUrl = "https://github.com/enfein/mieru/releases",
    )

    val finalMask = CorePluginDescriptor(
        id = "plugin-finalmask",
        displayName = "finalmask",
        supportedProtocols = setOf("finalmask"),
        isBuiltIn = false,
        nativeLibName = "libfinalmask.so",
        packageCandidates = setOf(
            "com.serenity.vpn.plugin.finalmask",
            "com.serenity.vpn.plugin.xray",
        ),
        providerIds = setOf("finalmask", "xray"),
        downloadUrl = "https://github.com/XTLS/Xray-core/releases",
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

    fun findByProviderId(providerId: String): CorePluginDescriptor? {
        val normalized = providerId.trim().lowercase(Locale.ROOT)
        return all.firstOrNull { normalized in it.providerIds }
    }

    /**
     * Checks whether [descriptor] is bundled as a native library, exposed via
     * `ACTION_NATIVE_PLUGIN` provider, or installed as a companion APK.
     */
    fun isInstalled(context: Context, descriptor: CorePluginDescriptor): Boolean =
        ExternalPluginResolver.resolve(context, descriptor).isInstalled

    /** Returns the installed companion plugin APK `versionName`, or `null` if not installed. */
    fun findInstalledVersion(context: Context, descriptor: CorePluginDescriptor): String? =
        ExternalPluginResolver.resolve(context, descriptor).version

    /** Creates a [CoreBackendRegistry] wired to real plugin resolvers and process runners. */
    fun createDefaultRegistry(context: Context, filesDir: File): CoreBackendRegistry {
        val appContext = context.applicationContext ?: context
        val workDir = File(filesDir, "plugins")
        val backends = buildList<VpnCoreBackend> {
            add(HevSocks5TunnelBridge())
            all.forEach { descriptor ->
                val runner = ExternalPluginProcessRunner(descriptor.id)
                add(
                    ExternalPluginBackend(
                        descriptor = descriptor,
                        availabilityCheck = {
                            ExternalPluginResolver.resolve(appContext, descriptor).isExecutableReady
                        },
                        starter = { configJson ->
                            val resolved = ExternalPluginResolver.resolve(appContext, descriptor)
                            val execPath = resolved.executablePath
                                ?: return@ExternalPluginBackend Result.failure(
                                    IllegalStateException("no executable resolved for ${descriptor.displayName}"),
                                )
                            runner.writeConfigAndStart(
                                executable = File(execPath),
                                workDir = workDir,
                                configJson = configJson,
                                argsBuilder = { cfg -> ExternalPluginProcessRunner.defaultArgs(descriptor.id, cfg) },
                            )
                        },
                        stopper = { runner.stopProcess() },
                    ),
                )
            }
        }
        return CoreBackendRegistry(backends)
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
