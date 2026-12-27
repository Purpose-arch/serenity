package com.serenity.vpn.vpn

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.util.Log
import androidx.core.content.ContextCompat
import com.serenity.vpn.R
import com.serenity.vpn.ui.i18n.localizedFor

/**
 * Transparent trampoline activity that handles the system `VpnService.prepare()`
 * consent dialog when launched from Quick Settings Tile or Home Screen widgets,
 * avoiding opening the full [com.serenity.vpn.MainActivity].
 */
class VpnPermissionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!VpnConfigHelper.hasValidConfigOrNodes(this)) {
            Log.i(LOG_TAG, "skipping VPN permission prompt: no valid config or nodes")
            finish()
            return
        }
        val prepareIntent = runCatching { VpnService.prepare(this) }
            .onFailure { Log.w(LOG_TAG, "VpnService.prepare failed: ${it.message}") }
            .getOrNull()
        if (prepareIntent == null) {
            startTunnelAndFinish()
            return
        }
        @Suppress("DEPRECATION")
        runCatching {
            startActivityForResult(prepareIntent, REQ_VPN_PERMISSION)
        }.onFailure {
            Log.w(LOG_TAG, "startActivityForResult failed: ${it.message}")
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_VPN_PERMISSION && resultCode == RESULT_OK) {
            startTunnelAndFinish()
        } else {
            finish()
        }
    }

    private fun startTunnelAndFinish() {
        val locCtx = localizedFor()
        val intent = Intent(this, SereneVpnService::class.java).apply {
            putExtra(SereneVpnService.EXTRA_ACTIVE_LABEL, locCtx.getString(R.string.mode_auto))
        }
        runCatching { ContextCompat.startForegroundService(this, intent) }
            .onFailure { Log.w(LOG_TAG, "startForegroundService failed: ${it.message}") }
        finish()
    }

    companion object {
        private const val LOG_TAG = "VpnPermActivity"
        private const val REQ_VPN_PERMISSION = 4210
    }
}
