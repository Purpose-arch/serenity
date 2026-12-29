package com.serenity.vpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.util.Log
import io.nekohasekai.libbox.BridgeOptions
import io.nekohasekai.libbox.BridgeSession
import io.nekohasekai.libbox.CommandClient
import io.nekohasekai.libbox.CommandClientOptions
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.ExchangeContext
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.NeighborUpdateListener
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
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface as JavaNetworkInterface
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Clean `libbox` (`sing-box-lx 1.14.11-lx.61`) bridge wired directly against the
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
    private val tunLock = Any()

    @Volatile
    private var controlThread: Thread? = null
    private val controlExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "serenity-libbox-ctrl-${threadSeq.incrementAndGet()}").apply {
            isDaemon = true
            controlThread = this
        }
    }
    private val logExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "serenity-libbox-logs-${threadSeq.incrementAndGet()}").apply { isDaemon = true }
    }
    private val dnsExecutor = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "serenity-libbox-dns-${threadSeq.incrementAndGet()}").apply { isDaemon = true }
    }

    private val appContext: Context = vpnService.applicationContext
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(ConnectivityManager::class.java)

    @Volatile
    private var commandServer: CommandServer? = null
    private var logClient: CommandClient? = null
    private val logGeneration = AtomicInteger(0)
    private val lastNetworkResetMs = AtomicLong(0L)
    private val lastScreenOffElapsedMs = AtomicLong(0L)
    private var tunPfd: ParcelFileDescriptor? = null
    private val interfaceLock = Any()

    @Volatile
    private var interfaceCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var currentInterfaceListener: InterfaceUpdateListener? = null

    private data class InterfaceSnapshot(
        val name: String,
        val index: Int,
        val expensive: Boolean,
        val constrained: Boolean,
    )

    private var lastInterfaceSnapshot: InterfaceSnapshot? = null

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
            runCatching { Os.setenv("GOMEMLIMIT", GO_MEM_LIMIT, false) }
                .onFailure { Log.w(LOG_TAG, "GOMEMLIMIT setup failed: ${it.message}") }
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
        // Never hold `lock` during startOrReloadService() because Go calls openTun() on another thread.
        val server: CommandServer
        val overrides: OverrideOptions
        synchronized(lock) {
            val existing = commandServer
            if (existing != null) {
                server = existing
            } else {
                val created = Libbox.newCommandServer(this, this)
                try {
                    created.start()
                } catch (t: Throwable) {
                    runCatching { created.close() }
                    throw t
                }
                commandServer = created
                server = created
            }
            val excluded = buildExcludedPackageList()
            overrides = OverrideOptions().apply {
                autoRedirect = false
                if (excluded.isNotEmpty()) {
                    excludePackage = ListStringIterator(excluded)
                }
            }
        }
        try {
            logSanitizedOutboundSummary(LOG_TAG, configJson)
            server.startOrReloadService(configJson, overrides)
            val staleClient = synchronized(lock) {
                if (commandServer === server) {
                    startLogStreamLocked()
                } else {
                    null
                }
            }
            disconnectClientAsync(staleClient)
        } catch (t: Throwable) {
            if (t is Error) throw t
            Log.e(LOG_TAG, "startOrReloadService failed: ${t.message}", t)
            val staleClient = synchronized(lock) {
                if (commandServer === server) {
                    resetLocked().second
                } else {
                    null
                }
            }
            disconnectClientAsync(staleClient)
            throw t
        }
    }

    private fun startLogStreamLocked(): CommandClient? {
        val stale = takeLogStreamLocked()
        val gen = logGeneration.incrementAndGet()
        val options = CommandClientOptions().apply {
            addCommand(Libbox.CommandLog)
            addCommand(Libbox.CommandGroup)
        }
        val client = Libbox.newCommandClient(logClientHandler, options)
        logClient = client
        executeSafely(logExecutor) {
            if (logGeneration.get() != gen) return@executeSafely
            runCatching { client.connect() }
                .onFailure { Log.w(LOG_TAG, "log stream connect failed: ${it.message}") }
        }
        return stale
    }

    private fun takeLogStreamLocked(): CommandClient? {
        logGeneration.incrementAndGet()
        val client = logClient
        logClient = null
        return client
    }

    private fun disconnectClientAsync(client: CommandClient?) {
        if (client == null) return
        if (logExecutor.isShutdown) {
            runCatching { client.disconnect() }
                .onFailure { Log.w(LOG_TAG, "log stream disconnect failed: ${it.message}") }
            return
        }
        executeSafely(logExecutor) {
            runCatching { client.disconnect() }
                .onFailure { Log.w(LOG_TAG, "log stream disconnect failed: ${it.message}") }
        }
    }

    override fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit> =
        LibboxCommandHelper.selectOutbound(groupTag, outboundTag)

    override fun stop() {
        val (closeFuture, staleClient) = synchronized(lock) {
            resetLocked(returnFuture = true)
        }
        disconnectClientAsync(staleClient)
        // Wait briefly for Go/libbox closeService() + close() so a rapid reconnect never races the old server.
        if (closeFuture != null) {
            runCatching { closeFuture.get(3_000L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                .onFailure { Log.w(LOG_TAG, "server close await timed out or failed: ${it.message}") }
        }
    }

    private fun resetLocked(returnFuture: Boolean = false): Pair<java.util.concurrent.Future<*>?, CommandClient?> {
        currentInterfaceListener = null
        unregisterDefaultInterfaceMonitor()
        synchronized(interfaceLock) {
            lastInterfaceSnapshot = null
        }
        val staleClient = takeLogStreamLocked()
        val server = commandServer
        commandServer = null
        val pfd: ParcelFileDescriptor?
        synchronized(tunLock) {
            pfd = tunPfd
            tunPfd = null
        }
        // Close TUN fd immediately so Android removes the VPN interface without blocking Main Thread.
        runCatching { pfd?.close() }
            .onFailure { Log.w(LOG_TAG, "tunPfd close failed: ${it.message}") }
        if (server == null) return null to staleClient
        val task = Runnable {
            runCatching { server.closeService() }
                .onFailure { Log.w(LOG_TAG, "closeService failed: ${it.message}") }
            runCatching { server.close() }
                .onFailure { Log.w(LOG_TAG, "server.close failed: ${it.message}") }
        }
        if (controlExecutor.isShutdown || Thread.currentThread() === controlThread) {
            // Avoid self-deadlock when stop() is triggered from controlExecutor (e.g. serviceStop()).
            task.run()
            return null to staleClient
        }
        val future = runCatching {
            if (returnFuture) controlExecutor.submit(task) else { controlExecutor.execute(task); null }
        }.getOrElse {
            task.run()
            null
        }
        return future to staleClient
    }

    private fun executeSafely(executor: java.util.concurrent.ExecutorService, block: () -> Unit) {
        if (executor.isShutdown) return
        try {
            executor.execute(block)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // Ignore late callbacks arriving after destroy().
        }
    }

    override fun freeOsMemory() {
        // Never call commandServer?.pause() or System.gc() here: Android sends onTrimMemory(TRIM_MEMORY_BACKGROUND)
        // while the user uses other apps; Go heap is bounded by GOMEMLIMIT.
    }

    fun onScreenStateChanged(screenOn: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!screenOn) {
            lastScreenOffElapsedMs.set(now)
        }
        val server = synchronized(lock) { commandServer } ?: return
        executeSafely(controlExecutor) {
            if (synchronized(lock) { commandServer !== server }) return@executeSafely
            runCatching { server.recordScreenState(screenOn) }
                .onFailure { Log.w(LOG_TAG, "recordScreenState failed: ${it.message}") }
            if (screenOn) {
                runCatching { server.wakeNow() }
                    .onFailure { Log.w(LOG_TAG, "wakeNow failed: ${it.message}") }
                val offAt = lastScreenOffElapsedMs.getAndSet(0L)
                // Avoid tearing down live TCP sockets on brief (<15s) screen unlocks (Android 16/HyperOS Doze mitigation).
                if (offAt in 1 until now && now - offAt >= SCREEN_OFF_REBIND_THRESHOLD_MS) {
                    runCatching { server.rebindStaleEndpoints() }
                        .onFailure { Log.w(LOG_TAG, "rebindStaleEndpoints failed: ${it.message}") }
                }
            }
        }
    }

    fun onNetworkChanged() {
        val now = android.os.SystemClock.elapsedRealtime()
        val prev = lastNetworkResetMs.get()
        if (prev > 0L && now - prev < NETWORK_RESET_COOLDOWN_MS) return
        if (!lastNetworkResetMs.compareAndSet(prev, now)) return
        val server = synchronized(lock) { commandServer } ?: return
        executeSafely(controlExecutor) {
            if (synchronized(lock) { commandServer !== server }) return@executeSafely
            runCatching { server.resetNetwork() }
                .onFailure { Log.w(LOG_TAG, "resetNetwork failed: ${it.message}") }
            runCatching { server.rebindStaleEndpoints() }
                .onFailure { Log.w(LOG_TAG, "rebindStaleEndpoints failed: ${it.message}") }
        }
    }

    fun destroy() {
        stop()
        controlExecutor.shutdown()
        logExecutor.shutdown()
        dnsExecutor.shutdown()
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
            if (runCatching { builder.addAddress(p.address(), p.prefix()) }.isSuccess) {
                runCatching { InetAddress.getByName(p.address()) }.getOrNull()?.let(addedAddresses::add)
            }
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

        val includePackages = LinkedHashSet<String>()
        val optInclude = options.includePackage
        while (optInclude != null && optInclude.hasNext()) {
            val pkg = optInclude.next()
            if (pkg.isNotBlank() && pkg != appContext.packageName) {
                includePackages.add(pkg)
            }
        }

        val appliedMode: String
        val appliedCount: Int
        if (includePackages.isNotEmpty()) {
            // Android VpnService allows either allowed OR disallowed applications, never both.
            for (pkg in includePackages) {
                runCatching { builder.addAllowedApplication(pkg) }
                    .onFailure { Log.w(LOG_TAG, "addAllowedApplication($pkg) failed: ${it.message}") }
            }
            appliedMode = "include"
            appliedCount = includePackages.size
        } else {
            val allExcluded = LinkedHashSet(buildExcludedPackageList())
            val optExclude = options.excludePackage
            while (optExclude != null && optExclude.hasNext()) {
                val pkg = optExclude.next()
                if (pkg.isNotBlank()) allExcluded.add(pkg)
            }
            for (pkg in allExcluded) {
                runCatching { builder.addDisallowedApplication(pkg) }
                    .onFailure { Log.w(LOG_TAG, "addDisallowedApplication($pkg) failed: ${it.message}") }
            }
            appliedMode = "exclude"
            appliedCount = allExcluded.size
        }

        val pfd = builder.establish() ?: run {
            Log.w(LOG_TAG, "builder.establish() returned null, retrying once after 250ms")
            runCatching { Thread.sleep(250L) }
            builder.establish()
        } ?: throw IllegalStateException("VpnService.Builder.establish() returned null")

        connectivityManager?.let { cm ->
            AndroidNetworkHelper.findUnderlyingNetwork(cm)?.let { net ->
                runCatching { vpnService.setUnderlyingNetworks(arrayOf(net)) }
            }
        }

        synchronized(tunLock) {
            runCatching { tunPfd?.close() }
            tunPfd = pfd
        }
        Log.i(LOG_TAG, "openTun ok fd=${pfd.fd} mtu=${options.mtu} ipv6=$hasIpv6Address $appliedMode=$appliedCount")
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
        synchronized(interfaceLock) {
            lastInterfaceSnapshot = null
        }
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
            synchronized(interfaceLock) {
                cm.registerNetworkCallback(request, callback)
                interfaceCallback = callback
            }
        }
    }

    private fun pushCurrentDefaultInterface(
        cm: ConnectivityManager,
        listener: InterfaceUpdateListener,
        network: Network?,
    ) {
        if (network == null) {
            val emptySnap = InterfaceSnapshot("", -1, false, false)
            val changed = synchronized(interfaceLock) {
                if (lastInterfaceSnapshot == emptySnap) false else {
                    lastInterfaceSnapshot = emptySnap
                    true
                }
            }
            if (changed) {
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
        val ifIndex = if (ifName.isNotEmpty()) {
            runCatching { JavaNetworkInterface.getByName(ifName)?.index ?: -1 }
                .getOrDefault(-1)
                .let { if (it >= 0) it else AndroidNetworkHelper.readSysfsIfIndex(ifName) }
        } else {
            -1
        }
        val expensive = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
        val constrained = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED) == false
        val snapshot = InterfaceSnapshot(ifName, ifIndex, expensive, constrained)
        val prevSnapshot = synchronized(interfaceLock) {
            val prev = lastInterfaceSnapshot
            if (snapshot == prev) return
            lastInterfaceSnapshot = snapshot
            prev
        }
        runCatching { vpnService.setUnderlyingNetworks(arrayOf(network)) }
        Log.i(LOG_TAG, "defaultInterface=$ifName index=$ifIndex expensive=$expensive constrained=$constrained")
        listener.updateDefaultInterface(ifName, ifIndex, expensive, constrained)
        if (prevSnapshot != null && prevSnapshot.name.isNotEmpty() && prevSnapshot.name != ifName) {
            // Drop sockets still bound to the previous interface (e.g. wlan0 -> rmnet_data1).
            onNetworkChanged()
        }
    }

    private fun unregisterDefaultInterfaceMonitor() {
        val cb = synchronized(interfaceLock) {
            val existing = interfaceCallback
            interfaceCallback = null
            existing
        } ?: return
        runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
            .onFailure { Log.w(LOG_TAG, "unregisterNetworkCallback failed: ${it.message}") }
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        if (currentInterfaceListener === listener) {
            currentInterfaceListener = null
        }
        synchronized(interfaceLock) {
            lastInterfaceSnapshot = null
        }
        unregisterDefaultInterfaceMonitor()
    }

    override fun getInterfaces(): NetworkInterfaceIterator =
        ListNetworkInterfaceIterator(
            AndroidNetworkHelper.collectPhysicalInterfaces(connectivityManager) { ListStringIterator(it) },
        )

    override fun includeAllNetworks(): Boolean = false

    override fun clearDNSCache() = Unit

    override fun localDNSTransport(): LocalDNSTransport = object : LocalDNSTransport {
        override fun raw(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        override fun exchange(ctx: ExchangeContext, message: ByteArray) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                ctx.errnoCode(OsConstants.ENOSYS)
                return
            }
            val signal = android.os.CancellationSignal()
            runCatching {
                ctx.onCancel(io.nekohasekai.libbox.Func { signal.cancel() })
            }
            val underlying = connectivityManager?.let { AndroidNetworkHelper.findUnderlyingNetwork(it) }
            try {
                android.net.DnsResolver.getInstance().rawQuery(
                    underlying,
                    message,
                    android.net.DnsResolver.FLAG_EMPTY,
                    dnsExecutor,
                    signal,
                    object : android.net.DnsResolver.Callback<ByteArray> {
                        override fun onAnswer(answer: ByteArray, rcode: Int) {
                            if (rcode == 0 || answer.isNotEmpty()) {
                                ctx.rawSuccess(answer)
                            } else {
                                ctx.errorCode(rcode)
                            }
                        }

                        override fun onError(error: android.net.DnsResolver.DnsException) {
                            val cause = error.cause
                            if (cause is android.system.ErrnoException) {
                                ctx.errnoCode(cause.errno)
                            } else {
                                Log.w(LOG_TAG, "DnsResolver rawQuery failed: ${error.message}")
                                ctx.errnoCode(OsConstants.EIO)
                            }
                        }
                    },
                )
            } catch (t: Throwable) {
                Log.w(LOG_TAG, "DnsResolver rawQuery dispatch failed: ${t.message}")
                ctx.errnoCode(OsConstants.EIO)
            }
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
                    try {
                        underlying.getAllByName(cleanDomain)
                    } catch (uhe: UnknownHostException) {
                        throw uhe
                    } catch (t: Throwable) {
                        Log.w(LOG_TAG, "underlying DNS failed for $cleanDomain (${t.message}), falling back to system")
                        InetAddress.getAllByName(cleanDomain)
                    }
                } else {
                    InetAddress.getAllByName(cleanDomain)
                }
                if (resolved.isEmpty()) {
                    ctx.errorCode(3)
                    return
                }
                val filtered = when (network) {
                    "ip4" -> resolved.filterIsInstance<Inet4Address>()
                    "ip6" -> resolved.filterIsInstance<java.net.Inet6Address>()
                    else -> resolved.toList()
                }
                val ips = filtered.mapNotNull { it.hostAddress?.substringBefore('%') }
                if (ips.isEmpty()) {
                    // Domain exists for another address family: reply NOERROR/empty (NODATA) instead of NXDOMAIN.
                    ctx.success("")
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
        executeSafely(controlExecutor) { stop() }
    }
    override fun triggerNativeCrash() = Unit
    override fun writeDebugMessage(message: String) {
        val clean = stripAnsi(message)
        if (clean.isNotBlank()) Log.d(LOG_TAG, clean)
    }

    private val logClientHandler = createLibboxLogClientHandler(LOG_TAG, onOutboundStatusUpdated)

    companion object {
        private const val LOG_TAG = "SerenityCore"
        private const val GO_MEM_LIMIT = "96MiB"
        private const val NETWORK_RESET_COOLDOWN_MS = 600L
        private const val SCREEN_OFF_REBIND_THRESHOLD_MS = 15_000L
        private val INIT_LOCK = Any()
        private val threadSeq = AtomicInteger(0)

        internal fun stripAnsi(raw: String): String = stripLibboxAnsi(raw)

        @Volatile
        private var libboxInitialized: Boolean = false
    }
}
