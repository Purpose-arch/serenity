package com.serenity.vpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors underlying physical network solely for Private DNS conflicts.
 * Skips `TRANSPORT_VPN` so active tunnel interfaces never mask the real Private DNS setting.
 */
class DefaultNetworkMonitor(
    context: Context,
    @Suppress("UNUSED_PARAMETER") private val scope: CoroutineScope,
    @Suppress("UNUSED_PARAMETER") private val debounceMs: Long = 2_500L,
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    private val _privateDnsConflict = MutableStateFlow(false)
    val privateDnsConflict: StateFlow<Boolean> = _privateDnsConflict.asStateFlow()

    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
        override fun onLost(network: Network) = refresh()
    }

    fun start() {
        if (registered) return
        val manager = cm ?: return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val ok = runCatching {
            manager.registerNetworkCallback(request, callback)
        }.isSuccess || runCatching {
            manager.registerDefaultNetworkCallback(callback)
        }.isSuccess
        if (!ok) return
        registered = true
        refresh()
    }

    fun stop() {
        if (!registered) return
        registered = false
        val manager = cm ?: return
        runCatching { manager.unregisterNetworkCallback(callback) }
    }

    private fun refresh() {
        val manager = cm ?: run {
            _privateDnsConflict.value = false
            return
        }
        val physical = AndroidNetworkHelper.findUnderlyingNetwork(manager) ?: run {
            _privateDnsConflict.value = false
            return
        }
        val linkProps = runCatching { manager.getLinkProperties(physical) }.getOrNull()
        _privateDnsConflict.value = !linkProps?.privateDnsServerName.isNullOrBlank()
    }
}
