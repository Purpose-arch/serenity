package com.serenity.vpn.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class VpnState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR,
}

enum class NetworkKind {
    WIFI,
    CELLULAR,
    OTHER,
    CAPTIVE_PORTAL,
}

@Serializable
enum class RouteMode {
    RULE,
    GLOBAL,
    DIRECT,
}

@Serializable
enum class Ipv6Mode {
    OFF,
    PREFER_IPV4,
    AUTO,
    ON,
}

@Serializable
enum class TunStack {
    AUTO,
    SYSTEM,
    MIXED,
    GVISOR,
}

@Serializable
enum class PerAppMode {
    ALL,
    BYPASS,
    ALLOW_ONLY,
}

@Serializable
enum class RouteRuleMatchType {
    DOMAIN,
    DOMAIN_SUFFIX,
    DOMAIN_KEYWORD,
    IP_CIDR,
    PACKAGE_NAME,
}

@Serializable
enum class RouteRuleAction {
    PROXY,
    DIRECT,
    BLOCK,
}

@Immutable
@Serializable
data class CustomRouteRule(
    val id: String,
    val enabled: Boolean = true,
    val matchType: RouteRuleMatchType,
    val value: String,
    val action: RouteRuleAction = RouteRuleAction.PROXY,
)

@Immutable
@Serializable
data class RemoteRuleSet(
    val id: String,
    val tag: String,
    val url: String,
    val enabled: Boolean = true,
    val lastUpdatedMs: Long = 0L,
)

@Serializable
enum class ThemeMode {
    AUTO,
    DARK,
    LIGHT,
}

/**
 * Exact theme presets ported from SereneType.
 */
@Serializable
enum class ThemePreset {
    IOS_CLASSIC,
    IOS_26_GLASS,
    GRAPHITE,
    MATERIAL_YOU,
    OLED_PURE,
}

@Serializable
enum class AppLanguage {
    AUTO,
    RU,
    EN,
}

@Serializable
enum class NetworkScope {
    ALL,
    WIFI_ONLY,
    CELLULAR_ONLY,
}

@Serializable
enum class SelectionMode {
    AUTO_URLTEST,
    MANUAL,
    FALLBACK,
}

@Serializable
enum class NodeProtocol {
    VLESS,
    VMESS,
    TROJAN,
    SHADOWSOCKS,
    HYSTERIA2,
    TUIC,
    WIREGUARD,
    ANYTLS,
    AMNEZIAWG,
    SHADOWTLS,
    NAIVE,
    MIERU,
}

@Immutable
@Serializable
data class Node(
    val nodeId: String,
    val subscriptionId: String,
    val tag: String,
    val name: String,
    val protocol: NodeProtocol,
    val transport: String = "",
    val server: String,
    val port: Int,
    val latencyMs: Int? = null,
    val countryCode: String? = null,
    val rawParams: Map<String, String> = emptyMap(),
    val throughputKbps: Int? = null,
    val stabilityPassed: Boolean? = null,
    /** All subscription IDs that currently provide this node (empty falls back to [subscriptionId]). */
    val subscriptionIds: Set<String> = emptySet(),
) {
    val ownerSubscriptionIds: Set<String>
        get() = if (subscriptionIds.isNotEmpty()) subscriptionIds else setOf(subscriptionId)
}

@Immutable
@Serializable
data class Subscription(
    val id: String,
    val title: String,
    val url: String,
    val nodeCount: Int = 0,
    val usedBytes: Long? = null,
    val totalBytes: Long? = null,
    val expireTimestampSec: Long? = null,
    val updateIntervalHours: Int = 12,
    val updatedAtMillis: Long = 0L,
    val requestsHwid: Boolean = false,
    val sendHwidEnabled: Boolean = false,
    val hasProviderRouting: Boolean = false,
    val useProviderRouting: Boolean = false,
)

@Immutable
@Serializable
data class GroupFilter(
    val countries: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val regex: String? = null,
    val protocols: List<NodeProtocol> = emptyList(),
)

@Serializable
enum class GroupKind {
    STATIC,
    DYNAMIC_TOP,
}

@Serializable
enum class DynamicRebuildSchedule(val intervalHours: Int) {
    TWICE_DAILY(12),
    DAILY(24),
    EVERY_3_DAYS(72),
    WEEKLY(168),
}

@Immutable
@Serializable
data class NodeGroupRule(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val sortOrder: Int = 0,
    val networkScope: NetworkScope = NetworkScope.ALL,
    val selectionMode: SelectionMode = SelectionMode.AUTO_URLTEST,
    val urlTestIntervalMinutes: Int = 5,
    val urlTestToleranceMs: Int = 150,
    val include: GroupFilter = GroupFilter(),
    val exclude: GroupFilter = GroupFilter(),
    val manualNodeId: String? = null,
    val selectedSubscriptionIds: List<String> = emptyList(),
    val kind: GroupKind = GroupKind.STATIC,
    val topPercent: Int = 10,
    val rebuildSchedule: DynamicRebuildSchedule = DynamicRebuildSchedule.TWICE_DAILY,
    val dynamicNodeIds: List<String> = emptyList(),
    val lastRebuiltAtMillis: Long = 0L,
    val chainDetourGroupId: String? = null,
)

@Immutable
@Serializable
data class NodeCleanupRule(
    val pattern: String,
    val replacement: String = "",
    val isRegex: Boolean = false,
    val enabled: Boolean = true,
)

@Immutable
@Serializable
data class NodeBadgeRule(
    val match: String,
    val label: String,
    val isRegex: Boolean = false,
    val enabled: Boolean = true,
)

@Immutable
@Serializable
data class NodeDisplaySettings(
    val stripEmojis: Boolean = true,
    val stripNumbers: Boolean = true,
    val stripMultipliers: Boolean = true,
    val removeTokens: String = "",
    val cleanupRules: List<NodeCleanupRule> = DEFAULT_CLEANUP_RULES,
    val showProtocol: Boolean = true,
    val showTransport: Boolean = true,
    val showSecurity: Boolean = false,
    val badgeRules: List<NodeBadgeRule> = DEFAULT_BADGE_RULES,
) {
    companion object {
        val DEFAULT_CLEANUP_RULES: List<NodeCleanupRule> = listOf(
            NodeCleanupRule(pattern = "№{space}{num}"),
            NodeCleanupRule(pattern = "#{space}{num}"),
            NodeCleanupRule(pattern = "{num}x"),
        )
        val DEFAULT_BADGE_RULES: List<NodeBadgeRule> = listOf(
            NodeBadgeRule(match = "gemini", label = "gemini"),
            NodeBadgeRule(match = "✨", label = "gemini"),
            NodeBadgeRule(match = "⭐", label = "gemini"),
        )
    }
}

@Immutable
@Serializable
data class AppSettings(
    val routeMode: RouteMode = RouteMode.RULE,
    val ipv6Mode: Ipv6Mode = Ipv6Mode.PREFER_IPV4,
    val tunMtu: Int = 1400,
    val autoCellularMtuEnabled: Boolean = true,
    val fakeIpEnabled: Boolean = true,
    val antiQuicEnabled: Boolean = true,
    val tlsFragmentEnabled: Boolean = false,
    val tunStack: TunStack = TunStack.MIXED,
    val endpointIndependentNat: Boolean = false,
    val strictRouteEnabled: Boolean = false,
    val diagnosticsApiEnabled: Boolean = false,
    val hevTunnelEnabled: Boolean = false,
    val perAppMode: PerAppMode = PerAppMode.BYPASS,
    val lanSharingEnabled: Boolean = false,
    val lanSharingPort: Int = 10808,
    val lanSharingUser: String = "",
    val lanSharingPassword: String = "",
    val customRouteRules: List<CustomRouteRule> = emptyList(),
    val autoConnectOnLaunch: Boolean = false,
    val autoLatencyCheckMinutes: Int = 0,
    val themeMode: ThemeMode = ThemeMode.AUTO,
    val themePreset: ThemePreset = ThemePreset.IOS_26_GLASS,
    val liquidGlassEnabled: Boolean = true,
    val showSpeedGraph: Boolean = false,
    val language: AppLanguage = AppLanguage.AUTO,
    val display: NodeDisplaySettings = NodeDisplaySettings(),
    val ui: UiCustomizationSettings = UiCustomizationSettings(),
)

/**
 * Per-module UI customization flags (all 13 user-selected improvements default to enabled).
 * Every option can be toggled individually in Settings -> Customize Interface.
 */
@Immutable
@Serializable
data class UiCustomizationSettings(
    // Home
    val showHomeNodePill: Boolean = true,
    val showHomeSpeedStrip: Boolean = true,
    val showHomeRouteCapsule: Boolean = true,
    val hideDuplicateHeaderFlag: Boolean = true,
    // Servers
    val pinServerGroups: Boolean = true,
    val highlightActiveServerCard: Boolean = true,
    val compactServerRows: Boolean = true,
    // Subscriptions
    val useQrIconButton: Boolean = true,
    val showSubsSummary: Boolean = true,
    val showQuotaPercent: Boolean = true,
    val showSubLastSync: Boolean = true,
    // Settings
    val showThemeSwatches: Boolean = true,
    val enableCustomizePage: Boolean = true,
) {
    val enabledCount: Int
        get() = listOf(
            showHomeNodePill,
            showHomeSpeedStrip,
            showHomeRouteCapsule,
            hideDuplicateHeaderFlag,
            pinServerGroups,
            highlightActiveServerCard,
            compactServerRows,
            useQrIconButton,
            showSubsSummary,
            showQuotaPercent,
            showSubLastSync,
            showThemeSwatches,
            enableCustomizePage,
        ).count { it }

    companion object {
        const val TOTAL_OPTIONS: Int = 13
    }
}

