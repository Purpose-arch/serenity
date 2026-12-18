package com.serenity.vpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.serenity.vpn.core.model.NetworkKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Tracks active underlying network (`WIFI` / `CELLULAR` / `CAPTIVE_PORTAL` / `OTHER`)
 * with a strict 2500ms debounce to avoid subgroup thrashing in elevators/subways.
 */
class DefaultNetworkMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val debounceMs: Long = 2_500L,
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _networkKind = MutableStateFlow(NetworkKind.OTHER)
    val networkKind: StateFlow<NetworkKind> = _networkKind.asStateFlow()

    private val _privateDnsConflict = MutableStateFlow(false)
    val privateDnsConflict: StateFlow<Boolean> = _privateDnsConflict.asStateFlow()

    private var pendingJob: Job? = null
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = refresh()
        override fun onLost(network: Network) = refresh()
    }

    fun start() {
        if (registered) return
        registered = true
        cm.registerDefaultNetworkCallback(callback)
        refreshImmediate()
    }

    fun stop() {
        if (!registered) return
        registered = false
        pendingJob?.cancel()
        pendingJob = null
        runCatching { cm.unregisterNetworkCallback(callback) }
    }

    private fun refreshImmediate() {
        val (kind, dnsConflict) = inspectCurrentNetwork()
        _networkKind.value = kind
        _privateDnsConflict.value = dnsConflict
    }

    private fun refresh() {
        val (target, dnsConflict) = inspectCurrentNetwork()
        _privateDnsConflict.value = dnsConflict
        if (target == _networkKind.value) {
            pendingJob?.cancel()
            pendingJob = null
            return
        }
        pendingJob?.cancel()
        pendingJob = scope.launch {
            delay(debounceMs)
            _networkKind.value = target
        }
    }

    private fun inspectCurrentNetwork(): Pair<NetworkKind, Boolean> {
        val network = cm.activeNetwork ?: return NetworkKind.OTHER to false
        val caps = cm.getNetworkCapabilities(network) ?: return NetworkKind.OTHER to false
        val linkProps = cm.getLinkProperties(network)
        val dnsConflict = !linkProps?.privateDnsServerName.isNullOrBlank()
        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val kind = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !isValidated -> NetworkKind.CAPTIVE_PORTAL
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.CELLULAR
            else -> NetworkKind.OTHER
        }
        return kind to dnsConflict
    }
}
