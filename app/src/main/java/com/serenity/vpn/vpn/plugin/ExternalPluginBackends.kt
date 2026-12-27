package com.serenity.vpn.vpn.plugin

import android.content.Context
import android.os.Build
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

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
        packageCandidates = setOf("com.serenity.vpn.plugin.amneziawg"),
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
    )

    val finalMask = CorePluginDescriptor(
        id = "plugin-finalmask",
        displayName = "finalmask",
        supportedProtocols = setOf("finalmask"),
        isBuiltIn = false,
        nativeLibName = "libfinalmask.so",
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

    /**
     * Checks whether [descriptor]'s native library is bundled in `nativeLibraryDir`
     * or inside the APK splits (for `extractNativeLibs=false`), or any candidate
     * Android plugin package is installed.
     */
    fun isInstalled(context: Context, descriptor: CorePluginDescriptor): Boolean {
        val libName = descriptor.nativeLibName
        if (!libName.isNullOrBlank()) {
            val appInfo = context.applicationInfo
            val nativeDir = appInfo?.nativeLibraryDir
            if (!nativeDir.isNullOrBlank() && File(nativeDir, libName).isFile) {
                return true
            }
            if (appInfo != null && hasNativeLibInApks(appInfo.sourceDir, appInfo.splitSourceDirs, libName)) {
                return true
            }
        }
        return findInstalledVersion(context, descriptor) != null
    }

    private fun hasNativeLibInApks(
        sourceDir: String?,
        splitDirs: Array<String>?,
        libName: String,
    ): Boolean {
        val apkPaths = buildList {
            if (!sourceDir.isNullOrBlank()) add(sourceDir)
            splitDirs?.forEach { if (!it.isNullOrBlank()) add(it) }
        }
        val abis = Build.SUPPORTED_ABIS.orEmpty()
        for (apk in apkPaths) {
            val file = File(apk)
            if (!file.isFile) continue
            val found = runCatching {
                ZipFile(file).use { zip ->
                    abis.any { abi -> zip.getEntry("lib/$abi/$libName") != null }
                }
            }.getOrDefault(false)
            if (found) return true
        }
        return false
    }

    /** Returns the installed companion plugin APK `versionName`, or `null` if not installed. */
    fun findInstalledVersion(context: Context, descriptor: CorePluginDescriptor): String? {
        val pm = context.packageManager
        for (pkg in descriptor.packageCandidates) {
            val ver = runCatching {
                pm.getPackageInfo(pkg, 0).versionName.orEmpty().ifBlank { "installed" }
            }.getOrNull()
            if (ver != null) return ver
        }
        return null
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
