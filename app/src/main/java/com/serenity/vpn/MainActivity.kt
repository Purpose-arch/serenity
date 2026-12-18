package com.serenity.vpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.model.ThemeMode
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

class MainActivity : ComponentActivity() {
    private var isWindowVisible: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var themeMode by remember { mutableStateOf(ThemeMode.AUTO) }
            SerenityTheme(themeMode = themeMode) {
                SerenityRoot(
                    themeMode = themeMode,
                    onSelectThemeMode = { themeMode = it },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isWindowVisible = true
    }

    override fun onStop() {
        isWindowVisible = false
        super.onStop()
    }
}

@Composable
private fun SerenityRoot(
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
) {
    val palette = LocalSerenePalette.current
    var selectedTab by remember { mutableStateOf(SereneTab.HOME) }
    var vpnState by remember { mutableStateOf(VpnState.DISCONNECTED) }
    var routeMode by remember { mutableStateOf(RouteMode.RULE) }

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
                    onToggleConnection = {
                        vpnState = if (vpnState == VpnState.CONNECTED) {
                            VpnState.DISCONNECTED
                        } else {
                            VpnState.CONNECTED
                        }
                    },
                )
                SereneTab.SERVERS -> ServersScreen()
                SereneTab.SUBSCRIPTIONS -> SubscriptionsScreen()
                SereneTab.SETTINGS -> SettingsScreen(
                    routeMode = routeMode,
                    onSelectRouteMode = { routeMode = it },
                    themeMode = themeMode,
                    onSelectThemeMode = onSelectThemeMode,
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
