package com.serenity.vpn.vpn

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.serenity.vpn.MainActivity
import com.serenity.vpn.R
import com.serenity.vpn.ui.i18n.localizedFor
import java.io.File

internal object SerenityWidgetUpdater {
    const val ACTION_TOGGLE = "com.serenity.vpn.widget.ACTION_TOGGLE"

    fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val smallIds = manager.getAppWidgetIds(ComponentName(context, SerenityWidgetSmall::class.java))
        if (smallIds.isNotEmpty()) updateWidgets(context, manager, smallIds, R.layout.widget_serenity_small, isWide = false)
        val wideIds = manager.getAppWidgetIds(ComponentName(context, SerenityWidgetWide::class.java))
        if (wideIds.isNotEmpty()) updateWidgets(context, manager, wideIds, R.layout.widget_serenity_wide, isWide = true)
    }

    fun handleToggle(context: Context) {
        if (!VpnConfigHelper.hasValidConfigOrNodes(context)) {
            val openApp = Intent(context, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching { context.startActivity(openApp) }
                .onFailure { android.util.Log.w("SerenityWidget", "openApp failed: ${it.message}") }
            return
        }
        val state = readPersistedState(context)
        val active = state == SereneVpnService.STATE_CONNECTED && SereneVpnService.isTunnelProcessAlive(context)
        if (active) {
            val stopIntent = Intent(context, SereneVpnService::class.java).apply { action = SereneVpnService.ACTION_STOP }
            runCatching { ContextCompat.startForegroundService(context, stopIntent) }
                .onFailure { android.util.Log.w("SerenityWidget", "ACTION_STOP failed: ${it.message}") }
            // Do not immediately re-read stale tile_state.txt before :bg processes ACTION_STOP;
            // SereneVpnService broadcasts STATE_DISCONNECTED and refreshes widgets once stopped.
            return
        } else {
            val permIntent = Intent(context, VpnPermissionActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching { context.startActivity(permIntent) }
                .onFailure { android.util.Log.w("SerenityWidget", "start VpnPermissionActivity failed: ${it.message}") }
        }
        updateAll(context)
    }

    fun updateWidgets(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray,
        layoutId: Int,
        isWide: Boolean,
    ) {
        val locCtx = context.localizedFor()
        val state = readPersistedState(context)
        val hasSubs = VpnConfigHelper.hasValidConfigOrNodes(context)
        val isActive = hasSubs && state == SereneVpnService.STATE_CONNECTED && SereneVpnService.isTunnelProcessAlive(context)
        val statusText = when {
            !hasSubs -> locCtx.getString(R.string.status_no_subs)
            isActive -> locCtx.getString(R.string.status_connected)
            else -> locCtx.getString(R.string.status_disconnected)
        }
        val toggleIntent = Intent(context, if (isWide) SerenityWidgetWide::class.java else SerenityWidgetSmall::class.java).apply {
            action = ACTION_TOGGLE
        }
        val togglePi = PendingIntent.getBroadcast(
            context,
            if (isWide) 4302 else 4301,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        for (id in widgetIds) {
            val views = RemoteViews(context.packageName, layoutId)
            views.setTextViewText(R.id.widget_title, locCtx.getString(R.string.app_name))
            views.setTextViewText(R.id.widget_status, statusText)
            views.setOnClickPendingIntent(R.id.widget_root, togglePi)
            if (isWide) {
                val actionLabel = if (isActive) {
                    locCtx.getString(R.string.action_disconnect)
                } else {
                    locCtx.getString(R.string.mode_auto)
                }
                views.setTextViewText(R.id.widget_action, actionLabel)
            }
            manager.updateAppWidget(id, views)
        }
    }

    private fun readPersistedState(context: Context): String {
        val file = File(context.filesDir, SereneVpnService.TILE_STATE_FILE)
        return if (file.exists()) {
            runCatching { file.readText(Charsets.UTF_8).trim() }.getOrDefault(SereneVpnService.STATE_DISCONNECTED)
        } else {
            SereneVpnService.STATE_DISCONNECTED
        }
    }
}

class SerenityWidgetSmall : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SerenityWidgetUpdater.updateWidgets(context, appWidgetManager, appWidgetIds, R.layout.widget_serenity_small, isWide = false)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == SerenityWidgetUpdater.ACTION_TOGGLE) {
            SerenityWidgetUpdater.handleToggle(context)
        }
    }
}

class SerenityWidgetWide : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SerenityWidgetUpdater.updateWidgets(context, appWidgetManager, appWidgetIds, R.layout.widget_serenity_wide, isWide = true)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == SerenityWidgetUpdater.ACTION_TOGGLE) {
            SerenityWidgetUpdater.handleToggle(context)
        }
    }
}
