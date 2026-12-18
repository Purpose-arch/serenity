package com.serenity.vpn

import android.app.Application
import android.os.Build

/**
 * Hard process isolation:
 * - `:bg` initializes ONLY lightweight VPN/libbox prerequisites.
 * - Main process owns Compose UI, caches, Room, DataStore, WorkManager, and Glance.
 */
class SerenityApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val processName = currentProcessName()
        isBackgroundProcess = processName.endsWith(":bg")
        if (isBackgroundProcess) {
            initBackgroundProcess()
        } else {
            initUiProcess()
        }
    }

    private fun initBackgroundProcess() {
        // Phase 2 attaches libbox GOMEMLIMIT=96MiB and minimal config reader here.
    }

    private fun initUiProcess() {
        // Main UI process initialization only.
    }

    private fun currentProcessName(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            packageName
        }
    }

    companion object {
        @Volatile
        var isBackgroundProcess: Boolean = false
            private set
    }
}
