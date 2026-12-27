package com.serenity.vpn.vpn.plugin

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

enum class PluginInstallSource {
    NONE,
    BUNDLED_NATIVE,
    EXTERNAL_PROVIDER,
    COMPANION_APP,
}

data class ResolvedPlugin(
    val descriptor: CorePluginDescriptor,
    val source: PluginInstallSource,
    val version: String? = null,
    val packageName: String? = null,
    val executablePath: String? = null,
    val providerUri: Uri? = null,
) {
    val isInstalled: Boolean get() = source != PluginInstallSource.NONE
    val isExecutableReady: Boolean get() = !executablePath.isNullOrBlank() || providerUri != null
}

/**
 * Resolves installed external plugin cores using three strategies:
 * 1. Bundled/extracted native library inside `nativeLibraryDir` or APK splits.
 * 2. SagerNet/Exclave/NekoBox `ACTION_NATIVE_PLUGIN` content provider contract.
 * 3. Installed companion APK matching [CorePluginDescriptor.packageCandidates].
 */
object ExternalPluginResolver {
    const val ACTION_NATIVE_PLUGIN = "io.nekohasekai.sagernet.plugin.ACTION_NATIVE_PLUGIN"
    const val METADATA_KEY_ID = "io.nekohasekai.sagernet.plugin.id"
    const val METADATA_KEY_EXECUTABLE_PATH = "io.nekohasekai.sagernet.plugin.executable_path"

    fun resolve(context: Context, descriptor: CorePluginDescriptor): ResolvedPlugin {
        val bundledPath = findBundledNativeLib(context, descriptor.nativeLibName)
        if (bundledPath != null) {
            return ResolvedPlugin(
                descriptor = descriptor,
                source = PluginInstallSource.BUNDLED_NATIVE,
                executablePath = bundledPath,
            )
        }
        val providerMatch = findViaNativePluginProvider(context, descriptor)
        if (providerMatch != null) return providerMatch

        val companion = findCompanionPackage(context, descriptor)
        if (companion != null) {
            return ResolvedPlugin(
                descriptor = descriptor,
                source = PluginInstallSource.COMPANION_APP,
                version = companion.second,
                packageName = companion.first,
            )
        }
        return ResolvedPlugin(descriptor = descriptor, source = PluginInstallSource.NONE)
    }

    fun resolveAll(context: Context): Map<String, ResolvedPlugin> =
        ExternalPluginCatalog.all.associate { it.id to resolve(context, it) }

    /** Opens the installed companion plugin app, or its official releases page if missing. */
    fun openPluginSource(context: Context, descriptor: CorePluginDescriptor): Boolean {
        val resolved = resolve(context, descriptor)
        val pkg = resolved.packageName
        if (resolved.isInstalled && !pkg.isNullOrBlank()) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (launch != null && runCatching { context.startActivity(launch) }.isSuccess) {
                return true
            }
        }
        val url = descriptor.downloadUrl?.takeIf { it.startsWith("https://") } ?: return false
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
            true
        }.getOrDefault(false)
    }

    internal fun findBundledNativeLib(context: Context, libName: String?): String? {
        if (libName.isNullOrBlank()) return null
        val appInfo = context.applicationInfo ?: return null
        val nativeDir = appInfo.nativeLibraryDir
        if (!nativeDir.isNullOrBlank()) {
            val file = File(nativeDir, libName)
            if (file.isFile) return file.absolutePath
        }
        return if (hasNativeLibInApks(appInfo.sourceDir, appInfo.splitSourceDirs, libName)) {
            nativeDir?.let { File(it, libName).absolutePath } ?: libName
        } else {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun findViaNativePluginProvider(
        context: Context,
        descriptor: CorePluginDescriptor,
    ): ResolvedPlugin? {
        val pm = context.packageManager ?: return null
        val intent = Intent(ACTION_NATIVE_PLUGIN)
        val providers = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentContentProviders(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
                )
            } else {
                pm.queryIntentContentProviders(intent, PackageManager.GET_META_DATA)
            }
        }.getOrDefault(emptyList())

        val normalizedIds = descriptor.providerIds.map { it.lowercase(Locale.ROOT) }.toSet()
        for (info in providers) {
            val providerInfo = info.providerInfo ?: continue
            val pkg = providerInfo.packageName ?: continue
            val meta = providerInfo.metaData
            val pluginId = meta?.getString(METADATA_KEY_ID)?.trim()?.lowercase(Locale.ROOT)
            val idMatches = pluginId != null && pluginId in normalizedIds
            val pkgMatches = pkg in descriptor.packageCandidates
            if (!idMatches && !pkgMatches) continue

            val relExec = meta?.getString(METADATA_KEY_EXECUTABLE_PATH)?.trim().orEmpty()
            val execPath = resolveProviderExecutablePath(
                nativeLibraryDir = providerInfo.applicationInfo?.nativeLibraryDir,
                relOrAbsPath = relExec,
                fallbackLibName = descriptor.nativeLibName,
            )
            val version = runCatching {
                pm.getPackageInfo(pkg, 0).versionName.orEmpty().ifBlank { "installed" }
            }.getOrNull()
            val authority = providerInfo.authority?.takeIf { it.isNotBlank() }
            val uri = authority?.let { Uri.parse("content://$it") }
            return ResolvedPlugin(
                descriptor = descriptor,
                source = PluginInstallSource.EXTERNAL_PROVIDER,
                version = version,
                packageName = pkg,
                executablePath = execPath,
                providerUri = uri,
            )
        }
        return null
    }

    internal fun resolveProviderExecutablePath(
        nativeLibraryDir: String?,
        relOrAbsPath: String,
        fallbackLibName: String?,
    ): String? {
        if (relOrAbsPath.startsWith("/")) {
            val f = File(relOrAbsPath)
            if (f.isFile) return f.absolutePath
        }
        if (!nativeLibraryDir.isNullOrBlank()) {
            if (relOrAbsPath.isNotBlank()) {
                val candidate = File(nativeLibraryDir, relOrAbsPath)
                if (candidate.isFile) return candidate.absolutePath
            }
            if (!fallbackLibName.isNullOrBlank()) {
                val fallback = File(nativeLibraryDir, fallbackLibName)
                if (fallback.isFile) return fallback.absolutePath
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun findCompanionPackage(
        context: Context,
        descriptor: CorePluginDescriptor,
    ): Pair<String, String>? {
        val pm = context.packageManager ?: return null
        for (pkg in descriptor.packageCandidates) {
            val ver = runCatching {
                pm.getPackageInfo(pkg, 0).versionName.orEmpty().ifBlank { "installed" }
            }.getOrNull()
            if (ver != null) return pkg to ver
        }
        return null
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
}
