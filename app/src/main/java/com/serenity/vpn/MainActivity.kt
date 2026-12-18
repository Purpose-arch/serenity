package com.serenity.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneMotion
import com.serenity.vpn.theme.SerenityTheme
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

    private val vpnStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val raw = intent?.getStringExtra(SereneVpnService.EXTRA_STATE) ?: return
            val next = when (raw) {
                SereneVpnService.STATE_CONNECTED -> VpnState.CONNECTED
                SereneVpnService.STATE_ERROR -> VpnState.ERROR
                else -> VpnState.DISCONNECTED
            }
            stateHolder.updateVpnState(next)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        stateHolder = SerenityStateHolder(applicationContext, lifecycleScope)
        networkMonitor = DefaultNetworkMonitor(applicationContext, lifecycleScope)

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
            SerenityTheme(themeMode = snapshot.settings.themeMode) {
                SerenityRoot(
                    stateHolder = stateHolder,
                    onToggleConnection = ::toggleConnection,
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        networkMonitor.start()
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
    val networkKind by stateHolder.networkKind.collectAsState()
    val privateDnsConflict by stateHolder.privateDnsConflict.collectAsState()
    val isBusy by stateHolder.isBusy.collectAsState()
    val statusBanner by stateHolder.statusBanner.collectAsState()
    var selectedTab by remember { mutableStateOf(SereneTab.HOME) }

    val primarySub = snapshot.subscriptions.firstOrNull { it.usedBytes != null && it.totalBytes != null }
    val trafficSummary = primarySub?.let {
        "${formatBytesCompact(it.usedBytes!!)} / ${formatBytesCompact(it.totalBytes!!)}"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                SereneMotion.tabTransition(forward = targetState.ordinal >= initialState.ordinal)
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 96.dp),
            label = "SerenityTabTransition",
        ) { tab ->
            when (tab) {
                SereneTab.HOME -> HomeScreen(
                    vpnState = vpnState,
                    networkKind = networkKind,
                    activeLabel = stateHolder.activeNodeLabel(snapshot),
                    trafficSummary = trafficSummary,
                    statusBanner = statusBanner,
                    onToggleConnection = onToggleConnection,
                )
                SereneTab.SERVERS -> ServersScreen(
                    nodes = snapshot.nodes,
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
