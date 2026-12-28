package com.serenity.vpn

import android.app.Application
import android.content.Context
import android.os.Build
import com.serenity.vpn.data.AndroidKeystoreCipher
import com.serenity.vpn.data.SerenityStore
import com.serenity.vpn.ui.state.SerenityStateHolder
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Hard process isolation:
 * - `:bg` initializes ONLY lightweight VPN/libbox prerequisites.
 * - Main process owns Compose UI, the single [SerenityStore], and [SerenityStateHolder]
 *   so Activity recreations (rotation, theme/language changes) never duplicate disk writers
 *   or lose in-flight ping/UI state.
 */
class SerenityApp : Application() {
    val appScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }

    val store: SerenityStore by lazy {
        check(!isBackgroundProcess) { "SerenityStore must only be created in the main UI process" }
        SerenityStore(filesDir, cipher = AndroidKeystoreCipher)
    }

    val stateHolder: SerenityStateHolder by lazy {
        check(!isBackgroundProcess) { "SerenityStateHolder must only be created in the main UI process" }
        SerenityStateHolder(
            context = applicationContext,
            scope = appScope,
            store = store,
        )
    }

    private val autoConnectChecked = AtomicBoolean(false)

    fun tryClaimAutoConnect(): Boolean = autoConnectChecked.compareAndSet(false, true)

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        val processName = currentProcessName()
        isBackgroundProcess = processName.endsWith(":bg")
        // Must run before ContentProvider.onCreate() so ShizukuProvider receives the right mode.
        runCatching {
            rikka.shizuku.ShizukuProvider.enableMultiProcessSupport(!isBackgroundProcess)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (isBackgroundProcess) {
            initBackgroundProcess()
        } else {
            initUiProcess()
        }
    }

    private fun initBackgroundProcess() {
        // Lightweight :bg process init only.
    }

    private fun initUiProcess() {
        // Main UI process initialization only (store/stateHolder are lazy singletons).
    }

    private fun currentProcessName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return getProcessName()
        }
        return runCatching {
            File("/proc/self/cmdline").readText(Charsets.UTF_8).substringBefore('\u0000').trim()
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: packageName
    }

    companion object {
        @Volatile
        var isBackgroundProcess: Boolean = false
            private set
    }
}
