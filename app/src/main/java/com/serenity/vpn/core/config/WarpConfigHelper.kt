package com.serenity.vpn.core.config

/**
 * Opt-in Cloudflare WARP fallback metadata helper (`P1-03`).
 * Never enabled automatically — traffic routed via WARP passes through Cloudflare's network.
 */
data class WarpFallbackSpec(
    val endpointHost: String,
    val endpointPort: Int,
    val mtu: Int,
    val detourTag: String?,
    val privacyNoticeEn: String,
    val privacyNoticeRu: String,
)

object WarpConfigHelper {
    const val DEFAULT_ENDPOINT_HOST = "engage.cloudflareclient.com"
    const val DEFAULT_ENDPOINT_PORT = 2408
    const val DEFAULT_WARP_MTU = 1280

    const val PRIVACY_NOTICE_EN = "opt-in only: traffic routes through cloudflare"
    const val PRIVACY_NOTICE_RU = "только по выбору: трафик идёт через cloudflare"

    fun buildOptInFallbackSpec(
        detourTag: String? = null,
        mtu: Int = DEFAULT_WARP_MTU,
    ): WarpFallbackSpec = WarpFallbackSpec(
        endpointHost = DEFAULT_ENDPOINT_HOST,
        endpointPort = DEFAULT_ENDPOINT_PORT,
        mtu = mtu.coerceIn(1280, 1420),
        detourTag = detourTag?.takeIf { it.isNotBlank() },
        privacyNoticeEn = PRIVACY_NOTICE_EN,
        privacyNoticeRu = PRIVACY_NOTICE_RU,
    )
}
