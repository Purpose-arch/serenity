package com.serenity.vpn.vpn.privileged

import android.content.Context
import android.content.pm.PackageManager
import com.serenity.vpn.core.util.runCatchingNonCancelable
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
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
 * and `ShizukuProvider`. Exposes safe one-tap commands for Doze whitelist, background
 * `appops`, and `private_dns` / `lockdown_vpn` diagnostics.
 */
object ShizukuHelper {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val APP_PACKAGE = "com.serenity.vpn"
    const val REQUEST_CODE_PERMISSION = 1042
    private const val COMMAND_TIMEOUT_SECONDS = 15L
    private const val MAX_OUTPUT_BYTES = 64 * 1024
    private val PACKAGE_NAME_REGEX = Regex("^[a-zA-Z0-9._]+$")

    private fun requireValidPackage(pkg: String): String {
        val clean = pkg.trim()
        require(PACKAGE_NAME_REGEX.matches(clean)) { "invalid package name: $clean" }
        return clean
    }

    fun batteryWhitelistCommand(pkg: String = APP_PACKAGE): String =
        "cmd deviceidle whitelist +${requireValidPackage(pkg)}"

    fun backgroundAppOpsCommand(pkg: String = APP_PACKAGE): String =
        "cmd appops set ${requireValidPackage(pkg)} RUN_IN_BACKGROUND allow"

    fun privateDnsQueryCommand(): String =
        "settings get global private_dns_mode"

    fun lockdownVpnQueryCommand(): String =
        "settings get secure always_on_vpn_lockdown"

    fun checkStatus(context: Context): ShizukuStatus {
        val installed = runCatching {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            return if (installed) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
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
        if (Shizuku.shouldShowRequestPermissionRationale()) return@runCatching false
        Shizuku.requestPermission(requestCode)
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
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        }
        return {
            runCatching {
                Shizuku.removeBinderReceivedListener(binderReceivedListener)
                Shizuku.removeBinderDeadListener(binderDeadListener)
                Shizuku.removeRequestPermissionResultListener(permissionListener)
            }
        }
    }

    suspend fun runShellCommand(command: String): Result<String> = withContext(Dispatchers.IO) {
        runCatchingNonCancelable {
            if (!Shizuku.pingBinder()) error("shizuku binder is not running")
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                error("shizuku permission denied")
            }
            val newProcess = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java,
            ).apply { isAccessible = true }
            val process = newProcess.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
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
                val finished = process.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    error("shizuku command timed out after ${COMMAND_TIMEOUT_SECONDS}s")
                }
                outThread.join(2_000L)
                errThread.join(2_000L)
                val exit = process.exitValue()
                if (exit != 0) error(errRef.get().ifBlank { "shizuku exited with $exit" })
                outRef.get().trim()
            } finally {
                process.destroy()
            }
        }
    }

    private fun readBounded(stream: InputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        stream.use { s ->
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                val remaining = MAX_OUTPUT_BYTES - total
                if (remaining <= 0) break
                val toWrite = minOf(n, remaining)
                out.write(buf, 0, toWrite)
                total += toWrite
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    suspend fun applyBackgroundProtection(pkg: String = APP_PACKAGE): Result<Unit> =
        runCatchingNonCancelable {
            runShellCommand(batteryWhitelistCommand(pkg)).getOrThrow()
            runShellCommand(backgroundAppOpsCommand(pkg)).getOrThrow()
        }

    suspend fun querySystemDiag(): Result<SystemPrivacyDiag> =
        runCatchingNonCancelable {
            val dns = runShellCommand(privateDnsQueryCommand()).getOrDefault("unknown").ifBlank { "off" }
            val lock = runShellCommand(lockdownVpnQueryCommand()).getOrDefault("unknown").ifBlank { "0" }
            SystemPrivacyDiag(privateDnsMode = dns, lockdownVpn = lock)
        }
}
