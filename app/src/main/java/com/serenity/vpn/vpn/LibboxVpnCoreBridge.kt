package com.serenity.vpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import io.nekohasekai.libbox.BridgeOptions
import io.nekohasekai.libbox.BridgeSession
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.NeighborUpdateListener
import io.nekohasekai.libbox.NetworkInterface
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.PlatformUser
import io.nekohasekai.libbox.SetupOptions
import io.nekohasekai.libbox.ShellSession
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface as JavaNetworkInterface
import java.util.Collections

/**
 * Availability-only bridge for the UI process so [com.serenity.vpn.ui.state.SerenityStateHolder]
 * knows `libbox.aar` is bundled without spinning up a [CommandServer] outside `:bg`.
 */
class LibboxAvailabilityBridge : VpnCoreBridge {
    override val isAvailable: Boolean = true
    override val managesTun: Boolean = true

    override fun checkConfig(configJson: String): Result<Unit> = runCatching {
        Libbox.checkConfig(configJson)
    }

    override fun start(configJson: String, tunFd: Int): Result<Unit> =
        Result.failure(IllegalStateException("LibboxVpnCoreBridge must run inside SereneVpnService"))

    override fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit> = runCatching {
        Libbox.newStandaloneCommandClient().selectOutbound(groupTag, outboundTag)
    }

    override fun stop() = Unit

    override fun freeOsMemory() {
        runCatching { System.gc() }
    }
}

/**
 * Production `libbox` (`sing-box-lx 1.14.9-lx.56`) bridge wired directly against the
 * verified `io.nekohasekai.libbox.*` API inside `app/libs/libbox.aar`.
 */
class LibboxVpnCoreBridge(
    private val vpnService: VpnService,
    private val bypassPackagesProvider: () -> List<String> = { emptyList() },
) : VpnCoreBridge, PlatformInterface, CommandServerHandler {

    override val isAvailable: Boolean = true
    override val managesTun: Boolean = true

    private val lock = Any()
    private val appContext: Context = vpnService.applicationContext
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(ConnectivityManager::class.java)

    private var commandServer: CommandServer? = null
    private var tunPfd: ParcelFileDescriptor? = null
    private var interfaceCallback: ConnectivityManager.NetworkCallback? = null
    private var currentInterfaceListener: InterfaceUpdateListener? = null

    private fun ensureLibboxSetup() {
        if (libboxInitialized) return
        synchronized(INIT_LOCK) {
            if (libboxInitialized) return
            val baseDir = appContext.filesDir
            val workDir = File(baseDir, "sing-box").apply { mkdirs() }
            val tempDir = File(appContext.cacheDir, "sing-box").apply { mkdirs() }
            val options = SetupOptions().apply {
                basePath = baseDir.absolutePath
                workingPath = workDir.absolutePath
                tempPath = tempDir.absolutePath
                fixAndroidStack = true
                logMaxLines = 250L
            }
            Libbox.setup(options)
            libboxInitialized = true
        }
    }

    override fun checkConfig(configJson: String): Result<Unit> = runCatching {
        ensureLibboxSetup()
        Libbox.checkConfig(configJson)
    }

    override fun start(configJson: String, tunFd: Int): Result<Unit> = runCatching {
        ensureLibboxSetup()
        synchronized(lock) {
            val server = commandServer ?: CommandServer(this, this).also {
                it.start()
                commandServer = it
            }
            val overrides = OverrideOptions().apply {
                autoRedirect = false
                val excluded = buildExcludedPackageList()
                if (excluded.isNotEmpty()) {
                    excludePackage = ListStringIterator(excluded)
                }
            }
            server.startOrReloadService(configJson, overrides)
        }
    }

    override fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit> = runCatching {
        Libbox.newStandaloneCommandClient().selectOutbound(groupTag, outboundTag)
    }

    override fun stop() {
        synchronized(lock) {
            unregisterDefaultInterfaceMonitor()
            lastInterfaceName = null
            runCatching { commandServer?.closeService() }
            runCatching { commandServer?.close() }
            commandServer = null
            runCatching { tunPfd?.close() }
            tunPfd = null
        }
    }

    override fun freeOsMemory() {
        runCatching { commandServer?.pause() }
        runCatching { System.gc() }
    }

    fun onScreenStateChanged(screenOn: Boolean) {
        runCatching { commandServer?.recordScreenState(screenOn) }
    }

    fun onNetworkChanged() {
        runCatching { commandServer?.resetNetwork() }
    }

    // ---- PlatformInterface ----

    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

    override fun autoDetectInterfaceControl(fd: Int) {
        if (!vpnService.protect(fd)) {
            throw IllegalStateException("VpnService.protect($fd) returned false")
        }
    }

    override fun openTun(options: TunOptions): Int {
        val builder = vpnService.Builder()
            .setSession("serenity")
            .setMtu(options.mtu.takeIf { it in 1280..9000 } ?: 1400)

        val addedAddresses = mutableListOf<java.net.InetAddress>()
        val inet4 = options.inet4Address
        while (inet4 != null && inet4.hasNext()) {
            val p = inet4.next()
            builder.addAddress(p.address(), p.prefix())
            runCatching { java.net.InetAddress.getByName(p.address()) }.getOrNull()?.let {
                addedAddresses.add(it)
            }
        }
        var hasIpv6Address = false
        val inet6 = options.inet6Address
        while (inet6 != null && inet6.hasNext()) {
            val p = inet6.next()
            if (runCatching { builder.addAddress(p.address(), p.prefix()) }.isSuccess) {
                hasIpv6Address = true
                runCatching { java.net.InetAddress.getByName(p.address()) }.getOrNull()?.let {
                    addedAddresses.add(it)
                }
            }
        }

        val customRoutes4 = mutableListOf<Pair<String, Int>>()
        val r4 = options.inet4RouteAddress
        while (r4 != null && r4.hasNext()) {
            val p = r4.next()
            customRoutes4.add(p.address() to p.prefix())
        }
        val customRoutes6 = mutableListOf<Pair<String, Int>>()
        val r6 = options.inet6RouteAddress
        while (r6 != null && r6.hasNext()) {
            val p = r6.next()
            customRoutes6.add(p.address() to p.prefix())
        }

        val dnsAddresses = mutableListOf<java.net.InetAddress>()
        if (options.autoRoute) {
            val dnsIt = runCatching { options.dnsServerAddress }.getOrNull()
            while (dnsIt != null && dnsIt.hasNext()) {
                val dns = dnsIt.next()
                if (dns.isNotBlank()) {
                    if (runCatching { builder.addDnsServer(dns) }.isSuccess) {
                        runCatching { java.net.InetAddress.getByName(dns) }.getOrNull()?.let {
                            dnsAddresses.add(it)
                        }
                    }
                }
            }
            if (dnsAddresses.isEmpty()) {
                if (runCatching { builder.addDnsServer("172.19.0.2") }.isSuccess) {
                    runCatching { java.net.InetAddress.getByName("172.19.0.2") }.getOrNull()?.let {
                        dnsAddresses.add(it)
                    }
                }
            }
            if (customRoutes4.isNotEmpty()) {
                for ((addr, prefix) in customRoutes4) {
                    runCatching { builder.addRoute(addr, prefix) }
                }
            } else {
                builder.addRoute("0.0.0.0", 0)
            }
            if (customRoutes6.isNotEmpty()) {
                for ((addr, prefix) in customRoutes6) {
                    runCatching { builder.addRoute(addr, prefix) }
                }
            } else if (hasIpv6Address) {
                runCatching { builder.addRoute("::", 0) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val protectedIps = addedAddresses + dnsAddresses
                val ex4 = options.inet4RouteExcludeAddress
                while (ex4 != null && ex4.hasNext()) {
                    val p = ex4.next()
                    runCatching {
                        val ipPrefix = android.net.IpPrefix(
                            java.net.InetAddress.getByName(p.address()),
                            p.prefix(),
                        )
                        if (protectedIps.none { ipPrefix.contains(it) }) {
                            builder.excludeRoute(ipPrefix)
                        }
                    }
                }
                val ex6 = options.inet6RouteExcludeAddress
                while (ex6 != null && ex6.hasNext()) {
                    val p = ex6.next()
                    runCatching {
                        val ipPrefix = android.net.IpPrefix(
                            java.net.InetAddress.getByName(p.address()),
                            p.prefix(),
                        )
                        if (protectedIps.none { ipPrefix.contains(it) }) {
                            builder.excludeRoute(ipPrefix)
                        }
                    }
                }
            }
        } else {
            runCatching { builder.addDnsServer("172.19.0.2") }
            builder.addRoute("0.0.0.0", 0)
            if (hasIpv6Address) {
                runCatching { builder.addRoute("::", 0) }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val excluded = buildExcludedPackageList()
        val optExclude = options.excludePackage
        val allExcluded = LinkedHashSet<String>(excluded)
        while (optExclude != null && optExclude.hasNext()) {
            val pkg = optExclude.next()
            if (pkg.isNotBlank()) allExcluded.add(pkg)
        }
        if (allExcluded.isNotEmpty()) {
            for (pkg in allExcluded) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
        } else {
            val optInclude = options.includePackage
            while (optInclude != null && optInclude.hasNext()) {
                val pkg = optInclude.next()
                if (pkg.isNotBlank() && pkg != appContext.packageName) {
                    runCatching { builder.addAllowedApplication(pkg) }
                }
            }
        }

        val pfd = builder.establish()
            ?: throw IllegalStateException("VpnService.Builder.establish() returned null")
        synchronized(lock) {
            runCatching { tunPfd?.close() }
            tunPfd = pfd
        }
        return pfd.fd
    }

    private fun buildExcludedPackageList(): List<String> {
        val result = LinkedHashSet<String>()
        result.add(appContext.packageName)
        for (pkg in bypassPackagesProvider()) {
            if (pkg.isNotBlank()) result.add(pkg)
        }
        return result.toList()
    }

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        currentInterfaceListener = listener
        lastInterfaceName = null
        val cm = connectivityManager ?: return
        runCatching { pushCurrentDefaultInterface(cm, listener, findUnderlyingNetwork(cm)) }
        unregisterDefaultInterfaceMonitor()
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                pushCurrentDefaultInterface(cm, listener, network)
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                pushCurrentDefaultInterface(cm, listener, network)
            }

            override fun onLost(network: Network) {
                val next = findUnderlyingNetwork(cm)
                pushCurrentDefaultInterface(cm, listener, next)
            }
        }
        runCatching {
            cm.registerNetworkCallback(request, callback)
            interfaceCallback = callback
        }
    }

    private fun findUnderlyingNetwork(cm: ConnectivityManager): Network? = runCatching {
        val all = cm.allNetworks
        var fallback: Network? = null
        for (net in all) {
            val caps = runCatching { cm.getNetworkCapabilities(net) }.getOrNull() ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return@runCatching net
            if (fallback == null) fallback = net
        }
        fallback
    }.getOrNull()

    @Volatile
    private var lastInterfaceName: String? = null

    private fun pushCurrentDefaultInterface(
        cm: ConnectivityManager,
        listener: InterfaceUpdateListener,
        network: Network?,
    ) {
        if (network == null) {
            if (lastInterfaceName != "") {
                lastInterfaceName = ""
                runCatching { vpnService.setUnderlyingNetworks(null) }
                listener.updateDefaultInterface("", -1, false, false)
            }
            return
        }
        val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
        if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) return
        val linkProps = runCatching { cm.getLinkProperties(network) }.getOrNull()
        val ifName = linkProps?.interfaceName.orEmpty()
        if (ifName.startsWith("tun")) return
        if (ifName == lastInterfaceName) return
        lastInterfaceName = ifName
        runCatching { vpnService.setUnderlyingNetworks(arrayOf(network)) }
        val ifIndex = if (ifName.isNotEmpty()) {
            runCatching { JavaNetworkInterface.getByName(ifName)?.index ?: -1 }.getOrDefault(-1)
        } else {
            -1
        }
        val expensive = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
        val constrained = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED) == false && expensive
        } else {
            false
        }
        listener.updateDefaultInterface(ifName, ifIndex, expensive, constrained)
    }

    private fun unregisterDefaultInterfaceMonitor() {
        val cb = interfaceCallback ?: return
        interfaceCallback = null
        runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        if (currentInterfaceListener === listener) {
            currentInterfaceListener = null
        }
        lastInterfaceName = null
        unregisterDefaultInterfaceMonitor()
    }

    override fun getInterfaces(): NetworkInterfaceIterator {
        val list = mutableListOf<NetworkInterface>()
        val raw = runCatching { JavaNetworkInterface.getNetworkInterfaces() }.getOrNull()
        if (raw != null) {
            for (iface in Collections.list(raw)) {
                val addresses = iface.interfaceAddresses
                    .mapNotNull { ia ->
                        val addr = ia.address
                        val host = when (addr) {
                            is Inet4Address -> addr.hostAddress
                            is Inet6Address -> addr.hostAddress?.substringBefore('%')
                            else -> null
                        } ?: return@mapNotNull null
                        "$host/${ia.networkPrefixLength}"
                    }
                if (addresses.isEmpty()) continue
                val libIf = NetworkInterface().apply {
                    index = iface.index
                    mtu = runCatching { iface.mtu }.getOrDefault(1500)
                    name = iface.name.orEmpty()
                    this.addresses = ListStringIterator(addresses)
                    flags = buildFlags(iface)
                    type = inferInterfaceType(iface.name.orEmpty())
                }
                list.add(libIf)
            }
        }
        return ListNetworkInterfaceIterator(list)
    }

    private fun buildFlags(iface: JavaNetworkInterface): Int {
        var f = 0
        runCatching {
            if (iface.isUp) f = f or 1
            if (iface.isLoopback) f = f or 8
            if (iface.isPointToPoint) f = f or 16
            if (iface.supportsMulticast()) f = f or 32
        }
        return f
    }

    private fun inferInterfaceType(name: String): Int = when {
        name.startsWith("wlan") || name.startsWith("ap") -> Libbox.InterfaceTypeWIFI
        name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp") ->
            Libbox.InterfaceTypeCellular
        name.startsWith("eth") -> Libbox.InterfaceTypeEthernet
        else -> Libbox.InterfaceTypeOther
    }

    override fun includeAllNetworks(): Boolean = false

    override fun clearDNSCache() = Unit

    override fun localDNSTransport(): LocalDNSTransport = object : LocalDNSTransport {
        override fun raw(): Boolean = false

        override fun exchange(ctx: io.nekohasekai.libbox.ExchangeContext, message: ByteArray) {
            ctx.errnoCode(OsConstants.ENOSYS)
        }

        override fun lookup(
            ctx: io.nekohasekai.libbox.ExchangeContext,
            network: String,
            domain: String,
        ) {
            val cleanDomain = domain.trimEnd('.')
            if (cleanDomain.isBlank()) {
                ctx.errorCode(3)
                return
            }
            val cm = connectivityManager
            val underlying = cm?.let { findUnderlyingNetwork(it) }
            try {
                val resolved = if (underlying != null) {
                    underlying.getAllByName(cleanDomain)
                } else {
                    java.net.InetAddress.getAllByName(cleanDomain)
                }
                val filtered = when (network) {
                    "ip4" -> resolved.filterIsInstance<Inet4Address>()
                    "ip6" -> resolved.filterIsInstance<Inet6Address>()
                    else -> resolved.toList()
                }
                val ips = filtered.mapNotNull { it.hostAddress?.substringBefore('%') }
                if (ips.isEmpty()) {
                    ctx.errorCode(3)
                } else {
                    ctx.success(ips.joinToString("\n"))
                }
            } catch (_: java.net.UnknownHostException) {
                ctx.errorCode(3)
            } catch (t: Throwable) {
                android.util.Log.w("libbox", "localDNS lookup failed for $cleanDomain: ${t.message}")
                ctx.errnoCode(OsConstants.EIO)
            }
        }
    }

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int,
    ): ConnectionOwner {
        val owner = ConnectionOwner()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cm = connectivityManager ?: return owner
            val uid = runCatching {
                cm.getConnectionOwnerUid(
                    if (ipProtocol == 0) OsConstants.IPPROTO_TCP else ipProtocol,
                    java.net.InetSocketAddress(sourceAddress, sourcePort),
                    java.net.InetSocketAddress(destinationAddress, destinationPort),
                )
            }.getOrDefault(-1)
            if (uid >= 0) {
                owner.userId = uid
                val pkgs = runCatching { appContext.packageManager.getPackagesForUid(uid) }.getOrNull()
                if (!pkgs.isNullOrEmpty()) {
                    owner.setAndroidPackageNames(ListStringIterator(pkgs.toList()))
                }
            }
        }
        return owner
    }

    override fun readWIFIState(): WIFIState? = null
    override fun registerMyInterface(name: String) = Unit
    override fun sendNotification(notification: Notification) = Unit
    override fun cancelNotification(identifier: String, id: Int) = Unit
    override fun startNeighborMonitor(listener: NeighborUpdateListener) = Unit
    override fun closeNeighborMonitor(listener: NeighborUpdateListener) = Unit
    override fun checkPlatformShell() = throw UnsupportedOperationException("platform shell disabled")
    override fun createBridge(options: BridgeOptions): BridgeSession =
        throw UnsupportedOperationException("platform bridge disabled")
    override fun lookupSFTPServer(): String = ""
    override fun lookupUser(username: String): PlatformUser =
        throw UnsupportedOperationException("platform user lookup disabled")
    override fun openShellSession(
        user: PlatformUser,
        command: String,
        env: StringIterator,
        workingDir: String,
        rows: Int,
        cols: Int,
    ): ShellSession = throw UnsupportedOperationException("shell disabled")
    override fun readSystemSSHHostKey(): String = ""
    override fun tailscaleHostname(): String = "serenity-android"
    override fun underAppStore(): Boolean = false
    override fun underNetworkExtension(): Boolean = false
    override fun usePlatformBridge(): Boolean = false
    override fun usePlatformShell(): Boolean = false

    // ---- CommandServerHandler ----

    override fun connectSSHAgent(): Int = -1
    override fun getSystemProxyStatus(): SystemProxyStatus = SystemProxyStatus().apply {
        available = false
        enabled = false
    }
    override fun setSystemProxyEnabled(enabled: Boolean) = Unit
    override fun serviceReload() = Unit
    override fun serviceStop() {
        Thread({ stop() }, "serenity-libbox-stop").apply {
            isDaemon = true
            start()
        }
    }
    override fun triggerNativeCrash() = Unit
    override fun writeDebugMessage(message: String) {
        if (message.isNotBlank()) android.util.Log.d("libbox", message)
    }

    private class ListStringIterator(items: List<String>) : StringIterator {
        private val iterator = items.iterator()
        private val size = items.size
        override fun hasNext(): Boolean = iterator.hasNext()
        override fun len(): Int = size
        override fun next(): String = iterator.next()
    }

    private class ListNetworkInterfaceIterator(items: List<NetworkInterface>) : NetworkInterfaceIterator {
        private val iterator = items.iterator()
        override fun hasNext(): Boolean = iterator.hasNext()
        override fun next(): NetworkInterface = iterator.next()
    }

    companion object {
        private val INIT_LOCK = Any()
        @Volatile
        private var libboxInitialized: Boolean = false
    }
}
