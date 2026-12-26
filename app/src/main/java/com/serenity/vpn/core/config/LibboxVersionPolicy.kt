package com.serenity.vpn.core.config

/**
 * Feature-gating helper derived from `libbox.lock.json` (`BuildConfig.LIBBOX_TAG`).
 * Automatically enables sing-box 1.15+ config features (`fragment: disorder`, native `sing-tun`)
 * as soon as `sync-libbox-lx.yml` promotes a verified `1.15+` build into `libbox.lock.json`.
 */
object LibboxVersionPolicy {
    private val SEMVER_REGEX = Regex("""^v?(\d+)\.(\d+)""")

    fun parseMajorMinor(tag: String?): Pair<Int, Int>? {
        val cleaned = tag?.trim().orEmpty()
        val match = SEMVER_REGEX.find(cleaned) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        return major to minor
    }

    fun isSingBox115OrNewer(tag: String?): Boolean {
        val (major, minor) = parseMajorMinor(tag) ?: return false
        return major > 1 || (major == 1 && minor >= 15)
    }
}
