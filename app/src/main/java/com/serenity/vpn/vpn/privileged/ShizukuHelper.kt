package com.serenity.vpn.vpn.privileged

import android.content.Context
import android.content.pm.PackageManager
import com.serenity.vpn.core.util.runCatchingNonCancelable
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    READY,
}

data class SystemPrivacyDiag(
    val privateDnsMode: String = "unknown",
    val lockdownVpn: String = "unknown",
)

/**
 * Shizuku (`shell`/ADB privilege) helper using the official `dev.rikka.shizuku:api`
 * and `ShizukuProvider`. Automatically applies background stability protection
 * (Doze whitelist + `RUN_IN_BACKGROUND` / `RUN_ANY_IN_BACKGROUND`) when Shizuku is ready,
 * while keeping `private_dns` / `lockdown_vpn` diagnostics strictly opt-in.
 */
object ShizukuHelper {
    const val SHIZUKU_PERMISSION = "moe.shizuku.manager.permission.API_V23"
    private const val SHIZUKU_LEGACY_PACKAGE = "moe.shizuku.privileged.api"
    private const val ACTION_REQUEST_BINDER = "rikka.shizuku.intent.action.REQUEST_BINDER"
    private const val ACTION_REQUEST_PERMISSION = "moe.shizuku.privileged.api.intent.action.REQUEST_PERMISSION"
    const val APP_PACKAGE = "com.serenity.vpn"
    const val REQUEST_CODE_PERMISSION = 1042
    private const val PREFS_NAME = "serenity_diag"
    private const val KEY_STABILITY_APPLIED_TS = "shizuku_stability_applied_ts"
    private const val STABILITY_REFRESH_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val COMMAND_TIMEOUT_SECONDS = 15L
    private const val MAX_OUTPUT_BYTES = 64 * 1024
    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z0-9._]+$")
    private val stabilityApplying = AtomicBoolean(false)

    @Volatile
    private var cachedNewProcessMethod: Method? = null

    private fun resolveNewProcessMethod(): Method {
        cachedNewProcessMethod?.let { return it }
        return synchronized(this) {
            cachedNewProcessMethod ?: Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            ).apply { isAccessible = true }.also { cachedNewProcessMethod = it }
        }
    }

    private fun requireValidPackage(pkg: String): String {
        val clean = pkg.trim()
        require(PACKAGE_NAME_REGEX.matches(clean)) { "invalid package name: $clean" }
        return clean
    }

    fun batteryWhitelistCommand(pkg: String = APP_PACKAGE): String =
        "cmd deviceidle whitelist +${requireValidPackage(pkg)}"

    fun backgroundAppOpsCommand(pkg: String = APP_PACKAGE): String =
        "cmd appops set ${requireValidPackage(pkg)} RUN_IN_BACKGROUND allow"

    fun anyBackgroundAppOpsCommand(pkg: String = APP_PACKAGE): String =
        "cmd appops set ${requireValidPackage(pkg)} RUN_ANY_IN_BACKGROUND allow"

    fun privateDnsQueryCommand(): String =
        "settings get global private_dns_mode"

    fun lockdownVpnQueryCommand(): String =
        "settings get secure always_on_vpn_lockdown"

    fun isStabilityAppliedRecently(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val lastApplied = prefs.getLong(KEY_STABILITY_APPLIED_TS, 0L)
        return lastApplied > 0L && nowMs >= lastApplied && (nowMs - lastApplied) < STABILITY_REFRESH_INTERVAL_MS
    }

    private fun markStabilityApplied(context: Context, nowMs: Long = System.currentTimeMillis()) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_STABILITY_APPLIED_TS, nowMs)
            .apply()
    }

    /**
     * Dynamically discovers installed Shizuku-compatible manager packages via standard
     * protocol contracts (`REQUEST_BINDER`, `REQUEST_PERMISSION`, `API_V23` permission owner,
     * and the legacy package fallback) without hardcoding any fork package names.
     */
    fun findInstalledManagerPackages(context: Context): List<String> {
        val pm = context.packageManager
        val found = linkedSetOf<String>()

        runCatching {
            pm.queryBroadcastReceivers(android.content.Intent(ACTION_REQUEST_BINDER), 0)
                .mapNotNull { it.activityInfo?.packageName?.takeIf(String::isNotBlank) }
                .forEach(found::add)
        }
        runCatching {
            pm.queryIntentActivities(android.content.Intent(ACTION_REQUEST_PERMISSION), 0)
                .mapNotNull { it.activityInfo?.packageName?.takeIf(String::isNotBlank) }
                .forEach(found::add)
        }
        runCatching {
            pm.getPermissionInfo(SHIZUKU_PERMISSION, 0).packageName
                ?.takeIf(String::isNotBlank)
                ?.let(found::add)
        }
        runCatching {
            pm.getPackageInfo(SHIZUKU_LEGACY_PACKAGE, 0)
            found.add(SHIZUKU_LEGACY_PACKAGE)
        }

        return found.toList()
    }

    fun findInstalledManagerPackage(context: Context): String? {
        val pm = context.packageManager
        val candidates = findInstalledManagerPackages(context)
        return candidates.firstOrNull { pkg ->
            runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        } ?: candidates.firstOrNull()
    }

    fun checkStatus(context: Context): ShizukuStatus {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            return if (findInstalledManagerPackages(context).isNotEmpty()) {
                ShizukuStatus.NOT_RUNNING
            } else {
                ShizukuStatus.NOT_INSTALLED
            }
        }

        val isPreV11 = runCatching { Shizuku.isPreV11() }.getOrDefault(false)
        if (isPreV11) return ShizukuStatus.NOT_RUNNING

        val perm = runCatching { Shizuku.checkSelfPermission() }
            .getOrDefault(PackageManager.PERMISSION_DENIED)
        return if (perm == PackageManager.PERMISSION_GRANTED) {
            ShizukuStatus.READY
        } else {
            ShizukuStatus.PERMISSION_REQUIRED
        }
    }

    fun requestPermission(requestCode: Int = REQUEST_CODE_PERMISSION): Boolean = runCatching {
        if (!Shizuku.pingBinder() || Shizuku.isPreV11()) return@runCatching false
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return@runCatching true
        Shizuku.requestPermission(requestCode)
        true
    }.getOrDefault(false)

    fun openShizukuApp(context: Context): Boolean = runCatching {
        val pm = context.packageManager
        val launch = findInstalledManagerPackages(context).firstNotNullOfOrNull { pkg ->
            runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
        } ?: return@runCatching false
        launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        true
    }.getOrDefault(false)

    fun registerListeners(
        onBinderChanged: () -> Unit,
        onPermissionResult: (Int, Int) -> Unit,
    ): () -> Unit {
        val binderReceivedListener = Shizuku.OnBinderReceivedListener { onBinderChanged() }
        val binderDeadListener = Shizuku.OnBinderDeadListener { onBinderChanged() }
        val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            onPermissionResult(requestCode, grantResult)
        }
        var receivedAdded = false
        var deadAdded = false
        var permAdded = false
        val unregister: () -> Unit = {
            if (receivedAdded) {
                runCatching { Shizuku.removeBinderReceivedListener(binderReceivedListener) }
                receivedAdded = false
            }
            if (deadAdded) {
                runCatching { Shizuku.removeBinderDeadListener(binderDeadListener) }
                deadAdded = false
            }
            if (permAdded) {
                runCatching { Shizuku.removeRequestPermissionResultListener(permissionListener) }
                permAdded = false
            }
        }
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            receivedAdded = true
            Shizuku.addBinderDeadListener(binderDeadListener)
            deadAdded = true
            Shizuku.addRequestPermissionResultListener(permissionListener)
            permAdded = true
        }.onFailure { unregister() }
        return unregister
    }

    suspend fun runShellCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        runCatchingNonCancelable {
            if (!Shizuku.pingBinder()) error("shizuku binder is not running")
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                error("shizuku permission denied")
            }
            val newProcess = resolveNewProcessMethod()
            val process = try {
                newProcess.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            } catch (e: InvocationTargetException) {
                throw e.targetException ?: e
            }
            runCatching { process.outputStream.close() }
            try {
                val outRef = AtomicReference("")
                val errRef = AtomicReference("")
                val outThread = Thread {
                    runCatching { outRef.set(readBounded(process.inputStream).trim()) }
                }.apply {
                    isDaemon = true
                    start()
                }
                val errThread = Thread {
                    runCatching { errRef.set(readBounded(process.errorStream).trim()) }
                }.apply {
                    isDaemon = true
                    start()
                }
                val exitRef = AtomicReference<Int?>(null)
                val waitThread = Thread {
                    runCatching { exitRef.set(process.waitFor()) }
                }.apply {
                    isDaemon = true
                    start()
                }
                waitThread.join(TimeUnit.SECONDS.toMillis(COMMAND_TIMEOUT_SECONDS))
                val exit = exitRef.get()
                if (exit == null) {
                    runCatching { process.destroyForcibly() }
                    waitThread.join(1_000L)
                    outThread.join(1_000L)
                    errThread.join(1_000L)
                    error("shizuku command timed out after ${COMMAND_TIMEOUT_SECONDS}s")
                }
                outThread.join(2_000L)
                errThread.join(2_000L)
                if (exit != 0) error(errRef.get().ifBlank { "shizuku exited with $exit" })
                outRef.get().trim()
            } finally {
                runCatching {
                    if (process.isAlive) {
                        process.destroyForcibly()
                    } else {
                        process.destroy()
                    }
                }
            }
        }
    }

    internal fun readBounded(stream: InputStream, maxBytes: Int = MAX_OUTPUT_BYTES): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        stream.use { s ->
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                val remaining = maxBytes - total
                if (remaining > 0) {
                    val toWrite = minOf(n, remaining)
                    out.write(buf, 0, toWrite)
                    total += toWrite
                }
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    suspend fun applyBackgroundProtection(pkg: String = APP_PACKAGE): Result<Unit> =
        runCatchingNonCancelable {
            runShellCommand(batteryWhitelistCommand(pkg)).getOrThrow()
            runShellCommand(backgroundAppOpsCommand(pkg)).getOrThrow()
            // Best-effort for Android 9+ / HyperOS / OneUI; older builds may not recognize this op.
            runCatching { runShellCommand(anyBackgroundAppOpsCommand(pkg)).getOrThrow() }
        }

    /**
     * Automatically applies background stability protection once Shizuku is ready,
     * throttled to once every 24h unless [force] is true. Never runs extra diagnostics.
     * Returns `true` when commands were actually executed and succeeded.
     */
    suspend fun applyStabilityIfNeeded(
        context: Context,
        force: Boolean = false,
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (checkStatus(context) != ShizukuStatus.READY) return@withContext Result.success(false)
        if (!force && isStabilityAppliedRecently(context)) return@withContext Result.success(false)
        if (!stabilityApplying.compareAndSet(false, true)) return@withContext Result.success(false)
        try {
            val res = applyBackgroundProtection(context.packageName)
            if (res.isSuccess) {
                markStabilityApplied(context)
                Result.success(true)
            } else {
                Result.failure(res.exceptionOrNull() ?: IllegalStateException("shizuku protection failed"))
            }
        } finally {
            stabilityApplying.set(false)
        }
    }

    suspend fun querySystemDiag(): Result<SystemPrivacyDiag> =
        runCatchingNonCancelable {
            val rawDns = runShellCommand(privateDnsQueryCommand()).getOrDefault("unknown").trim()
            val dns = if (rawDns.isEmpty() || rawDns.equals("null", ignoreCase = true)) "off" else rawDns
            val rawLock = runShellCommand(lockdownVpnQueryCommand()).getOrDefault("unknown").trim()
            val lock = if (rawLock.isEmpty() || rawLock.equals("null", ignoreCase = true)) "0" else rawLock
            SystemPrivacyDiag(privateDnsMode = dns, lockdownVpn = lock)
        }
}
