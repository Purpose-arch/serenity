package com.serenity.vpn.ui.screens

import java.util.Locale

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.config.LanSharingHelper
import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.model.TunStack
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.DialogMiniActionPill
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.icons.SereneIcons

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsConnectionPage(
    settings: AppSettings,
    privateDnsConflict: Boolean,
    installedRuleCount: Int,
    onSelectRouteMode: (RouteMode) -> Unit,
    onSelectIpv6Mode: (Ipv6Mode) -> Unit,
    onSelectMtu: (Int) -> Unit,
    onSelectTunStack: (TunStack) -> Unit,
    onToggleEndpointIndependentNat: () -> Unit,
    onToggleStrictRoute: () -> Unit,
    onToggleFakeIp: () -> Unit,
    onToggleAntiQuic: () -> Unit,
    onToggleTlsFragment: () -> Unit,
    onToggleAutoConnect: () -> Unit,
    onSelectAutoPingMinutes: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleLanSharing: () -> Unit = {},
    onRegenerateLanSharingPassword: () -> Unit = {},
    onOpenCustomRules: () -> Unit = {},
    onToggleAutoCellularMtu: () -> Unit = {},
    onToggleDiagnosticsApi: () -> Unit = {},
    onToggleHevTunnel: () -> Unit = {},
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current

    val routeRuleLabel = stringResource(R.string.settings_route_rule).lowercase(Locale.ROOT)
    val routeGlobalLabel = stringResource(R.string.settings_route_global).lowercase(Locale.ROOT)
    val routeDirectLabel = stringResource(R.string.settings_route_direct).lowercase(Locale.ROOT)
    val routeModeItems = remember(routeRuleLabel, routeGlobalLabel, routeDirectLabel) {
        listOf(
            RouteMode.RULE to routeRuleLabel,
            RouteMode.GLOBAL to routeGlobalLabel,
            RouteMode.DIRECT to routeDirectLabel,
        )
    }

    val autoPingOff = stringResource(R.string.settings_auto_ping_off).lowercase(Locale.ROOT)
    val autoPing1 = stringResource(R.string.settings_auto_ping_min, 1).lowercase(Locale.ROOT)
    val autoPing5 = stringResource(R.string.settings_auto_ping_min, 5).lowercase(Locale.ROOT)
    val autoPing10 = stringResource(R.string.settings_auto_ping_min, 10).lowercase(Locale.ROOT)
    val autoPing30 = stringResource(R.string.settings_auto_ping_min, 30).lowercase(Locale.ROOT)
    val autoPingItems = remember(autoPingOff, autoPing1, autoPing5, autoPing10, autoPing30) {
        listOf(0 to autoPingOff, 1 to autoPing1, 5 to autoPing5, 10 to autoPing10, 30 to autoPing30)
    }

    val ipv6Off = stringResource(R.string.settings_ipv6_off).lowercase(Locale.ROOT)
    val ipv6PreferV4 = stringResource(R.string.settings_ipv6_prefer_v4).lowercase(Locale.ROOT)
    val ipv6Auto = stringResource(R.string.settings_ipv6_auto).lowercase(Locale.ROOT)
    val ipv6On = stringResource(R.string.settings_ipv6_on).lowercase(Locale.ROOT)
    val ipv6Items = remember(ipv6Off, ipv6PreferV4, ipv6Auto, ipv6On) {
        listOf(
            Ipv6Mode.OFF to ipv6Off,
            Ipv6Mode.PREFER_IPV4 to ipv6PreferV4,
            Ipv6Mode.AUTO to ipv6Auto,
            Ipv6Mode.ON to ipv6On,
        )
    }

    val stackAuto = stringResource(R.string.settings_tun_stack_auto).lowercase(Locale.ROOT)
    val stackSystem = stringResource(R.string.settings_tun_stack_system).lowercase(Locale.ROOT)
    val stackMixed = stringResource(R.string.settings_tun_stack_mixed).lowercase(Locale.ROOT)
    val stackGvisor = stringResource(R.string.settings_tun_stack_gvisor).lowercase(Locale.ROOT)
    val tunStackItems = remember(stackAuto, stackSystem, stackMixed, stackGvisor) {
        listOf(
            TunStack.AUTO to stackAuto,
            TunStack.SYSTEM to stackSystem,
            TunStack.MIXED to stackMixed,
            TunStack.GVISOR to stackGvisor,
        )
    }

    val mtuItems = remember {
        listOf(1280 to "1280", 1360 to "1360", 1400 to "1400", 1420 to "1420", 1500 to "1500")
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = SereneTokens.ScreenPaddingH,
            vertical = SereneTokens.ScreenPaddingTop,
        ),
        verticalArrangement = Arrangement.spacedBy(SereneTokens.SectionGap),
    ) {
        item(key = "header") {
            SettingsSubPageHeader(
                title = stringResource(R.string.settings_section_connection),
                onBack = onBack,
            )
        }

        item(key = "routing") {
            SettingsCard {
                SereneLiquidSegmentedControl(
                    items = routeModeItems,
                    selected = settings.routeMode,
                    onSelect = onSelectRouteMode,
                    height = SereneTokens.SegmentedHeight,
                )
                AnimatedVisibility(
                    visible = privateDnsConflict,
                    enter = expandVertically(SereneMotion.ResizeSpring) +
                        fadeIn(tween(180, easing = SereneMotion.FluidSheetEase)),
                    exit = shrinkVertically(SereneMotion.CollapseVerticalTween) +
                        fadeOut(SereneMotion.ExitFadeTween),
                ) {
                    Text(
                        text = stringResource(R.string.settings_private_dns_conflict).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.danger,
                    )
                }
            }
        }

        item(key = "automation") {
            SettingsCard {
                ToggleRow(stringResource(R.string.settings_auto_connect), settings.autoConnectOnLaunch) {
                    onToggleAutoConnect()
                }
                SettingsHairlineDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_auto_ping).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                    SereneLiquidSegmentedControl(
                        items = autoPingItems,
                        selected = settings.autoLatencyCheckMinutes,
                        onSelect = onSelectAutoPingMinutes,
                        height = SereneTokens.SegmentedCompactHeight,
                    )
                }
            }
        }

        item(key = "tunnel_dns") {
            SettingsCard {
                ToggleRow(stringResource(R.string.settings_fakeip), settings.fakeIpEnabled) {
                    onToggleFakeIp()
                }
                SettingsHairlineDivider()
                ToggleRow(stringResource(R.string.settings_anti_quic), settings.antiQuicEnabled) {
                    onToggleAntiQuic()
                }
                SettingsHairlineDivider()
                ToggleRow(stringResource(R.string.settings_tls_fragment), settings.tlsFragmentEnabled) {
                    onToggleTlsFragment()
                }
                SettingsHairlineDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ToggleRow(stringResource(R.string.settings_full_cone_nat), settings.endpointIndependentNat) {
                        onToggleEndpointIndependentNat()
                    }
                    Text(
                        text = stringResource(R.string.settings_full_cone_nat_hint).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                SettingsHairlineDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ToggleRow(stringResource(R.string.settings_strict_route), settings.strictRouteEnabled) {
                        onToggleStrictRoute()
                    }
                    Text(
                        text = stringResource(R.string.settings_strict_route_hint).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                SettingsHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = SereneTokens.IconButtonSize)
                        .sereneClickable {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_VPN_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.settings_system_vpn).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textPrimary,
                    )
                    Icon(
                        imageVector = SereneIcons.ChevronRight,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(SereneTokens.IconInline),
                    )
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    SettingsHairlineDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SereneTokens.IconButtonSize)
                            .sereneClickable {
                                com.serenity.vpn.vpn.TileRequestHelper.requestAddTile(context)
                            },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_add_tile).lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary,
                        )
                        Icon(
                            imageVector = SereneIcons.ChevronRight,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(SereneTokens.IconInline),
                        )
                    }
                }
                SettingsHairlineDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_tun_stack).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                    SereneLiquidSegmentedControl(
                        items = tunStackItems,
                        selected = settings.tunStack,
                        onSelect = onSelectTunStack,
                        height = SereneTokens.SegmentedCompactHeight,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_ipv6).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                    SereneLiquidSegmentedControl(
                        items = ipv6Items,
                        selected = settings.ipv6Mode,
                        onSelect = onSelectIpv6Mode,
                        height = SereneTokens.SegmentedCompactHeight,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_tun_mtu).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                    SereneLiquidSegmentedControl(
                        items = mtuItems,
                        selected = settings.tunMtu,
                        onSelect = onSelectMtu,
                        height = SereneTokens.SegmentedCompactHeight,
                    )
                }
                SettingsHairlineDivider()
                ToggleRow(stringResource(R.string.settings_auto_cellular_mtu), settings.autoCellularMtuEnabled) {
                    onToggleAutoCellularMtu()
                }
                SettingsHairlineDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ToggleRow(stringResource(R.string.settings_diagnostics_api), settings.diagnosticsApiEnabled) {
                        onToggleDiagnosticsApi()
                    }
                    Text(
                        text = stringResource(R.string.settings_diagnostics_api_hint).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                SettingsHairlineDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ToggleRow(stringResource(R.string.settings_hev_tunnel), settings.hevTunnelEnabled) {
                        onToggleHevTunnel()
                    }
                    Text(
                        text = stringResource(R.string.settings_rules_info, installedRuleCount).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                }
            }
        }

        item(key = "custom_rules_lan") {
            SettingsCard(title = stringResource(R.string.settings_section_rules)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = SereneTokens.IconButtonSize)
                        .sereneClickable { onOpenCustomRules() },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.custom_rules_title).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textPrimary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${settings.customRouteRules.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary,
                        )
                        Icon(
                            imageVector = SereneIcons.ChevronRight,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(SereneTokens.IconInline),
                        )
                    }
                }
                SettingsHairlineDivider()
                ToggleRow(stringResource(R.string.settings_lan_sharing), settings.lanSharingEnabled) {
                    onToggleLanSharing()
                }
                Text(
                    text = stringResource(R.string.settings_lan_sharing_hint).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                )
                AnimatedVisibility(
                    visible = settings.lanSharingEnabled &&
                        settings.lanSharingUser.isNotBlank() &&
                        settings.lanSharingPassword.isNotBlank(),
                    enter = expandVertically(SereneMotion.ResizeSpring) +
                        fadeIn(tween(180, easing = SereneMotion.FluidSheetEase)),
                    exit = shrinkVertically(SereneMotion.CollapseVerticalTween) +
                        fadeOut(SereneMotion.ExitFadeTween),
                ) {
                    val localIp = remember(settings.lanSharingEnabled) {
                        LanSharingHelper.getLocalIpv4Address() ?: "0.0.0.0"
                    }
                    val credsSummary = "$localIp:${settings.lanSharingPort} · ${settings.lanSharingUser}:${settings.lanSharingPassword}"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.72f else 0.90f),
                                RoundedCornerShape(com.serenity.vpn.theme.SereneShapes.SmallRadius),
                            )
                            .padding(horizontal = SereneTokens.Space12, vertical = SereneTokens.Space8),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = credsSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textPrimary,
                            modifier = Modifier.weight(1f).padding(end = SereneTokens.Space8),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DialogMiniActionPill(
                                label = stringResource(R.string.action_copy).lowercase(Locale.ROOT),
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clip = ClipData.newPlainText("serenity_lan_socks5", credsSummary).apply {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            description.extras = PersistableBundle().apply {
                                                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                                            }
                                        }
                                    }
                                    cm?.setPrimaryClip(clip)
                                },
                            )
                            DialogMiniActionPill(
                                label = stringResource(R.string.settings_lan_regen).lowercase(Locale.ROOT),
                                accent = palette.accent,
                                active = true,
                                onClick = onRegenerateLanSharingPassword,
                            )
                        }
                    }
                }
            }
        }

        item(key = "shizuku_section") {
            val scope = rememberCoroutineScope()
            val lifecycleOwner = LocalLifecycleOwner.current
            var shizukuStatus by remember(context) {
                mutableStateOf(com.serenity.vpn.vpn.privileged.ShizukuHelper.checkStatus(context))
            }
            val protectedOkMsg = stringResource(R.string.settings_shizuku_protected_ok).lowercase(Locale.ROOT)
            var shizukuNote by remember(context) {
                mutableStateOf<String?>(
                    if (shizukuStatus == com.serenity.vpn.vpn.privileged.ShizukuStatus.READY &&
                        com.serenity.vpn.vpn.privileged.ShizukuHelper.isStabilityAppliedRecently(context)
                    ) {
                        protectedOkMsg
                    } else {
                        null
                    },
                )
            }
            DisposableEffect(lifecycleOwner, context) {
                val applyAuto = { force: Boolean ->
                    scope.launch {
                        com.serenity.vpn.vpn.privileged.ShizukuHelper.applyStabilityIfNeeded(
                            context = context,
                            force = force,
                        ).fold(
                            onSuccess = { applied ->
                                if (applied || com.serenity.vpn.vpn.privileged.ShizukuHelper.isStabilityAppliedRecently(context)) {
                                    shizukuNote = protectedOkMsg
                                }
                            },
                            onFailure = { e -> shizukuNote = e.message?.lowercase(Locale.ROOT) },
                        )
                    }
                }
                val refreshStatus = { forceApply: Boolean ->
                    val next = com.serenity.vpn.vpn.privileged.ShizukuHelper.checkStatus(context)
                    shizukuStatus = next
                    if (next == com.serenity.vpn.vpn.privileged.ShizukuStatus.READY) {
                        applyAuto(forceApply)
                    }
                }
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        refreshStatus(false)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                val unregisterShizuku = com.serenity.vpn.vpn.privileged.ShizukuHelper.registerListeners(
                    onBinderChanged = { refreshStatus(false) },
                    onPermissionResult = { _, grantResult ->
                        refreshStatus(grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED)
                    },
                )
                onDispose {
                    unregisterShizuku()
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }
            val statusLabel = when (shizukuStatus) {
                com.serenity.vpn.vpn.privileged.ShizukuStatus.READY -> stringResource(R.string.settings_shizuku_ready)
                com.serenity.vpn.vpn.privileged.ShizukuStatus.PERMISSION_REQUIRED -> stringResource(R.string.settings_shizuku_perm)
                com.serenity.vpn.vpn.privileged.ShizukuStatus.NOT_RUNNING -> stringResource(R.string.settings_shizuku_not_running)
                com.serenity.vpn.vpn.privileged.ShizukuStatus.NOT_INSTALLED -> stringResource(R.string.settings_shizuku_missing)
            }.lowercase(Locale.ROOT)
            SettingsCard(title = stringResource(R.string.settings_shizuku_title)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (shizukuStatus == com.serenity.vpn.vpn.privileged.ShizukuStatus.READY) {
                            palette.connected
                        } else {
                            palette.textSecondary
                        },
                        modifier = Modifier.padding(end = SereneTokens.Space8),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (shizukuStatus == com.serenity.vpn.vpn.privileged.ShizukuStatus.PERMISSION_REQUIRED) {
                            DialogMiniActionPill(
                                label = stringResource(R.string.settings_shizuku_perm).lowercase(Locale.ROOT),
                                accent = palette.accent,
                                active = true,
                                onClick = {
                                    val requested = com.serenity.vpn.vpn.privileged.ShizukuHelper.requestPermission()
                                    if (!requested) {
                                        val opened = com.serenity.vpn.vpn.privileged.ShizukuHelper.openShizukuApp(context)
                                        if (!opened) {
                                            shizukuNote = "shizuku binder unavailable"
                                        }
                                    }
                                },
                            )
                        } else if (shizukuStatus == com.serenity.vpn.vpn.privileged.ShizukuStatus.NOT_RUNNING) {
                            DialogMiniActionPill(
                                label = "shizuku",
                                accent = palette.accent,
                                active = true,
                                onClick = {
                                    com.serenity.vpn.vpn.privileged.ShizukuHelper.openShizukuApp(context)
                                },
                            )
                        } else if (shizukuStatus == com.serenity.vpn.vpn.privileged.ShizukuStatus.READY) {
                            DialogMiniActionPill(
                                label = stringResource(R.string.settings_shizuku_protect).lowercase(Locale.ROOT),
                                accent = palette.connected,
                                active = true,
                                onClick = {
                                    scope.launch {
                                        com.serenity.vpn.vpn.privileged.ShizukuHelper.applyStabilityIfNeeded(
                                            context = context,
                                            force = true,
                                        ).fold(
                                            onSuccess = { shizukuNote = protectedOkMsg },
                                            onFailure = { e -> shizukuNote = e.message?.lowercase(Locale.ROOT) },
                                        )
                                    }
                                },
                            )
                            DialogMiniActionPill(
                                label = stringResource(R.string.settings_shizuku_diag).lowercase(Locale.ROOT),
                                onClick = {
                                    scope.launch {
                                        com.serenity.vpn.vpn.privileged.ShizukuHelper.querySystemDiag().fold(
                                            onSuccess = { diag ->
                                                shizukuNote = "dns=${diag.privateDnsMode} · lockdown=${diag.lockdownVpn}"
                                            },
                                            onFailure = { e ->
                                                shizukuNote = e.message?.lowercase(Locale.ROOT)
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
                if (!shizukuNote.isNullOrBlank()) {
                    Text(
                        text = shizukuNote.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                    )
                }
            }
        }

        item(key = "plugins_section") {
            val lifecycleOwner = LocalLifecycleOwner.current
            var hevReady by remember {
                mutableStateOf(com.serenity.vpn.vpn.plugin.HevSocks5TunnelBridge.isNativeLibraryLoaded())
            }
            var resolvedPlugins by remember(context) {
                mutableStateOf(com.serenity.vpn.vpn.plugin.ExternalPluginResolver.resolveAll(context))
            }
            DisposableEffect(lifecycleOwner, context) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        hevReady = com.serenity.vpn.vpn.plugin.HevSocks5TunnelBridge.isNativeLibraryLoaded()
                        resolvedPlugins = com.serenity.vpn.vpn.plugin.ExternalPluginResolver.resolveAll(context)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            val builtInLabel = stringResource(R.string.settings_plugins_builtin).lowercase(Locale.ROOT)
            val installedLabel = stringResource(R.string.settings_plugins_installed).lowercase(Locale.ROOT)
            val missingLabel = stringResource(R.string.settings_plugins_missing).lowercase(Locale.ROOT)
            val getLabel = stringResource(R.string.settings_plugins_get).lowercase(Locale.ROOT)
            val openLabel = stringResource(R.string.settings_plugins_open).lowercase(Locale.ROOT)
            val sourceProviderLabel = stringResource(R.string.settings_plugins_source_provider).lowercase(Locale.ROOT)
            val sourceAppLabel = stringResource(R.string.settings_plugins_source_app).lowercase(Locale.ROOT)
            SettingsCard(title = stringResource(R.string.settings_plugins_title)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "hev-socks5-tunnel",
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "socks5 · lwip",
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary,
                        )
                    }
                    Text(
                        text = if (hevReady) builtInLabel else missingLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (hevReady) palette.connected else palette.textSecondary,
                    )
                }
                com.serenity.vpn.vpn.plugin.ExternalPluginCatalog.all.forEach { plugin ->
                    SettingsHairlineDivider()
                    val resolved = resolvedPlugins[plugin.id]
                    val isInstalled = resolved?.isInstalled == true
                    val statusText = when (resolved?.source) {
                        com.serenity.vpn.vpn.plugin.PluginInstallSource.BUNDLED_NATIVE -> builtInLabel
                        com.serenity.vpn.vpn.plugin.PluginInstallSource.EXTERNAL_PROVIDER ->
                            listOfNotNull(sourceProviderLabel, resolved.version).joinToString(" · ")
                        com.serenity.vpn.vpn.plugin.PluginInstallSource.COMPANION_APP ->
                            listOfNotNull(sourceAppLabel, resolved.version ?: installedLabel).joinToString(" · ")
                        else -> missingLabel
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = SereneTokens.Space8),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = plugin.displayName.lowercase(Locale.ROOT),
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "${plugin.supportedProtocols.joinToString(", ")} · $statusText",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isInstalled) palette.connected else palette.textSecondary,
                            )
                        }
                        if (isInstalled && !resolved?.packageName.isNullOrBlank()) {
                            DialogMiniActionPill(
                                label = openLabel,
                                onClick = {
                                    com.serenity.vpn.vpn.plugin.ExternalPluginResolver.openPluginSource(context, plugin)
                                },
                            )
                        } else if (!isInstalled && !plugin.downloadUrl.isNullOrBlank()) {
                            DialogMiniActionPill(
                                label = getLabel,
                                accent = palette.accent,
                                active = true,
                                onClick = {
                                    com.serenity.vpn.vpn.plugin.ExternalPluginResolver.openPluginSource(context, plugin)
                                },
                            )
                        }
                    }
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(SereneTokens.BottomBarClearance))
        }
    }
}
