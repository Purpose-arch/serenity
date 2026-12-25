package com.serenity.vpn.vpn

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Detects abnormal OS/OEM terminations of the `:bg` VPN process (e.g. Xiaomi HyperOS,
 * Samsung OneUI, LMK) so Serenity can surface a calm, actionable battery-settings banner.
 */
object OemKillDiagnostics {
    private const val PREFS_NAME = "serenity_diag"
    private const val KEY_DISMISSED_EXIT_TS = "dismissed_bg_exit_ts"
    private const val BG_PROCESS_SUFFIX = ":bg"
    private const val MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L

    data class BgExitEvent(
        val timestampMs: Long,
        val reason: Int,
        val description: String,
    )

    /**
     * Pure helper to classify whether a historical process exit represents an abnormal
     * termination of the `:bg` VPN process that merits a user-facing battery-limit notice.
     */
    fun isAbnormalBackgroundExit(
        reason: Int,
        processName: String,
        packageName: String,
    ): Boolean {
        val bgProcess = "$packageName$BG_PROCESS_SUFFIX"
        if (processName != bgProcess) return false
        return when (reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
            ApplicationExitInfo.REASON_SIGNALED,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_OTHER,
            -> true
            else -> false
        }
    }

    /**
     * Returns the latest un-dismissed abnormal `:bg` exit within the past 7 days, or `null`.
     */
    fun findRecentAbnormalExit(context: Context, nowMs: Long = System.currentTimeMillis()): BgExitEvent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val am = context.getSystemService(ActivityManager::class.java) ?: return null
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dismissedTs = prefs.getLong(KEY_DISMISSED_EXIT_TS, 0L)
        val pkg = context.packageName
        val reasons = runCatching {
            am.getHistoricalProcessExitReasons(pkg, 0, 10)
        }.getOrNull() ?: return null

        val match = reasons
            .asSequence()
            .filter { info ->
                info.timestamp > dismissedTs &&
                    nowMs - info.timestamp <= MAX_AGE_MS &&
                    isAbnormalBackgroundExit(info.reason, info.processName.orEmpty(), pkg)
            }
            .maxByOrNull { it.timestamp } ?: return null

        return BgExitEvent(
            timestampMs = match.timestamp,
            reason = match.reason,
            description = match.description.orEmpty(),
        )
    }

    fun dismissExit(context: Context, timestampMs: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_DISMISSED_EXIT_TS, timestampMs)
            .apply()
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(directIntent) }
            .recoverCatching { context.startActivity(listIntent) }
            .recoverCatching { context.startActivity(detailsIntent) }
    }
}
