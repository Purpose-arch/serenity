package com.serenity.vpn.vpn

import android.util.Log

/**
 * Clean abstraction over `libbox` (`sing-box 1.14+`) so the compiled AAR can be dropped in
 * without changing `SereneVpnService` or UI code.
 */
interface VpnCoreBridge {
    /**
     * Returns `true` only when a real packet-forwarding native core is loaded.
     * Prevents establishing a black-hole `tun0` route when running on [StubVpnCoreBridge].
     */
    val isAvailable: Boolean get() = true

    /**
     * Returns `true` when the native core calls `openTun(TunOptions)` itself (e.g. `libbox`
     * `CommandServer`) so [SereneVpnService] does not pre-establish a competing `tun0`.
     */
    val managesTun: Boolean get() = false

    fun checkConfig(configJson: String): Result<Unit>
    fun start(configJson: String, tunFd: Int): Result<Unit>
    fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit>
    fun stop()
    fun freeOsMemory()
}

/**
 * No-op bridge used until `libbox.aar` is placed into `app/libs/`.
 * Reports [isAvailable] = `false` so [SereneVpnService] refuses to hijack device traffic
 * into an unconnected `tun0` interface.
 */
class StubVpnCoreBridge : VpnCoreBridge {
    override val isAvailable: Boolean = false

    override fun checkConfig(configJson: String): Result<Unit> {
        return Result.failure(IllegalStateException("vpn_core_missing: libbox.aar not bundled"))
    }

    override fun start(configJson: String, tunFd: Int): Result<Unit> = checkConfig(configJson)

    override fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit> {
        Log.w("StubVpnCoreBridge", "selectOutbound($groupTag, $outboundTag) ignored: core unavailable")
        return Result.failure(IllegalStateException("vpn_core_missing: libbox.aar not bundled"))
    }

    override fun stop() = Unit

    override fun freeOsMemory() = Unit
}
