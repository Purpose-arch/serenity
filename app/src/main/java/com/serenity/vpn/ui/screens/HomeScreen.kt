package com.serenity.vpn.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

/**
 * Minimal, spacious Home screen:
 * - Large tactile connect button
 * - Active node/subgroup card + ping
 * - Traffic/expiry summary row
 * Zero live graphs, zero mini logs.
 */
@Composable
fun HomeScreen(
    vpnState: VpnState,
    onToggleConnection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val isConnected = vpnState == VpnState.CONNECTED
    val statusText = when (vpnState) {
        VpnState.CONNECTED -> stringResource(R.string.status_connected)
        VpnState.CONNECTING -> stringResource(R.string.status_connecting)
        VpnState.DISCONNECTED, VpnState.DISCONNECTING, VpnState.ERROR ->
            stringResource(R.string.status_disconnected)
    }.lowercase()

    val accentColor = if (isConnected) palette.connected else palette.accent

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "serenity",
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
            Box(
                modifier = Modifier
                    .sereneGlass(
                        shape = SereneShapes.Capsule,
                        fillColor = palette.surfaceGlass,
                        rimTop = palette.rimTop,
                        rimBottom = palette.rimBottom,
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "wi-fi",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(196.dp)
                    .sereneTactileCapsule(
                        shape = SereneShapes.Capsule,
                        pressScale = 1.06f,
                        glowColor = accentColor,
                        glowAlpha = 0.28f,
                    )
                    .sereneGlass(
                        shape = SereneShapes.Capsule,
                        fillColor = if (isConnected) accentColor.copy(alpha = 0.20f) else palette.surfaceGlass,
                        rimTop = if (isConnected) accentColor.copy(alpha = 0.65f) else palette.rimTop,
                        rimBottom = palette.rimBottom,
                        rimWidth = 1.dp,
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onToggleConnection,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SereneIcons.Power,
                    contentDescription = statusText,
                    tint = if (isConnected) accentColor else palette.textPrimary,
                    modifier = Modifier.size(64.dp),
                )
            }

            Text(
                text = statusText,
                style = MaterialTheme.typography.displaySmall,
                color = if (isConnected) accentColor else palette.textPrimary,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .sereneGlass(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceGlass,
                    rimTop = palette.rimTop,
                    rimBottom = palette.rimBottom,
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "автовыбор",
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                )
                Text(
                    text = "— ms",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                )
            }
            Text(
                text = "подключите подписку во вкладке подписки",
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textSecondary,
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}
