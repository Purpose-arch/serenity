package com.serenity.vpn.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import com.serenity.vpn.SerenityApp

/**
 * Exported trampoline Activity for App Shortcuts and Tasker/MacroDroid automation (`P3-02`).
 * Uses an Activity instead of background broadcasts so it works reliably on Android 16+.
 */
class AutomationActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as? SerenityApp
        if (app != null) {
            val stateHolder = app.stateHolder
            when (intent?.action) {
                ACTION_CONNECT -> startIfPrepared(stateHolder)
                ACTION_DISCONNECT -> stateHolder.stopVpnService()
                ACTION_TOGGLE -> {
                    val state = stateHolder.vpnState.value
                    if (state == com.serenity.vpn.core.model.VpnState.CONNECTED ||
                        state == com.serenity.vpn.core.model.VpnState.CONNECTING
                    ) {
                        stateHolder.stopVpnService()
                    } else {
                        startIfPrepared(stateHolder)
                    }
                }
            }
        }
        finish()
    }

    private fun startIfPrepared(stateHolder: com.serenity.vpn.ui.state.SerenityStateHolder) {
        if (VpnService.prepare(this) == null) {
            stateHolder.startVpnService()
        } else {
            startActivity(
                Intent(this, VpnPermissionActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }
    }

    companion object {
        const val ACTION_CONNECT = "com.serenity.vpn.action.CONNECT"
        const val ACTION_DISCONNECT = "com.serenity.vpn.action.DISCONNECT"
        const val ACTION_TOGGLE = "com.serenity.vpn.action.TOGGLE"
    }
}
