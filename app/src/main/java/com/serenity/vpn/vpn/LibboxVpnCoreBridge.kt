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
import android.util.Log
import io.nekohasekai.libbox.BridgeOptions
import io.nekohasekai.libbox.BridgeSession
import io.nekohasekai.libbox.CommandClient
import io.nekohasekai.libbox.CommandClientHandler
import io.nekohasekai.libbox.CommandClientOptions
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionEvents
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.DnsQuery
import io.nekohasekai.libbox.ExchangeContext
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.LogIterator
import io.nekohasekai.libbox.NeighborUpdateListener
import io.nekohasekai.libbox.NetworkInterface
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification
import io.nekohasekai.libbox.OutboundGroupIterator
import io.nekohasekai.libbox.OutboundGroupItemIterator
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.PlatformUser
import io.nekohasekai.libbox.SetupOptions
import io.nekohasekai.libbox.ShellSession
import io.nekohasekai.libbox.StatusMessage
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface as JavaNetworkInterface
import java.net.UnknownHostException
import org.json.JSONObject

/**
 * Availability-only bridge for the UI process so [com.serenity.vpn.ui.state.SerenityStateHolder]
 * knows `libbox.aar` is bundled without starting a [CommandServer] outside `:bg`.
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
        val client = Libbox.newStandaloneCommandClient()
        client.selectOutbound(groupTag, outboundTag)
        // Flush stale connections and DNS cache so traffic switches cleanly to the new server.
        runCatching { client.closeConnections() }
        runCatching { client.clearDNSCache() }
    }

    override fun stop() = Unit

    override fun freeOsMemory() {
        runCatching { System.gc() }
    }
}

/**
 * Clean `libbox` (`sing-box-lx 1.14.9-lx.56`) bridge wired directly against the
 * verified `io.nekohasekai.libbox.*` API inside `app/libs/libbox.aar`.
 */
class LibboxVpnCoreBridge(
    private val vpnService: VpnService,
    private val bypassPackagesProvider: () -> List<String> = { emptyList() },
    private val onOutboundStatusUpdated: (selectedTag: String?, delaysByTag: Map<String, Int>) -> Unit = { _, _ -> },
) : VpnCoreBridge, PlatformInterface, CommandServerHandler {

    override val isAvailable: Boolean = true
    override val managesTun: Boolean = true

    private val lock = Any()
    private val appContext: Context = vpnService.applicationContext
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(ConnectivityManager::class.java)

    private var commandServer: CommandServer? = null
    private var logClient: CommandClient? = null
    private var tunPfd: ParcelFileDescriptor? = null
    private var interfaceCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var currentInterfaceListener: InterfaceUpdateListener? = null

    @Volatile
    private var lastInterfaceName: String? = null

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
        require(configJson.isNotBlank()) { "empty config" }
        ensureLibboxSetup()
        Libbox.checkConfig(configJson)
    }

    override fun start(configJson: String, tunFd: Int): Result<Unit> = runCatching {
        ensureLibboxSetup()
        synchronized(lock) {
            val server = commandServer ?: Libbox.newCommandServer(this, this).also {
                it.start()
                commandServer = it
            }
            val excluded = buildExcludedPackageList()
            val overrides = OverrideOptions().apply {
                autoRedirect = false
                if (excluded.isNotEmpty()) {
                    excludePackage = ListStringIterator(excluded)
                }
            }
            try {
                logSanitizedOutboundSummary(configJson)
                server.startOrReloadService(configJson, overrides)
                startLogStreamLocked()
            } catch (t: Throwable) {
                Log.e(LOG_TAG, "startOrReloadService failed: ${t.message}", t)
                resetLocked()
                throw t
            }
        }
    }

    private fun logSanitizedOutboundSummary(configJson: String) {
        runCatching {
            val root = JSONObject(configJson)
            val outbounds = root.optJSONArray("outbounds") ?: return
            val seen = LinkedHashMap<String, Pair<Int, String>>()
            for (i in 0 until outbounds.length()) {
                val ob = outbounds.optJSONObject(i) ?: continue
                val type = ob.optString("type")
                if (type in setOf("selector", "urltest", "direct", "block", "dns")) continue
                val tls = ob.optJSONObject("tls")
                val tr = ob.optJSONObject("transport")
                val trType = tr?.optString("type").orEmpty().ifBlank { "none" }
                val trMode = tr?.optString("mode").orEmpty()
                val trPath = if (tr?.optString("path").orEmpty().isNotBlank()) "path" else "nopath"
                val trHost = if (tr?.optString("host").orEmpty().isNotBlank() || tr?.optJSONObject("headers")?.has("Host") == true) "host" else "nohost"
                val hasSni = if (tls?.optString("server_name").orEmpty().isNotBlank()) "sni" else "nosni"
                val alpn = tls?.optJSONArray("alpn")?.let { arr ->
                    (0 until arr.length()).joinToString(",") { arr.optString(it) }
                }.orEmpty()
                val fp = tls?.optJSONObject("utls")?.optString("fingerprint").orEmpty()
                val reality = if (tls?.optJSONObject("reality")?.optBoolean("enabled") == true) "reality" else "tls"
                val flow = ob.optString("flow")
                val hasEnc = ob.optString("encryption").isNotBlank()
                val insecure = tls?.optBoolean("insecure") == true
                val sig = "type=$type tr=$trType($trMode,$trPath,$trHost) sec=${if (tls != null) "$reality/$hasSni/insec=$insecure/alpn=$alpn/fp=$fp" else "plain"} flow=$flow enc=$hasEnc port=${ob.optInt("server_port")}"
                val prev = seen[sig]
                if (prev == null) {
                    seen[sig] = 1 to ob.optString("tag")
                } else {
                    seen[sig] = (prev.first + 1) to prev.second
                }
            }
            for ((sig, info) in seen) {
                Log.i(LOG_TAG, "CFG_SHAPE x${info.first} $sig sample=${info.second}")
            }
        }
    }

    private fun startLogStreamLocked() {
        stopLogStreamLocked()
        val options = CommandClientOptions().apply {
            addCommand(Libbox.CommandLog)
            addCommand(Libbox.CommandGroup)
        }
        val client = Libbox.newCommandClient(logClientHandler, options)
        logClient = client
        Thread(
            {
                runCatching { client.connect() }
                    .onFailure { Log.w(LOG_TAG, "log stream connect failed: ${it.message}") }
            },
            "serenity-libbox-logs",
        ).apply {
            isDaemon = true
            start()
        }
    }

    private fun stopLogStreamLocked() {
        val client = logClient
        logClient = null
        if (client != null) {
            runCatching { client.disconnect() }
        }
    }

    override fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit> = runCatching {
        val client = Libbox.newStandaloneCommandClient()
        client.selectOutbound(groupTag, outboundTag)
        // Close lingering sockets and flush DNS so traffic switches cleanly to the new server.
        runCatching { client.closeConnections() }
        runCatching { client.clearDNSCache() }
    }

    override fun stop() {
        synchronized(lock) {
            resetLocked()
        }
    }

    private fun resetLocked() {
        currentInterfaceListener = null
        unregisterDefaultInterfaceMonitor()
        lastInterfaceName = null
        stopLogStreamLocked()
        val server = commandServer
        commandServer = null
        val pfd = tunPfd
        tunPfd = null
        try {
            if (server != null) {
                val closeThread = Thread(
                    {
                        runCatching { server.closeService() }
                        runCatching { server.close() }
                    },
                    "serenity-libbox-close",
                ).apply { isDaemon = true }
                closeThread.start()
                runCatching { closeThread.join(3_000L) }
            }
        } finally {
            // Close TUN fd immediately so Android removes the VPN interface without lingering.
            runCatching { pfd?.close() }
        }
    }

    override fun freeOsMemory() {
        // Never call commandServer?.pause() here: Android sends onTrimMemory(TRIM_MEMORY_BACKGROUND)
        // while the user uses other apps, and pausing without waking freezes the active tunnel.
        runCatching { System.gc() }
    }

    fun onScreenStateChanged(screenOn: Boolean) {
        val server = commandServer ?: return
        runCatching { server.recordScreenState(screenOn) }
        if (screenOn) {
            runCatching { server.wakeNow() }
            runCatching { server.rebindStaleEndpoints() }
        }
    }

    fun onNetworkChanged() {
        val server = commandServer ?: return
        runCatching { server.resetNetwork() }
        runCatching { server.rebindStaleEndpoints() }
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

        val addedAddresses = mutableListOf<InetAddress>()
        val inet4 = options.inet4Address
        while (inet4 != null && inet4.hasNext()) {
            val p = inet4.next()
            builder.addAddress(p.address(), p.prefix())
            runCatching { InetAddress.getByName(p.address()) }.getOrNull()?.let(addedAddresses::add)
        }
        var hasIpv6Address = false
        val inet6 = options.inet6Address
        while (inet6 != null && inet6.hasNext()) {
            val p = inet6.next()
            if (runCatching { builder.addAddress(p.address(), p.prefix()) }.isSuccess) {
                hasIpv6Address = true
                runCatching { InetAddress.getByName(p.address()) }.getOrNull()?.let(addedAddresses::add)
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

        val dnsAddresses = mutableListOf<InetAddress>()
        if (options.autoRoute) {
            val dnsIt = runCatching { options.dnsServerAddress }.getOrNull()
            while (dnsIt != null && dnsIt.hasNext()) {
                val dns = dnsIt.next()
                if (dns.isNotBlank() && runCatching { builder.addDnsServer(dns) }.isSuccess) {
                    runCatching { InetAddress.getByName(dns) }.getOrNull()?.let(dnsAddresses::add)
                }
            }
            if (dnsAddresses.isEmpty() && runCatching { builder.addDnsServer("172.19.0.2") }.isSuccess) {
                runCatching { InetAddress.getByName("172.19.0.2") }.getOrNull()?.let(dnsAddresses::add)
            }
            if (customRoutes4.isNotEmpty()) {
                for ((addr, prefix) in customRoutes4) runCatching { builder.addRoute(addr, prefix) }
            } else {
                builder.addRoute("0.0.0.0", 0)
            }
            if (customRoutes6.isNotEmpty()) {
                for ((addr, prefix) in customRoutes6) runCatching { builder.addRoute(addr, prefix) }
            } else if (hasIpv6Address) {
                runCatching { builder.addRoute("::", 0) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val protectedIps = addedAddresses + dnsAddresses
                applyExcludePrefixes(builder, options.inet4RouteExcludeAddress, protectedIps)
                applyExcludePrefixes(builder, options.inet6RouteExcludeAddress, protectedIps)
            }
        } else {
            runCatching { builder.addDnsServer("172.19.0.2") }
            builder.addRoute("0.0.0.0", 0)
            if (hasIpv6Address) runCatching { builder.addRoute("::", 0) }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val allExcluded = LinkedHashSet(buildExcludedPackageList())
        val optExclude = options.excludePackage
        while (optExclude != null && optExclude.hasNext()) {
            val pkg = optExclude.next()
            if (pkg.isNotBlank()) allExcluded.add(pkg)
        }
        if (allExcluded.isNotEmpty()) {
            for (pkg in allExcluded) runCatching { builder.addDisallowedApplication(pkg) }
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

        connectivityManager?.let { cm ->
            AndroidNetworkHelper.findUnderlyingNetwork(cm)?.let { net ->
                runCatching { vpnService.setUnderlyingNetworks(arrayOf(net)) }
            }
        }

        synchronized(lock) {
            runCatching { tunPfd?.close() }
            tunPfd = pfd
        }
        Log.i(LOG_TAG, "openTun ok fd=${pfd.fd} mtu=${options.mtu} ipv6=$hasIpv6Address excluded=${allExcluded.size}")
        return pfd.fd
    }

    private fun applyExcludePrefixes(
        builder: VpnService.Builder,
        iterator: io.nekohasekai.libbox.RoutePrefixIterator?,
        protectedIps: List<InetAddress>,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        while (iterator != null && iterator.hasNext()) {
            val p = iterator.next()
            runCatching {
                val prefix = android.net.IpPrefix(InetAddress.getByName(p.address()), p.prefix())
                if (protectedIps.none { prefix.contains(it) }) {
                    builder.excludeRoute(prefix)
                }
            }
        }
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
        unregisterDefaultInterfaceMonitor()
        runCatching {
            pushCurrentDefaultInterface(cm, listener, AndroidNetworkHelper.findUnderlyingNetwork(cm))
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (currentInterfaceListener !== listener) return
                val best = AndroidNetworkHelper.findUnderlyingNetwork(cm)
                pushCurrentDefaultInterface(cm, listener, best)
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (currentInterfaceListener !== listener) return
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
                val best = AndroidNetworkHelper.findUnderlyingNetwork(cm)
                pushCurrentDefaultInterface(cm, listener, best)
            }

            override fun onLost(network: Network) {
                if (currentInterfaceListener !== listener) return
                val next = AndroidNetworkHelper.findUnderlyingNetwork(cm)
                pushCurrentDefaultInterface(cm, listener, next)
            }
        }
        runCatching {
            cm.registerNetworkCallback(request, callback)
            interfaceCallback = callback
        }
    }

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
        val prevIfName = lastInterfaceName
        if (ifName == prevIfName) return
        lastInterfaceName = ifName
        runCatching { vpnService.setUnderlyingNetworks(arrayOf(network)) }
        val ifIndex = if (ifName.isNotEmpty()) {
            runCatching { JavaNetworkInterface.getByName(ifName)?.index ?: -1 }.getOrDefault(-1)
        } else {
            -1
        }
        val expensive = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
        val constrained = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED) == false
        Log.i(LOG_TAG, "defaultInterface=$ifName index=$ifIndex expensive=$expensive constrained=$constrained")
        listener.updateDefaultInterface(ifName, ifIndex, expensive, constrained)
        if (!prevIfName.isNullOrEmpty() && prevIfName != ifName) {
            // Drop sockets still bound to the previous interface (e.g. wlan0 -> rmnet_data1).
            val server = commandServer
            if (server != null) {
                runCatching { server.resetNetwork() }
                runCatching { server.rebindStaleEndpoints() }
            }
        }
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

    override fun getInterfaces(): NetworkInterfaceIterator =
        ListNetworkInterfaceIterator(
            AndroidNetworkHelper.collectPhysicalInterfaces(connectivityManager) { ListStringIterator(it) },
        )

    override fun includeAllNetworks(): Boolean = false

    override fun clearDNSCache() = Unit

    override fun localDNSTransport(): LocalDNSTransport = object : LocalDNSTransport {
        override fun raw(): Boolean = false

        override fun exchange(ctx: ExchangeContext, message: ByteArray) {
            ctx.errnoCode(OsConstants.ENOSYS)
        }

        override fun lookup(ctx: ExchangeContext, network: String, domain: String) {
            val cleanDomain = domain.trimEnd('.')
            if (cleanDomain.isBlank()) {
                ctx.errorCode(3)
                return
            }
            val underlying = connectivityManager?.let { AndroidNetworkHelper.findUnderlyingNetwork(it) }
            try {
                val resolved = if (underlying != null) {
                    underlying.getAllByName(cleanDomain)
                } else {
                    InetAddress.getAllByName(cleanDomain)
                }
                val filtered = when (network) {
                    "ip4" -> resolved.filterIsInstance<Inet4Address>()
                    "ip6" -> resolved.filterIsInstance<java.net.Inet6Address>()
                    else -> resolved.toList()
                }
                val ips = filtered.mapNotNull { it.hostAddress?.substringBefore('%') }
                if (ips.isEmpty()) {
                    ctx.errorCode(3)
                } else {
                    ctx.success(ips.joinToString("\n"))
                }
            } catch (_: UnknownHostException) {
                ctx.errorCode(3)
            } catch (t: Throwable) {
                Log.w(LOG_TAG, "localDNS lookup failed for $cleanDomain: ${t.message}")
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
                    InetSocketAddress(sourceAddress, sourcePort),
                    InetSocketAddress(destinationAddress, destinationPort),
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
        if (message.isNotBlank()) Log.d(LOG_TAG, message)
    }

    private val logClientHandler = object : CommandClientHandler {
        override fun clearLogs() = Unit
        override fun connected() {
            Log.i(LOG_TAG, "log stream connected")
        }
        override fun disconnected(message: String) {
            if (message.isNotBlank()) Log.i(LOG_TAG, "log stream disconnected: $message")
        }
        override fun initializeClashMode(modeList: StringIterator, currentMode: String) = Unit
        override fun setDefaultLogLevel(level: Int) = Unit
        override fun updateClashMode(newMode: String) = Unit
        override fun writeConnectionEvents(events: ConnectionEvents) = Unit
        override fun writeDNSQuery(query: DnsQuery) = Unit
        override fun writeGroups(groups: OutboundGroupIterator) {
            runCatching {
                var selectedTag: String? = null
                val delays = LinkedHashMap<String, Int>()
                while (groups.hasNext()) {
                    val group = groups.next()
                    val groupTag = group.tag.orEmpty()
                    val sel = group.selected.orEmpty()
                    if (groupTag == "proxy" && sel.isNotBlank()) {
                        selectedTag = sel
                    } else if (selectedTag == null && group.type == "urltest" && sel.isNotBlank()) {
                        selectedTag = sel
                    }
                    val items = group.items
                    while (items != null && items.hasNext()) {
                        val item = items.next()
                        val tag = item.tag.orEmpty()
                        val delay = item.urlTestDelay
                        if (tag.isNotBlank() && delay > 0) {
                            delays[tag] = delay
                        }
                    }
                }
                if (selectedTag != null || delays.isNotEmpty()) {
                    onOutboundStatusUpdated(selectedTag, delays)
                }
            }
        }
        override fun writeLogs(messageList: LogIterator) {
            while (messageList.hasNext()) {
                val entry = messageList.next()
                val msg = entry.message
                if (msg.isNotBlank()) {
                    if (entry.level <= 2) Log.e(LOG_TAG, msg) else Log.i(LOG_TAG, msg)
                }
            }
        }
        override fun writeOutbounds(outbounds: OutboundGroupItemIterator) = Unit
        override fun writeStatus(message: StatusMessage) = Unit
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
        private const val LOG_TAG = "SerenityCore"
        private val INIT_LOCK = Any()

        @Volatile
        private var libboxInitialized: Boolean = false
    }
}
