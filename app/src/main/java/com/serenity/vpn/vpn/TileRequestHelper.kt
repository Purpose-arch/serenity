package com.serenity.vpn.vpn

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import com.serenity.vpn.R

/**
 * Helper to request adding Serenity's Quick Settings tile on Android 13+ (`P3-02`).
 */
object TileRequestHelper {
    fun requestAddTile(context: Context, onResult: (Int) -> Unit = {}) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val statusBar = context.getSystemService(StatusBarManager::class.java) ?: return
        val component = ComponentName(context, SereneTileService::class.java)
        statusBar.requestAddTileService(
            component,
            context.getString(R.string.app_name),
            Icon.createWithResource(context, R.drawable.ic_stat_serenity),
            context.mainExecutor,
        ) { result ->
            onResult(result)
        }
    }
}
