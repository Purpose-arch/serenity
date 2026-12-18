package com.serenity.vpn.vpn

/**
 * Clean abstraction over `libbox` (`sing-box 1.14+`) so the compiled AAR can be dropped in
 * without changing `SereneVpnService` or UI code.
 */
interface VpnCoreBridge {
    fun checkConfig(configJson: String): Result<Unit>
    fun start(configJson: String, tunFd: Int): Result<Unit>
    fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit>
    fun stop()
    fun freeOsMemory()
}

/**
 * No-op bridge used until `libbox.aar` is placed into `app/libs/`.
 * Validates non-empty JSON and cleanly manages lifecycle state.
 */
class StubVpnCoreBridge : VpnCoreBridge {
    override fun checkConfig(configJson: String): Result<Unit> {
        return if (configJson.isNotBlank() && configJson.trimStart().startsWith("{")) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalArgumentException("invalid_config_json"))
        }
    }

    override fun start(configJson: String, tunFd: Int): Result<Unit> = checkConfig(configJson)

    override fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit> = Result.success(Unit)

    override fun stop() = Unit

    override fun freeOsMemory() = Unit
}
