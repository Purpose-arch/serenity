package com.serenity.vpn.vpn

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Persistence and AlarmManager scheduling helpers that keep [SereneVpnService]
 * alive across aggressive OEM task killers, Doze, recents swipes, and reboots.
 */
object VpnKeepAlive {
    private const val LOG_TAG = "SerenityKeepAlive"
    private const val DESIRED_FILE = "vpn_desired_connected.flag"
    private const val WATCHDOG_REQ_CODE = 4091
    private const val RESTART_REQ_CODE = 4092
    private const val WATCHDOG_INTERVAL_MS = 15 * 60 * 1000L

    fun setDesiredConnected(context: Context, connected: Boolean) {
        runCatching {
            val file = File(context.filesDir, DESIRED_FILE)
            if (connected) {
                val tmp = File(context.filesDir, "$DESIRED_FILE.tmp")
                tmp.writeText("1", Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText("1", Charsets.UTF_8)
                    tmp.delete()
                }
            } else if (file.exists()) {
                file.delete()
            }
        }.onFailure {
            Log.w(LOG_TAG, "setDesiredConnected($connected) failed: ${it.message}")
        }
    }

    fun isDesiredConnected(context: Context): Boolean {
        return runCatching {
            File(context.filesDir, DESIRED_FILE).exists()
        }.getOrDefault(false)
    }

    fun scheduleWatchdog(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = watchdogPendingIntent(context)
        val triggerAt = SystemClock.elapsedRealtime() + WATCHDOG_INTERVAL_MS
        runCatching {
            alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
        }.onFailure {
            Log.w(LOG_TAG, "scheduleWatchdog failed: ${it.message}")
        }
    }

    fun cancelWatchdog(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { alarm.cancel(watchdogPendingIntent(context)) }
            .onFailure { Log.w(LOG_TAG, "cancelWatchdog failed: ${it.message}") }
        runCatching { alarm.cancel(restartPendingIntent(context)) }
            .onFailure { Log.w(LOG_TAG, "cancelQuickRestart failed: ${it.message}") }
    }

    fun cancelQuickRestart(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { alarm.cancel(restartPendingIntent(context)) }
            .onFailure { Log.w(LOG_TAG, "cancelQuickRestart failed: ${it.message}") }
    }

    fun scheduleQuickRestart(context: Context, delayMs: Long = 1_500L) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = restartPendingIntent(context)
        val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(500L)
        runCatching {
            alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
        }.onFailure {
            Log.w(LOG_TAG, "scheduleQuickRestart failed: ${it.message}")
        }
    }

    fun startServiceCompat(context: Context, action: String? = null): Boolean {
        val intent = Intent(context, SereneVpnService::class.java).apply {
            if (action != null) this.action = action
        }
        return try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (err: Exception) {
            val isBgBlocked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                err is android.app.ForegroundServiceStartNotAllowedException
            Log.w(
                LOG_TAG,
                if (isBgBlocked) {
                    "startForegroundService blocked by Android 12+ background restrictions"
                } else {
                    "startServiceCompat failed: ${err.javaClass.simpleName}: ${err.message}"
                },
            )
            false
        }
    }

    private fun restartPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, VpnWatchdogReceiver::class.java).apply {
            action = VpnWatchdogReceiver.ACTION_RESTART_NOW
        }
        return PendingIntent.getBroadcast(
            context,
            RESTART_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun watchdogPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, VpnWatchdogReceiver::class.java).apply {
            action = VpnWatchdogReceiver.ACTION_HEARTBEAT
        }
        return PendingIntent.getBroadcast(
            context,
            WATCHDOG_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
