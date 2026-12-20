package com.serenity.vpn.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.serenity.vpn.BuildConfig
import com.serenity.vpn.R
import com.serenity.vpn.core.model.AppLanguage
import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeDisplaySettings
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.model.ThemeMode
import com.serenity.vpn.core.model.ThemePreset
import com.serenity.vpn.core.rules.RuleSetValidator
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.theme.resolveSerenePalette
import com.serenity.vpn.ui.components.AppBypassDialog
import com.serenity.vpn.ui.components.LogsDialog
import com.serenity.vpn.ui.components.NodeDisplayRulesDialog
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SmoothRollingText
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

@Composable
fun SettingsScreen(
    settings: AppSettings,
    bypassPackages: Set<String>,
    privateDnsConflict: Boolean,
    onSelectRouteMode: (RouteMode) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectThemePreset: (ThemePreset) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectIpv6Mode: (Ipv6Mode) -> Unit,
    onSelectMtu: (Int) -> Unit,
    onToggleFakeIp: () -> Unit,
    onToggleAntiQuic: () -> Unit,
    onToggleTlsFragment: () -> Unit,
    onToggleAutoConnect: () -> Unit,
    onSelectAutoPingMinutes: (Int) -> Unit,
    onUpdateDisplaySettings: (NodeDisplaySettings) -> Unit,
    onToggleBypassPackage: (String) -> Unit,
    onApplyRussianBypassPreset: () -> Unit,
    modifier: Modifier = Modifier,
    sampleNodes: List<Node> = emptyList(),
    logEntries: List<String> = emptyList(),
    logEntriesFlow: kotlinx.coroutines.flow.StateFlow<List<String>>? = null,
    onClearLogs: () -> Unit = {},
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current
    val isSystemDark = isSystemInDarkTheme()
    var showBypassDialog by remember { mutableStateOf(false) }
    var bypassRowBounds by remember { mutableStateOf<Rect?>(null) }
    var showDisplayDialog by remember { mutableStateOf(false) }
    var displayRowBounds by remember { mutableStateOf<Rect?>(null) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var logsRowBounds by remember { mutableStateOf<Rect?>(null) }

    val effectiveDark = when (settings.themeMode) {
        ThemeMode.AUTO -> isSystemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isBatteryUnrestricted by remember(context) {
        mutableStateOf(
            runCatching {
                val pm = context.getSystemService(PowerManager::class.java)
                pm?.isIgnoringBatteryOptimizations(context.packageName) == true
            }.getOrDefault(false),
        )
    }
    var resumeTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var installedRuleCount by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
                isBatteryUnrestricted = runCatching {
                    val pm = context.getSystemService(PowerManager::class.java)
                    pm?.isIgnoringBatteryOptimizations(context.packageName) == true
                }.getOrDefault(false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    androidx.compose.runtime.LaunchedEffect(context, resumeTick) {
        installedRuleCount = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val rulesDir = java.io.File(context.filesDir, "rules")
            RuleSetValidator.BUNDLED_RULE_SETS.count { name ->
                RuleSetValidator.isValidSrsFile(java.io.File(rulesDir, name))
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = SereneTokens.ScreenPaddingH,
            vertical = SereneTokens.ScreenPaddingTop,
        ),
        verticalArrangement = Arrangement.spacedBy(SereneTokens.ItemGap),
    ) {
        item(key = "settings_body") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(SereneTokens.ItemGap),
            ) {
        // Unified header bar matching every other tab
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SereneTokens.HeaderHeight)
                .padding(horizontal = SereneTokens.HeaderTitleInset),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.tab_settings).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
        }

        // Theme brightness (locked to dark for OLED Pure & Graphite)
        val brightnessLocked = settings.themePreset == ThemePreset.GRAPHITE || settings.themePreset == ThemePreset.OLED_PURE
        val themeAutoLabel = stringResource(R.string.settings_theme_auto).lowercase()
        val themeDarkLabel = stringResource(R.string.settings_theme_dark).lowercase()
        val themeLightLabel = stringResource(R.string.settings_theme_light).lowercase()
        val themeModeItems = remember(themeAutoLabel, themeDarkLabel, themeLightLabel) {
            listOf(
                ThemeMode.AUTO to themeAutoLabel,
                ThemeMode.DARK to themeDarkLabel,
                ThemeMode.LIGHT to themeLightLabel,
            )
        }
        SettingsCard(
            title = stringResource(R.string.settings_theme),
        ) {
            SereneLiquidSegmentedControl(
                items = themeModeItems,
                selected = if (brightnessLocked) ThemeMode.DARK else settings.themeMode,
                onSelect = onSelectThemeMode,
                height = SereneTokens.SegmentedHeight,
                enabled = !brightnessLocked,
            )
        }

        // Expressive grouped list of exact SereneType theme presets
        val previewPalettes = remember(context, effectiveDark) {
            ThemePreset.entries.associateWith { preset ->
                resolveSerenePalette(context, preset, effectiveDark)
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
        ) {
            val presets = ThemePreset.entries
            presets.forEachIndexed { index, preset ->
                val active = settings.themePreset == preset
                val preview = previewPalettes.getValue(preset)
                val rowShape = SereneShapes.expressiveGroupShape(index, presets.size)
                val rowBg by animateColorAsState(
                    targetValue = if (active) palette.accentSoft else palette.surfaceRow,
                    animationSpec = SereneMotion.ColorTween,
                    label = "ThemeRowBg",
                )
                val label = when (preset) {
                    ThemePreset.IOS_CLASSIC -> stringResource(R.string.theme_ios_classic)
                    ThemePreset.IOS_26_GLASS -> stringResource(R.string.theme_ios_26)
                    ThemePreset.GRAPHITE -> stringResource(R.string.theme_graphite)
                    ThemePreset.MATERIAL_YOU -> stringResource(R.string.theme_material_you)
                    ThemePreset.OLED_PURE -> stringResource(R.string.theme_oled_pure)
                }.lowercase()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
                        .semantics {
                            role = Role.RadioButton
                            selected = active
                        }
                        .sereneTactileCapsule(
                            shape = rowShape,
                            pressScale = 1.015f,
                            maxDragDp = 3f,
                            glowColor = preview.accent,
                            glowAlpha = 0.14f,
                        )
                        .sereneRowSurface(
                            shape = rowShape,
                            fillColor = rowBg,
                            borderColor = if (active) palette.accent.copy(alpha = 0.45f) else Color.Transparent,
                            borderWidth = 0.75.dp,
                        )
                        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { onSelectThemePreset(preset) }
                        .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.RowPaddingV),
                    horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val swatches = remember(preview) { listOf(preview.background, preview.surfaceRow, preview.accent) }
                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                        swatches.forEach { swatch ->
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(0.8.dp, palette.rimTop, CircleShape),
                            )
                        }
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) palette.accent else palette.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    AnimatedVisibility(
                        visible = active,
                        enter = scaleIn(
                            SereneMotion.SpatialFast,
                        ) + fadeIn(tween(160, easing = SereneMotion.FluidSheetEase)),
                        exit = scaleOut(SereneMotion.ExitPopScaleTween, targetScale = 0.72f) + fadeOut(SereneMotion.ExitPopFadeTween),
                    ) {
                        Icon(
                            imageVector = SereneIcons.Check,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(SereneTokens.IconInline),
                        )
                    }
                }
            }
        }

        // Language
        val langAutoLabel = stringResource(R.string.settings_lang_auto).lowercase()
        val langRuLabel = stringResource(R.string.settings_lang_ru).lowercase()
        val langEnLabel = stringResource(R.string.settings_lang_en).lowercase()
        val languageItems = remember(langAutoLabel, langRuLabel, langEnLabel) {
            listOf(
                AppLanguage.AUTO to langAutoLabel,
                AppLanguage.RU to langRuLabel,
                AppLanguage.EN to langEnLabel,
            )
        }
        SettingsCard(
            title = stringResource(R.string.settings_language),
        ) {
            SereneLiquidSegmentedControl(
                items = languageItems,
                selected = settings.language,
                onSelect = onSelectLanguage,
                height = SereneTokens.SegmentedHeight,
            )
        }

        // Routing
        val routeRuleLabel = stringResource(R.string.settings_route_rule).lowercase()
        val routeGlobalLabel = stringResource(R.string.settings_route_global).lowercase()
        val routeDirectLabel = stringResource(R.string.settings_route_direct).lowercase()
        val routeModeItems = remember(routeRuleLabel, routeGlobalLabel, routeDirectLabel) {
            listOf(
                RouteMode.RULE to routeRuleLabel,
                RouteMode.GLOBAL to routeGlobalLabel,
                RouteMode.DIRECT to routeDirectLabel,
            )
        }
        SettingsCard(
            title = stringResource(R.string.settings_routing),
        ) {
            SereneLiquidSegmentedControl(
                items = routeModeItems,
                selected = settings.routeMode,
                onSelect = onSelectRouteMode,
                height = SereneTokens.SegmentedHeight,
            )
            AnimatedVisibility(
                visible = privateDnsConflict,
                enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180, easing = SereneMotion.FluidSheetEase)),
                exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
            ) {
                Text(
                    text = stringResource(R.string.settings_private_dns_conflict).lowercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.danger,
                )
            }
        }

        // Network & DNS
        val autoPingOff = stringResource(R.string.settings_auto_ping_off).lowercase()
        val autoPing1 = stringResource(R.string.settings_auto_ping_min, 1).lowercase()
        val autoPing5 = stringResource(R.string.settings_auto_ping_min, 5).lowercase()
        val autoPing10 = stringResource(R.string.settings_auto_ping_min, 10).lowercase()
        val autoPing30 = stringResource(R.string.settings_auto_ping_min, 30).lowercase()
        val autoPingItems = remember(autoPingOff, autoPing1, autoPing5, autoPing10, autoPing30) {
            listOf(0 to autoPingOff, 1 to autoPing1, 5 to autoPing5, 10 to autoPing10, 30 to autoPing30)
        }
        val ipv6Off = stringResource(R.string.settings_ipv6_off).lowercase()
        val ipv6PreferV4 = stringResource(R.string.settings_ipv6_prefer_v4).lowercase()
        val ipv6Auto = stringResource(R.string.settings_ipv6_auto).lowercase()
        val ipv6On = stringResource(R.string.settings_ipv6_on).lowercase()
        val ipv6Items = remember(ipv6Off, ipv6PreferV4, ipv6Auto, ipv6On) {
            listOf(
                Ipv6Mode.OFF to ipv6Off,
                Ipv6Mode.PREFER_IPV4 to ipv6PreferV4,
                Ipv6Mode.AUTO to ipv6Auto,
                Ipv6Mode.ON to ipv6On,
            )
        }
        val mtuItems = remember {
            listOf(1280 to "1280", 1360 to "1360", 1400 to "1400", 1420 to "1420", 1500 to "1500")
        }
        SettingsCard(
            title = stringResource(R.string.settings_network_dns),
        ) {
            ToggleRow(stringResource(R.string.settings_fakeip), settings.fakeIpEnabled) { onToggleFakeIp() }
            SettingsHairlineDivider()
            ToggleRow(stringResource(R.string.settings_anti_quic), settings.antiQuicEnabled) { onToggleAntiQuic() }
            SettingsHairlineDivider()
            ToggleRow(stringResource(R.string.settings_tls_fragment), settings.tlsFragmentEnabled) { onToggleTlsFragment() }
            SettingsHairlineDivider()
            ToggleRow(stringResource(R.string.settings_auto_connect), settings.autoConnectOnLaunch) { onToggleAutoConnect() }
            SettingsHairlineDivider()
            Text(
                text = stringResource(R.string.settings_auto_ping).lowercase(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
            )
            SereneLiquidSegmentedControl(
                items = autoPingItems,
                selected = settings.autoLatencyCheckMinutes,
                onSelect = onSelectAutoPingMinutes,
                height = SereneTokens.SegmentedCompactHeight,
            )
            Text(
                text = stringResource(R.string.settings_ipv6).lowercase(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
            )
            SereneLiquidSegmentedControl(
                items = ipv6Items,
                selected = settings.ipv6Mode,
                onSelect = onSelectIpv6Mode,
                height = SereneTokens.SegmentedCompactHeight,
            )
            Text(
                text = stringResource(R.string.settings_tun_mtu).lowercase(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
            )
            SereneLiquidSegmentedControl(
                items = mtuItems,
                selected = settings.tunMtu,
                onSelect = onSelectMtu,
                height = SereneTokens.SegmentedCompactHeight,
            )
            Text(
                text = stringResource(R.string.settings_rules_info, installedRuleCount).lowercase(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
            )
        }

        // Bypass & keep-alive
        Column(
            verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
        ) {
            val groupCount = if (isBatteryUnrestricted) 2 else 3
            SettingsNavRow(
                icon = SereneIcons.Servers,
                label = stringResource(R.string.settings_display_rules),
                shape = SereneShapes.expressiveGroupShape(0, groupCount),
                badgeCount = "${settings.display.badgeRules.size}",
                modifier = Modifier.onGloballyPositioned { coords ->
                    displayRowBounds = coords.boundsInRoot()
                },
                onClick = { showDisplayDialog = true },
            )

            SettingsNavRow(
                icon = SereneIcons.Apps,
                label = stringResource(R.string.settings_app_exclusions),
                shape = SereneShapes.expressiveGroupShape(1, groupCount),
                badgeCount = "${bypassPackages.size}",
                modifier = Modifier.onGloballyPositioned { coords ->
                    bypassRowBounds = coords.boundsInRoot()
                },
                onClick = { showBypassDialog = true },
            )

            AnimatedVisibility(
                visible = !isBatteryUnrestricted,
                enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(200)),
                exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
            ) {
                val batteryShape = SereneShapes.expressiveGroupShape(groupCount - 1, groupCount)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
                        .sereneTactileCapsule(
                            shape = batteryShape,
                            pressScale = 1.015f,
                            maxDragDp = 3f,
                            glowColor = palette.warning,
                            glowAlpha = 0.14f,
                        )
                        .sereneRowSurface(
                            shape = batteryShape,
                            fillColor = palette.surfaceRow,
                        )
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            }
                        }
                        .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.RowPaddingV),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = SereneIcons.Battery,
                            contentDescription = null,
                            tint = palette.warning,
                            modifier = Modifier.size(SereneTokens.IconRow),
                        )
                        SmoothRollingText(
                            text = stringResource(R.string.settings_battery_disable).lowercase(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary,
                            coalesceMs = 40L,
                        )
                    }
                    Icon(
                        imageVector = SereneIcons.ChevronRight,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(SereneTokens.IconInline),
                    )
                }
            }
        }

        // Diagnostics & About
        Column(
            verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
        ) {
            SettingsNavRow(
                icon = SereneIcons.Document,
                label = stringResource(R.string.settings_logs),
                shape = SereneShapes.expressiveGroupShape(0, 2),
                modifier = Modifier.onGloballyPositioned { coords ->
                    logsRowBounds = coords.boundsInRoot()
                },
                onClick = { showLogsDialog = true },
            )

            val versionShape = SereneShapes.expressiveGroupShape(1, 2)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
                    .sereneRowSurface(
                        shape = versionShape,
                        fillColor = palette.surfaceRow,
                    )
                    .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.RowPaddingV),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                ) {
                    Icon(
                        imageVector = SereneIcons.Info,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(SereneTokens.IconRow),
                    )
                    Text(
                        text = stringResource(R.string.settings_version).lowercase(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textPrimary,
                    )
                }
                Text(
                    text = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                )
            }
        }

                Spacer(modifier = Modifier.height(SereneTokens.BottomBarClearance))
            }
        }
    }

    if (showDisplayDialog) {
        NodeDisplayRulesDialog(
            initial = settings.display,
            sampleNodes = sampleNodes,
            anchorBoundsInRoot = displayRowBounds,
            onDismiss = { showDisplayDialog = false },
            onSave = onUpdateDisplaySettings,
        )
    }

    if (showBypassDialog) {
        AppBypassDialog(
            selectedPackages = bypassPackages,
            onTogglePackage = onToggleBypassPackage,
            onApplyRussianPreset = onApplyRussianBypassPreset,
            anchorBoundsInRoot = bypassRowBounds,
            onDismiss = { showBypassDialog = false },
        )
    }

    if (showLogsDialog) {
        val activeLogEntries by (logEntriesFlow?.collectAsState()
            ?: remember(logEntries) { androidx.compose.runtime.mutableStateOf(logEntries) })
        LogsDialog(
            entries = activeLogEntries,
            anchorBoundsInRoot = logsRowBounds,
            onClear = onClearLogs,
            onDismiss = { showLogsDialog = false },
        )
    }
}
