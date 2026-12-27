package com.serenity.vpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import com.serenity.vpn.core.model.NetworkKind
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Monitors underlying physical network for Private DNS conflicts and network kind (Wi-Fi / Cellular).
 * Skips `TRANSPORT_VPN` so active tunnel interfaces never mask the real physical connection.
 */
class DefaultNetworkMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val debounceMs: Long = 2_500L,
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    private val _privateDnsConflict = MutableStateFlow(false)
    val privateDnsConflict: StateFlow<Boolean> = _privateDnsConflict.asStateFlow()

    private val _networkKind = MutableStateFlow(NetworkKind.OTHER)
    val networkKind: StateFlow<NetworkKind> = _networkKind.asStateFlow()

    private val registered = AtomicBoolean(false)
    private val jobLock = Any()
    private var debounceJob: Job? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = scheduleRefresh()
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = scheduleRefresh()
        override fun onLost(network: Network) = scheduleRefresh()
    }

    fun start() {
        if (registered.get()) return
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
        if (!registered.compareAndSet(false, true)) {
            runCatching { manager.unregisterNetworkCallback(callback) }
            return
        }
        refresh()
    }

    fun stop() {
        if (!registered.compareAndSet(true, false)) return
        synchronized(jobLock) {
            debounceJob?.cancel()
            debounceJob = null
        }
        val manager = cm ?: return
        runCatching { manager.unregisterNetworkCallback(callback) }
    }

    private fun scheduleRefresh() {
        synchronized(jobLock) {
            if (!registered.get()) return
            debounceJob?.cancel()
            debounceJob = scope.launch {
                delay(debounceMs)
                if (registered.get()) refresh()
            }
        }
    }

    private fun refresh() {
        val manager = cm ?: run {
            _privateDnsConflict.value = false
            _networkKind.value = NetworkKind.OTHER
            return
        }
        val physical = AndroidNetworkHelper.findUnderlyingNetwork(manager) ?: run {
            _privateDnsConflict.value = false
            _networkKind.value = NetworkKind.OTHER
            return
        }
        val caps = runCatching { manager.getNetworkCapabilities(physical) }.getOrNull()
        _networkKind.value = when {
            caps == null -> NetworkKind.OTHER
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) -> NetworkKind.CAPTIVE_PORTAL
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkKind.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkKind.CELLULAR
            else -> NetworkKind.OTHER
        }
        _privateDnsConflict.value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val linkProps = runCatching { manager.getLinkProperties(physical) }.getOrNull()
            !linkProps?.privateDnsServerName.isNullOrBlank()
        } else {
            false
        }
    }
}
