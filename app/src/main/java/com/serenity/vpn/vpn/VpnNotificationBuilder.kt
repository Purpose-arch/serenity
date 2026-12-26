package com.serenity.vpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.serenity.vpn.MainActivity
import com.serenity.vpn.R

/**
 * Builds foreground and error notifications for [SereneVpnService].
 */
internal object VpnNotificationBuilder {
    const val CHANNEL_ID = "serenity_vpn_status"
    const val NOTIFICATION_ID = 1001
    const val ERROR_NOTIFICATION_ID = 1002

    /**
     * When Android system Always-on VPN Lockdown is enabled, hiding the Stop action
     * prevents users from accidentally disconnecting and losing all network access.
     */
    fun shouldShowStopAction(isLockdownEnabled: Boolean): Boolean = !isLockdownEnabled

    fun ensureNotificationChannel(manager: NotificationManager, locCtx: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            locCtx.getString(R.string.vpn_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = locCtx.getString(R.string.vpn_channel_desc)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    fun showErrorNotification(context: Context, locCtx: Context, text: String) {
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            ensureNotificationChannel(manager, locCtx)
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setContentTitle(locCtx.getString(R.string.app_name))
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat_serenity)
                .setContentIntent(createOpenAppIntent(context))
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_ERROR)
                .build()
            manager.notify(ERROR_NOTIFICATION_ID, notification)
        }
    }

    fun buildForegroundNotification(
        context: Context,
        locCtx: Context,
        text: String,
        isConnected: Boolean,
        connectedSinceMs: Long,
        showStopAction: Boolean = true,
    ): Notification {
        val reconnectIntent = PendingIntent.getForegroundService(
            context,
            3,
            Intent(context, SereneVpnService::class.java).apply {
                action = SereneVpnService.ACTION_RECONNECT
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setContentTitle(locCtx.getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_serenity)
            .setContentIntent(createOpenAppIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                Notification.Action.Builder(
                    null,
                    locCtx.getString(R.string.action_reconnect),
                    reconnectIntent,
                ).build(),
            )

        if (showStopAction) {
            val stopIntent = PendingIntent.getForegroundService(
                context,
                2,
                Intent(context, SereneVpnService::class.java).apply {
                    action = SereneVpnService.ACTION_STOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(
                Notification.Action.Builder(
                    null,
                    locCtx.getString(R.string.action_disconnect),
                    stopIntent,
                ).build(),
            )
        }

        if (isConnected && connectedSinceMs > 0L) {
            builder.setWhen(connectedSinceMs).setUsesChronometer(true).setShowWhen(true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    private fun createOpenAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        1,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
