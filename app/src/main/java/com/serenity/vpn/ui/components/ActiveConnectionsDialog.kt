package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.icons.SereneIcons
import com.serenity.vpn.vpn.ActiveConnectionInfo
import com.serenity.vpn.vpn.ClashApiSocketClient
import com.serenity.vpn.vpn.ClashApiSocketHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Live Active Connections monitor communicating over Serenity's internal `clash_api.sock` (`P3-01`).
 * Never opens any TCP port on the device.
 */
@Composable
fun ActiveConnectionsDialog(
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val socketPath = remember(context) { ClashApiSocketHelper.socketPath(context.filesDir) }

    var connections by remember { mutableStateOf<List<ActiveConnectionInfo>>(emptyList()) }
    var unavailable by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(lifecycleOwner, socketPath, refreshTick) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                ClashApiSocketClient.fetchConnections(socketPath)
                    .onSuccess {
                        connections = it
                        unavailable = false
                    }
                    .onFailure {
                        unavailable = true
                    }
                delay(2000L)
            }
        }
    }

    val filtered = remember(connections, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            connections
        } else {
            connections.filter { conn ->
                conn.displayTarget.lowercase(Locale.ROOT).contains(q) ||
                    conn.rule.lowercase(Locale.ROOT).contains(q) ||
                    conn.displayChain.lowercase(Locale.ROOT).contains(q)
            }
        }
    }

    SereneMorphDialog(
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
        onDismiss = onDismiss,
        cardModifier = Modifier.heightIn(max = 620.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = SereneIcons.Servers,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(SereneTokens.IconRow),
                    )
                    Text(
                        text = stringResource(R.string.active_conn_title).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DialogMiniActionPill(
                        label = filtered.size.toString(),
                        onClick = null,
                        accent = palette.accent,
                        active = !unavailable && filtered.isNotEmpty(),
                    )
                    DialogMiniActionPill(
                        label = stringResource(R.string.active_conn_refresh).lowercase(Locale.ROOT),
                        onClick = { refreshTick++ },
                    )
                }
            }

            DialogInsetTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = stringResource(R.string.active_conn_search_hint).lowercase(Locale.ROOT),
                minHeight = 46.dp,
                trailing = if (searchQuery.isNotEmpty()) {
                    { DialogMiniActionPill(label = "×", onClick = { searchQuery = "" }) }
                } else {
                    null
                },
            )

            DialogInsetCard(contentPadding = 12.dp) {
                when {
                    unavailable -> {
                        Text(
                            text = stringResource(R.string.active_conn_unavailable).lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                        )
                    }
                    filtered.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.active_conn_empty).lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(items = filtered, key = { it.id }) { conn ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = conn.displayTarget.lowercase(Locale.ROOT),
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontFamily = com.serenity.vpn.theme.SereneMonoFontFamily,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val metaLine = buildString {
                                            if (conn.network.isNotBlank()) append(conn.network).append(" · ")
                                            if (conn.displayChain.isNotBlank()) append(conn.displayChain)
                                            if (conn.rule.isNotBlank()) append(" (").append(conn.rule).append(')')
                                        }
                                        Text(
                                            text = metaLine.lowercase(Locale.ROOT),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "↑ ${ClashApiSocketClient.formatBytes(conn.uploadBytes)}  ↓ ${ClashApiSocketClient.formatBytes(conn.downloadBytes)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = com.serenity.vpn.theme.SereneMonoFontFamily),
                                            color = palette.accent,
                                        )
                                    }
                                    DialogMiniActionPill(
                                        label = stringResource(R.string.active_conn_close).lowercase(Locale.ROOT),
                                        accent = palette.danger,
                                        onClick = {
                                            scope.launch {
                                                ClashApiSocketClient.closeConnection(socketPath, conn.id)
                                                    .onSuccess {
                                                        connections = connections.filterNot { it.id == conn.id }
                                                    }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.End,
            ) {
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_close).lowercase(Locale.ROOT),
                    enabled = true,
                    modifier = Modifier.fillMaxWidth(),
                    fillWidth = true,
                    onClick = { dismissWithMorph() },
                )
            }
        }
    }
}
