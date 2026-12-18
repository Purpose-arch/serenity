package com.serenity.vpn

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneMotion
import com.serenity.vpn.theme.SerenityTheme
import com.serenity.vpn.ui.i18n.ProvideSereneLocale
import com.serenity.vpn.ui.i18n.persistAppLanguage
import com.serenity.vpn.ui.navigation.SereneBottomBar
import com.serenity.vpn.ui.navigation.SereneTab
import com.serenity.vpn.ui.screens.HomeScreen
import com.serenity.vpn.ui.screens.ServersScreen
import com.serenity.vpn.ui.screens.SettingsScreen
import com.serenity.vpn.ui.screens.SubscriptionsScreen
import com.serenity.vpn.ui.screens.formatBytesCompact
import com.serenity.vpn.ui.state.SerenityStateHolder
import com.serenity.vpn.vpn.DefaultNetworkMonitor
import com.serenity.vpn.vpn.SereneVpnService
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var stateHolder: SerenityStateHolder
    private lateinit var networkMonitor: DefaultNetworkMonitor

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            stateHolder.startVpnService()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Persistent notification works best when granted; VPN still runs either way. */ }

    private val vpnStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val raw = intent?.getStringExtra(SereneVpnService.EXTRA_STATE) ?: return
            val since = intent.getLongExtra(SereneVpnService.EXTRA_CONNECTED_SINCE, 0L)
                .takeIf { it > 0L }
            val next = when (raw) {
                SereneVpnService.STATE_CONNECTED -> VpnState.CONNECTED
                SereneVpnService.STATE_ERROR -> VpnState.ERROR
                else -> VpnState.DISCONNECTED
            }
            stateHolder.updateVpnState(next, connectedSince = since)
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.serenity.vpn.ui.i18n.wrapActivityBaseContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        stateHolder = SerenityStateHolder(applicationContext, lifecycleScope)
        networkMonitor = DefaultNetworkMonitor(applicationContext, lifecycleScope)
        stateHolder.syncPersistedVpnState()
        requestNotificationPermissionIfNeeded()

        lifecycleScope.launch {
            networkMonitor.networkKind.collectLatest { kind ->
                stateHolder.updateNetworkKind(kind)
            }
        }
        lifecycleScope.launch {
            networkMonitor.privateDnsConflict.collectLatest { conflict ->
                stateHolder.updatePrivateDnsConflict(conflict)
            }
        }

        setContent {
            val snapshot by stateHolder.snapshot.collectAsState()
            persistAppLanguage(applicationContext, snapshot.settings.language)
            ProvideSereneLocale(language = snapshot.settings.language) {
                SerenityTheme(
                    themeMode = snapshot.settings.themeMode,
                    themePreset = snapshot.settings.themePreset,
                ) {
                    SerenityRoot(
                        stateHolder = stateHolder,
                        onToggleConnection = ::toggleConnection,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        networkMonitor.start()
        stateHolder.syncPersistedVpnState()
        val filter = IntentFilter(SereneVpnService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(vpnStateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(vpnStateReceiver, filter)
        }
    }

    override fun onStop() {
        networkMonitor.stop()
        runCatching { unregisterReceiver(vpnStateReceiver) }
        super.onStop()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun toggleConnection() {
        val current = stateHolder.vpnState.value
        if (current == VpnState.CONNECTED || current == VpnState.CONNECTING) {
            stateHolder.stopVpnService()
            return
        }
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            vpnPermissionLauncher.launch(prepare)
        } else {
            stateHolder.startVpnService()
        }
    }
}

@Composable
private fun SerenityRoot(
    stateHolder: SerenityStateHolder,
    onToggleConnection: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    val snapshot by stateHolder.snapshot.collectAsState()
    val vpnState by stateHolder.vpnState.collectAsState()
    val connectedSinceMs by stateHolder.connectedSinceMs.collectAsState()
    val networkKind by stateHolder.networkKind.collectAsState()
    val privateDnsConflict by stateHolder.privateDnsConflict.collectAsState()
    val isBusy by stateHolder.isBusy.collectAsState()
    val statusBanner by stateHolder.statusBanner.collectAsState()
    var selectedTab by remember { mutableStateOf(SereneTab.HOME) }

    val primarySub = snapshot.subscriptions.firstOrNull {
        it.usedBytes != null && it.totalBytes != null && it.totalBytes > 0L
    }
    val trafficSummary = primarySub?.let {
        "${formatBytesCompact(it.usedBytes!!)} / ${formatBytesCompact(it.totalBytes!!)}"
    }
    val trafficFraction = primarySub?.let {
        (it.usedBytes!!.toFloat() / it.totalBytes!!.toFloat()).coerceIn(0f, 1f)
    }

    val ambientTarget = when (vpnState) {
        VpnState.CONNECTED -> palette.ambientConnected
        VpnState.CONNECTING -> palette.ambientConnecting
        VpnState.ERROR -> palette.ambientError
        else -> palette.ambientIdle
    }
    val ambientColor by animateColorAsState(
        targetValue = ambientTarget,
        animationSpec = tween(700),
        label = "AmbientMeshColor",
    )
    val drift = rememberInfiniteTransition(label = "AmbientDrift")
    val driftX by drift.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse),
        label = "DriftX",
    )
    val driftY by drift.animateFloat(
        initialValue = 0.18f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(tween(7500, easing = LinearEasing), RepeatMode.Reverse),
        label = "DriftY",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        // Lightweight breathing ambient aurora for Liquid Glass depth
        Canvas(modifier = Modifier.fillMaxSize()) {
            val alphaTop = if (palette.isDark) 0.26f else 0.18f
            val alphaBot = if (palette.isDark) 0.14f else 0.10f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ambientColor.copy(alpha = alphaTop), Color.Transparent),
                    center = Offset(size.width * driftX, size.height * driftY),
                    radius = size.minDimension * 0.85f,
                ),
                center = Offset(size.width * driftX, size.height * driftY),
                radius = size.minDimension * 0.85f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.accent.copy(alpha = alphaBot), Color.Transparent),
                    center = Offset(size.width * (1f - driftX), size.height * 0.82f),
                    radius = size.minDimension * 0.72f,
                ),
                center = Offset(size.width * (1f - driftX), size.height * 0.82f),
                radius = size.minDimension * 0.72f,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    SereneMotion.tabTransition(forward = targetState.ordinal >= initialState.ordinal)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = com.serenity.vpn.theme.SereneTokens.BottomBarClearance),
                label = "SerenityTabTransition",
            ) { tab ->
                when (tab) {
                    SereneTab.HOME -> HomeScreen(
                        vpnState = vpnState,
                        networkKind = networkKind,
                        activeLabel = stateHolder.activeNodeLabel(snapshot),
                        trafficSummary = trafficSummary,
                        trafficFraction = trafficFraction,
                        statusBanner = statusBanner,
                        connectedSinceMs = connectedSinceMs,
                        onToggleConnection = onToggleConnection,
                    )
                    SereneTab.SERVERS -> ServersScreen(
                        nodes = snapshot.nodes,
                        subscriptions = snapshot.subscriptions,
                        groups = snapshot.groups,
                        pinnedGroupId = snapshot.pinnedGroupId,
                        selectionMode = snapshot.globalSelectionMode,
                        manualNodeId = snapshot.manualNodeId,
                        onSetSelectionMode = stateHolder::setSelectionMode,
                        onSelectNode = stateHolder::selectManualNode,
                        onPinGroup = stateHolder::pinGroup,
                        onSaveGroup = stateHolder::saveGroup,
                        onDeleteGroup = stateHolder::deleteGroup,
                    )
                    SereneTab.SUBSCRIPTIONS -> SubscriptionsScreen(
                        subscriptions = snapshot.subscriptions,
                        isBusy = isBusy,
                        statusBanner = statusBanner,
                        onAddSubscription = stateHolder::importSubscription,
                        onRefreshSubscription = stateHolder::refreshSubscription,
                        onToggleHwid = stateHolder::toggleSubHwid,
                        onToggleRouting = stateHolder::toggleSubRouting,
                        onDeleteSubscription = stateHolder::deleteSubscription,
                    )
                    SereneTab.SETTINGS -> SettingsScreen(
                        settings = snapshot.settings,
                        bypassPackages = snapshot.bypassPackages,
                        privateDnsConflict = privateDnsConflict,
                        onSelectRouteMode = stateHolder::setRouteMode,
                        onSelectThemeMode = stateHolder::setThemeMode,
                        onSelectThemePreset = stateHolder::setThemePreset,
                        onSelectLanguage = stateHolder::setLanguage,
                        onSelectIpv6Mode = stateHolder::setIpv6Mode,
                        onSelectMtu = stateHolder::setTunMtu,
                        onToggleFakeIp = stateHolder::toggleFakeIp,
                        onToggleAntiQuic = stateHolder::toggleAntiQuic,
                        onToggleAutoConnect = stateHolder::toggleAutoConnect,
                        onToggleBypassPackage = stateHolder::toggleBypassPackage,
                        onApplyRussianBypassPreset = stateHolder::applyRussianBypassPreset,
                    )
                }
            }

            SereneBottomBar(
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            )
        }
    }
}
