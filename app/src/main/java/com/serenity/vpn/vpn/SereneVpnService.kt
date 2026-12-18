package com.serenity.vpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.util.Log
import com.serenity.vpn.R

/**
 * Phase 1 skeleton for `:bg` VpnService (`specialUse`).
 * Calls `startForeground()` as the very first operation in `onStartCommand()`.
 */
class SereneVpnService : VpnService() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground()
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onRevoke() {
        Log.i(TAG, "SVC_REVOKED")
        stopSelf()
        super.onRevoke()
    }

    private fun ensureForeground() {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                manager.getNotificationChannel(CHANNEL_ID) == null
            ) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.vpn_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
            val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.status_connecting))
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setOngoing(true)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            Log.i(TAG, "SVC_FOREGROUND_OK")
        } catch (t: Throwable) {
            Log.e(TAG, "SVC_FOREGROUND_FAIL: ${t.javaClass.simpleName}", t)
        }
    }

    companion object {
        private const val TAG = "SereneVpnService"
        private const val CHANNEL_ID = "serenity_vpn_status"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.serenity.vpn.action.STOP"
    }
}
