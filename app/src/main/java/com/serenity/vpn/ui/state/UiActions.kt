package com.serenity.vpn.ui.state

import androidx.compose.runtime.Immutable
import com.serenity.vpn.core.model.AppLanguage
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeDisplaySettings
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.core.model.ThemeMode
import com.serenity.vpn.core.model.ThemePreset

/**
 * Immutable action bundles per screen to replace long lambda parameter lists
 * in MainActivity and improve Compose skipping stability.
 */
@Immutable
data class ServersUiActions(
    val setSelectionMode: (SelectionMode) -> Unit,
    val selectNode: (String) -> Unit,
    val pinGroup: (String?) -> Unit,
    val saveGroup: (NodeGroupRule) -> Unit,
    val deleteGroup: (String) -> Unit,
    val pingNodes: (List<Node>) -> Unit,
)

@Immutable
data class SubscriptionsUiActions(
    val addSubscription: (String, String) -> Unit,
    val refreshSubscription: (Subscription) -> Unit,
    val refreshAll: () -> Unit,
    val updateSubscription: (String, String, String) -> Unit,
    val toggleHwid: (String) -> Unit,
    val deleteSubscription: (String) -> Unit,
)

@Immutable
data class SettingsUiActions(
    val selectRouteMode: (RouteMode) -> Unit,
    val selectThemeMode: (ThemeMode) -> Unit,
    val selectThemePreset: (ThemePreset) -> Unit,
    val toggleLiquidGlass: () -> Unit,
    val selectLanguage: (AppLanguage) -> Unit,
    val selectIpv6Mode: (Ipv6Mode) -> Unit,
    val selectMtu: (Int) -> Unit,
    val toggleFakeIp: () -> Unit,
    val toggleAntiQuic: () -> Unit,
    val toggleTlsFragment: () -> Unit,
    val toggleAutoConnect: () -> Unit,
    val selectAutoPingMinutes: (Int) -> Unit,
    val updateDisplaySettings: (NodeDisplaySettings) -> Unit,
    val toggleBypassPackage: (String) -> Unit,
    val applyRussianBypassPreset: () -> Unit,
    val clearLogs: () -> Unit,
)

fun SerenityStateHolder.serversActions(): ServersUiActions = ServersUiActions(
    setSelectionMode = ::setSelectionMode,
    selectNode = ::selectManualNode,
    pinGroup = ::pinGroup,
    saveGroup = ::saveGroup,
    deleteGroup = ::deleteGroup,
    pingNodes = { target -> pingNodes(target) },
)

fun SerenityStateHolder.subscriptionsActions(): SubscriptionsUiActions = SubscriptionsUiActions(
    addSubscription = ::importSubscription,
    refreshSubscription = ::refreshSubscription,
    refreshAll = ::refreshAllSubscriptions,
    updateSubscription = ::updateSubscription,
    toggleHwid = ::toggleSubHwid,
    deleteSubscription = ::deleteSubscription,
)

fun SerenityStateHolder.settingsActions(): SettingsUiActions = SettingsUiActions(
    selectRouteMode = ::setRouteMode,
    selectThemeMode = ::setThemeMode,
    selectThemePreset = ::setThemePreset,
    toggleLiquidGlass = ::toggleLiquidGlass,
    selectLanguage = ::setLanguage,
    selectIpv6Mode = ::setIpv6Mode,
    selectMtu = ::setTunMtu,
    toggleFakeIp = ::toggleFakeIp,
    toggleAntiQuic = ::toggleAntiQuic,
    toggleTlsFragment = ::toggleTlsFragment,
    toggleAutoConnect = ::toggleAutoConnect,
    selectAutoPingMinutes = ::setAutoLatencyCheckMinutes,
    updateDisplaySettings = ::updateDisplaySettings,
    toggleBypassPackage = ::toggleBypassPackage,
    applyRussianBypassPreset = ::applyRussianBypassPreset,
    clearLogs = lifecycleLog::clear,
)
