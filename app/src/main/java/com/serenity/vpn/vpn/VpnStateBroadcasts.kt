package com.serenity.vpn.vpn

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.quicksettings.TileService
import com.serenity.vpn.core.util.AtomicFiles
import java.io.File
import org.json.JSONObject

/**
 * Handles internal `:bg` → UI state/latency broadcasts and atomic Quick Settings tile state persistence.
 */
internal object VpnStateBroadcasts {
    fun broadcastState(
        context: Context,
        filesDir: File,
        state: String,
        connectedSinceMs: Long,
        error: String? = null,
    ) {
        AtomicFiles.writeTextSafe(
            content = state,
            target = File(filesDir, SereneVpnService.TILE_STATE_FILE),
        )
        context.sendBroadcast(
            Intent(SereneVpnService.ACTION_STATE_CHANGED).apply {
                setPackage(context.packageName)
                putExtra(SereneVpnService.EXTRA_STATE, state)
                putExtra(SereneVpnService.EXTRA_CONNECTED_SINCE, connectedSinceMs)
                if (!error.isNullOrBlank()) putExtra(SereneVpnService.EXTRA_ERROR, error)
            },
        )
        runCatching {
            TileService.requestListeningState(
                context,
                ComponentName(context, SereneTileService::class.java),
            )
        }
        runCatching {
            SerenityWidgetUpdater.updateAll(context)
        }
    }

    fun broadcastDelays(
        context: Context,
        selectedTag: String?,
        delaysByTag: Map<String, Int>,
        nodeIdByTag: Map<String, String>,
    ) {
        if (nodeIdByTag.isEmpty()) return
        val jsonDelays = JSONObject()
        for ((tag, ms) in delaysByTag) {
            val key = nodeIdByTag[tag] ?: continue
            jsonDelays.put(key, ms)
        }
        val selectedNodeId = selectedTag?.let { nodeIdByTag[it] }
        if (selectedNodeId != null || jsonDelays.length() > 0) {
            context.sendBroadcast(
                Intent(SereneVpnService.ACTION_DELAYS_UPDATED).apply {
                    setPackage(context.packageName)
                    if (selectedNodeId != null) {
                        putExtra(SereneVpnService.EXTRA_SELECTED_NODE_ID, selectedNodeId)
                    }
                    if (jsonDelays.length() > 0) {
                        putExtra(SereneVpnService.EXTRA_DELAYS_JSON, jsonDelays.toString())
                    }
                },
            )
        }
    }
}
