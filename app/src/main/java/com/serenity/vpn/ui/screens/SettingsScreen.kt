package com.serenity.vpn.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import com.serenity.vpn.ui.components.AppBypassDialog
import com.serenity.vpn.ui.components.LogsDialog
import com.serenity.vpn.ui.components.NodeDisplayRulesDialog
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SmoothRollingText
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

private enum class SettingsPage {
    HUB,
    APPEARANCE,
    CONNECTION,
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    bypassPackages: Set<String>,
    privateDnsConflict: Boolean,
    onSelectRouteMode: (RouteMode) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectThemePreset: (ThemePreset) -> Unit,
    onToggleLiquidGlass: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectIpv6Mode: (Ipv6Mode) -> Unit,
    onSelectMtu: (Int) -> Unit,
    onSelectTunStack: (com.serenity.vpn.core.model.TunStack) -> Unit = {},
    onToggleEndpointIndependentNat: () -> Unit = {},
    onToggleStrictRoute: () -> Unit = {},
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
    logEntriesFlow: StateFlow<List<String>>? = null,
    onClearLogs: () -> Unit = {},
    onSelectPerAppMode: (com.serenity.vpn.core.model.PerAppMode) -> Unit = {},
    onImportBypassPackages: (Set<String>) -> Unit = {},
    onSaveCustomRouteRules: (List<com.serenity.vpn.core.model.CustomRouteRule>) -> Unit = {},
    onToggleLanSharing: () -> Unit = {},
    onRegenerateLanSharingPassword: () -> Unit = {},
    onExportFullBackup: () -> String = { "" },
    onImportFullBackup: (String) -> Result<Int> = { Result.success(0) },
    onToggleAutoCellularMtu: () -> Unit = {},
    onToggleDiagnosticsApi: () -> Unit = {},
    onToggleHevTunnel: () -> Unit = {},
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current

    var activePage by remember { mutableStateOf(SettingsPage.HUB) }
    var showBypassDialog by remember { mutableStateOf(false) }
    var bypassRowBounds by remember { mutableStateOf<Rect?>(null) }
    var showDisplayDialog by remember { mutableStateOf(false) }
    var displayRowBounds by remember { mutableStateOf<Rect?>(null) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var logsRowBounds by remember { mutableStateOf<Rect?>(null) }
    var showActiveConnections by remember { mutableStateOf(false) }
    var showWebDavDialog by remember { mutableStateOf(false) }
    var showCustomRulesDialog by remember { mutableStateOf(false) }

    val predictiveBackProgress = remember { mutableFloatStateOf(0f) }

    androidx.activity.compose.PredictiveBackHandler(enabled = activePage != SettingsPage.HUB) { progress ->
        try {
            progress.collect { backEvent ->
                predictiveBackProgress.floatValue = backEvent.progress
            }
            predictiveBackProgress.floatValue = 0f
            activePage = SettingsPage.HUB
        } catch (e: kotlinx.coroutines.CancellationException) {
            predictiveBackProgress.floatValue = 0f
        }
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
    var resumeTick by remember { mutableIntStateOf(0) }
    var installedRuleCount by remember { mutableIntStateOf(0) }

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

    LaunchedEffect(context, resumeTick) {
        installedRuleCount = withContext(Dispatchers.IO) {
            val rulesDir = File(context.filesDir, "rules")
            RuleSetValidator.BUNDLED_RULE_SETS.count { name ->
                RuleSetValidator.isValidSrsFile(File(rulesDir, name))
            }
        }
    }

    AnimatedContent(
        targetState = activePage,
        transitionSpec = {
            val forward = targetState != SettingsPage.HUB
            if (forward) {
                (slideInHorizontally(
                    androidx.compose.animation.core.spring(dampingRatio = 0.88f, stiffness = 360f),
                ) { it / 3 } + fadeIn(tween(220, easing = SereneMotion.ButterEase))) togetherWith
                    (slideOutHorizontally(
                        androidx.compose.animation.core.spring(dampingRatio = 0.90f, stiffness = 380f),
                    ) { -it / 5 } + fadeOut(tween(150)))
            } else {
                (slideInHorizontally(
                    androidx.compose.animation.core.spring(dampingRatio = 0.88f, stiffness = 360f),
                ) { -it / 5 } + fadeIn(tween(200, easing = SereneMotion.ButterEase))) togetherWith
                    (slideOutHorizontally(
                        androidx.compose.animation.core.spring(dampingRatio = 0.90f, stiffness = 380f),
                    ) { it / 3 } + fadeOut(tween(140)))
            }
        },
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = predictiveBackProgress.floatValue
                if (activePage != SettingsPage.HUB && p > 0f) {
                    val scale = 1f - p * 0.045f
                    scaleX = scale
                    scaleY = scale
                    translationX = p * size.width * 0.14f
                    alpha = 1f - p * 0.18f
                }
            },
        label = "SettingsSubPageNav",
    ) { page ->
        when (page) {
            SettingsPage.APPEARANCE -> SettingsAppearancePage(
                settings = settings,
                onSelectThemeMode = onSelectThemeMode,
                onSelectThemePreset = onSelectThemePreset,
                onToggleLiquidGlass = onToggleLiquidGlass,
                onSelectLanguage = onSelectLanguage,
                onBack = { activePage = SettingsPage.HUB },
            )
            SettingsPage.CONNECTION -> SettingsConnectionPage(
                settings = settings,
                privateDnsConflict = privateDnsConflict,
                installedRuleCount = installedRuleCount,
                onSelectRouteMode = onSelectRouteMode,
                onSelectIpv6Mode = onSelectIpv6Mode,
                onSelectMtu = onSelectMtu,
                onSelectTunStack = onSelectTunStack,
                onToggleEndpointIndependentNat = onToggleEndpointIndependentNat,
                onToggleStrictRoute = onToggleStrictRoute,
                onToggleFakeIp = onToggleFakeIp,
                onToggleAntiQuic = onToggleAntiQuic,
                onToggleTlsFragment = onToggleTlsFragment,
                onToggleAutoConnect = onToggleAutoConnect,
                onSelectAutoPingMinutes = onSelectAutoPingMinutes,
                onToggleLanSharing = onToggleLanSharing,
                onRegenerateLanSharingPassword = onRegenerateLanSharingPassword,
                onOpenCustomRules = { showCustomRulesDialog = true },
                onToggleAutoCellularMtu = onToggleAutoCellularMtu,
                onToggleDiagnosticsApi = onToggleDiagnosticsApi,
                onToggleHevTunnel = onToggleHevTunnel,
                onBack = { activePage = SettingsPage.HUB },
            )
            SettingsPage.HUB -> {
                val presetName = when (settings.themePreset) {
                    ThemePreset.IOS_CLASSIC -> stringResource(R.string.theme_ios_classic)
                    ThemePreset.IOS_26_GLASS -> stringResource(R.string.theme_ios_26)
                    ThemePreset.GRAPHITE -> stringResource(R.string.theme_graphite)
                    ThemePreset.MATERIAL_YOU -> stringResource(R.string.theme_material_you)
                    ThemePreset.OLED_PURE -> stringResource(R.string.theme_oled_pure)
                }.lowercase()
                val routeName = when (settings.routeMode) {
                    RouteMode.RULE -> stringResource(R.string.settings_route_rule)
                    RouteMode.GLOBAL -> stringResource(R.string.settings_route_global)
                    RouteMode.DIRECT -> stringResource(R.string.settings_route_direct)
                }.lowercase()

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = SereneTokens.ScreenPaddingH,
                        vertical = SereneTokens.ScreenPaddingTop,
                    ),
                    verticalArrangement = Arrangement.spacedBy(SereneTokens.SectionGap),
                ) {
                    item(key = "hub_header") {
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
                    }

                    // Primary navigation hub: Appearance & Connection
                    item(key = "hub_main") {
                        Column(verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap)) {
                            val glassStateLabel = stringResource(
                                if (settings.liquidGlassEnabled) R.string.settings_glass_on else R.string.settings_glass_off,
                            ).lowercase()
                            SettingsNavRow(
                                icon = SereneIcons.Settings,
                                label = stringResource(R.string.settings_section_appearance),
                                subtitle = "$presetName · $glassStateLabel",
                                shape = SereneShapes.expressiveGroupShape(0, 2),
                                onClick = { activePage = SettingsPage.APPEARANCE },
                            )
                            SettingsNavRow(
                                icon = SereneIcons.Shield,
                                label = stringResource(R.string.settings_section_connection),
                                subtitle = "$routeName · mtu ${settings.tunMtu}",
                                shape = SereneShapes.expressiveGroupShape(1, 2),
                                iconTint = if (privateDnsConflict) palette.danger else palette.accent,
                                onClick = { activePage = SettingsPage.CONNECTION },
                            )
                        }
                    }

                    // Rules & Apps section
                    item(key = "hub_rules") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_section_rules).lowercase(),
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(horizontal = SereneTokens.HeaderTitleInset + 10.dp),
                            )
                            Column(modifier = Modifier.fillMaxWidth()) {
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
                                    modifier = Modifier
                                        .padding(top = SereneTokens.GroupGap)
                                        .onGloballyPositioned { coords ->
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
                                            .padding(top = SereneTokens.GroupGap)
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
                                            .sereneClickable {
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
                        }
                    }

                    // Diagnostics & Full Backup section
                    item(key = "hub_diagnostics") {
                        var backupStatus by remember { mutableStateOf<String?>(null) }
                        var pendingExportPassword by remember { mutableStateOf<String?>(null) }
                        var showExportPwdDialog by remember { mutableStateOf(false) }
                        var pendingEncryptedImport by remember { mutableStateOf<String?>(null) }
                        var decryptError by remember { mutableStateOf<String?>(null) }
                        val exportSavedMsg = stringResource(R.string.backup_exported).lowercase()
                        val backupErrMsg = stringResource(R.string.backup_error).lowercase()
                        val wrongPwdMsg = stringResource(R.string.backup_wrong_password).lowercase()
                        val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                            androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
                        ) { uri ->
                            if (uri != null) {
                                val ok = runCatching {
                                    val rawJson = onExportFullBackup()
                                    val pwd = pendingExportPassword
                                    val payload = if (!pwd.isNullOrBlank()) {
                                        com.serenity.vpn.core.backup.EncryptedBackupCrypto.encrypt(rawJson, pwd)
                                    } else {
                                        rawJson
                                    }
                                    context.contentResolver.openOutputStream(uri)?.use { out ->
                                        out.write(payload.toByteArray(Charsets.UTF_8))
                                    } ?: error("no output stream")
                                }.isSuccess
                                pendingExportPassword = null
                                backupStatus = if (ok) exportSavedMsg else backupErrMsg
                            }
                        }
                        val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                            androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                        ) { uri ->
                            if (uri != null) {
                                val rawRes = runCatching {
                                    context.contentResolver.openInputStream(uri)?.use { inp ->
                                        inp.readBytes().toString(Charsets.UTF_8)
                                    } ?: error("no input stream")
                                }
                                rawRes.fold(
                                    onSuccess = { raw ->
                                        if (raw.trimStart().startsWith("serenity-backup-v1:")) {
                                            decryptError = null
                                            pendingEncryptedImport = raw
                                        } else {
                                            val imp = onImportFullBackup(raw)
                                            backupStatus = imp.fold(
                                                onSuccess = { count -> context.getString(R.string.backup_imported, count).lowercase() },
                                                onFailure = { backupErrMsg },
                                            )
                                        }
                                    },
                                    onFailure = { backupStatus = backupErrMsg },
                                )
                            }
                        }
                        if (showExportPwdDialog) {
                            com.serenity.vpn.ui.components.BackupPasswordDialog(
                                isExport = true,
                                onDismiss = { showExportPwdDialog = false },
                                onConfirm = { pwd ->
                                    pendingExportPassword = pwd
                                    showExportPwdDialog = false
                                    val stamp = java.time.LocalDate.now().toString()
                                    val ext = if (!pwd.isNullOrBlank()) "serenity.bak" else "json"
                                    exportLauncher.launch("serenity-backup-$stamp.$ext")
                                },
                            )
                        }
                        if (pendingEncryptedImport != null) {
                            com.serenity.vpn.ui.components.BackupPasswordDialog(
                                isExport = false,
                                errorMessage = decryptError,
                                onDismiss = {
                                    pendingEncryptedImport = null
                                    decryptError = null
                                },
                                onConfirm = { pwd ->
                                    val envelope = pendingEncryptedImport ?: return@BackupPasswordDialog
                                    val decrypted = com.serenity.vpn.core.backup.EncryptedBackupCrypto.decrypt(
                                        envelope,
                                        pwd.orEmpty(),
                                    )
                                    decrypted.fold(
                                        onSuccess = { plain ->
                                            val imp = onImportFullBackup(plain)
                                            backupStatus = imp.fold(
                                                onSuccess = { count -> context.getString(R.string.backup_imported, count).lowercase() },
                                                onFailure = { backupErrMsg },
                                            )
                                            pendingEncryptedImport = null
                                            decryptError = null
                                        },
                                        onFailure = { decryptError = wrongPwdMsg },
                                    )
                                },
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_section_diagnostics).lowercase(),
                                style = MaterialTheme.typography.titleSmall,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(horizontal = SereneTokens.HeaderTitleInset + 10.dp),
                            )
                            SettingsDiagnosticsSection(
                                versionName = BuildConfig.VERSION_NAME,
                                versionCode = BuildConfig.VERSION_CODE,
                                onLogsBoundsChanged = { logsRowBounds = it },
                                onOpenLogs = { showLogsDialog = true },
                            )
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SettingsNavRow(
                                    icon = SereneIcons.Document,
                                    label = stringResource(R.string.settings_backup_export),
                                    shape = SereneShapes.expressiveGroupShape(0, 3),
                                    onClick = { showExportPwdDialog = true },
                                )
                                SettingsNavRow(
                                    icon = SereneIcons.Document,
                                    label = stringResource(R.string.settings_backup_import),
                                    shape = SereneShapes.expressiveGroupShape(1, 3),
                                    modifier = Modifier.padding(top = SereneTokens.GroupGap),
                                    onClick = {
                                        importLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                )
                                SettingsNavRow(
                                    icon = SereneIcons.Refresh,
                                    label = stringResource(R.string.settings_backup_webdav),
                                    shape = SereneShapes.expressiveGroupShape(2, 3),
                                    modifier = Modifier.padding(top = SereneTokens.GroupGap),
                                    onClick = { showWebDavDialog = true },
                                )
                            }
                            if (backupStatus != null) {
                                Text(
                                    text = backupStatus.orEmpty(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = SereneTokens.HeaderTitleInset + 10.dp),
                                )
                            }
                        }
                    }

                    item(key = "hub_bottom_spacer") {
                        Spacer(modifier = Modifier.height(SereneTokens.BottomBarClearance))
                    }
                }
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
            perAppMode = settings.perAppMode,
            onSelectPerAppMode = onSelectPerAppMode,
            onImportPackages = onImportBypassPackages,
        )
    }

    if (showCustomRulesDialog) {
        com.serenity.vpn.ui.components.CustomRulesDialog(
            initialRules = settings.customRouteRules,
            onSave = onSaveCustomRouteRules,
            onDismiss = { showCustomRulesDialog = false },
        )
    }

    if (showLogsDialog) {
        val activeLogEntries = if (logEntriesFlow != null) {
            val collected by logEntriesFlow.collectAsState()
            collected
        } else {
            logEntries
        }
        LogsDialog(
            entries = activeLogEntries,
            anchorBoundsInRoot = logsRowBounds,
            onClear = onClearLogs,
            onDismiss = { showLogsDialog = false },
            onOpenActiveConnections = { showActiveConnections = true },
        )
    }

    if (showActiveConnections) {
        com.serenity.vpn.ui.components.ActiveConnectionsDialog(
            onDismiss = { showActiveConnections = false },
        )
    }

    if (showWebDavDialog) {
        com.serenity.vpn.ui.components.WebDavSyncDialog(
            onExportJson = onExportFullBackup,
            onImportJson = onImportFullBackup,
            onDismiss = { showWebDavDialog = false },
        )
    }
}
