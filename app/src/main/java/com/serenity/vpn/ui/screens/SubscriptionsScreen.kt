package com.serenity.vpn.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.components.AddSubscriptionDialog
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

@Composable
fun SubscriptionsScreen(
    subscriptions: List<Subscription>,
    isBusy: Boolean,
    statusBanner: String?,
    onAddSubscription: (title: String, payload: String) -> Unit,
    onRefreshSubscription: (Subscription) -> Unit,
    onToggleHwid: (String) -> Unit,
    onToggleRouting: (String) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    var showAddDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.tab_subscriptions).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.055f, glowColor = palette.glow)
                    .sereneGlass(
                        shape = SereneShapes.Capsule,
                        fillColor = palette.surfaceGlass,
                        rimTop = palette.rimTop,
                        rimBottom = palette.rimBottom,
                    )
                    .clickable { showAddDialog = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SereneIcons.Plus,
                    contentDescription = "добавить подписку",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (isBusy) {
            Text("загрузка...", style = MaterialTheme.typography.labelLarge, color = palette.accent)
        } else if (!statusBanner.isNullOrBlank()) {
            Text(statusBanner.lowercase(), style = MaterialTheme.typography.labelLarge, color = palette.textSecondary)
        }

        if (subscriptions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .sereneGlass(
                        shape = SereneShapes.Outer,
                        fillColor = palette.surfaceGlass,
                        rimTop = palette.rimTop,
                        rimBottom = palette.rimBottom,
                    )
                    .padding(24.dp),
            ) {
                Text(
                    text = "нажмите +, чтобы вставить ссылку провайдера, base64 или uri",
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textSecondary,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(subscriptions, key = { it.id }) { sub ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .sereneGlass(
                                shape = SereneShapes.Outer,
                                fillColor = palette.surfaceGlass,
                                rimTop = palette.rimTop,
                                rimBottom = palette.rimBottom,
                            )
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = sub.title.lowercase(),
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "${sub.nodeCount} нод",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.textSecondary,
                            )
                        }

                        if (sub.usedBytes != null && sub.totalBytes != null && sub.totalBytes > 0L) {
                            Text(
                                text = "${formatBytesCompact(sub.usedBytes)} / ${formatBytesCompact(sub.totalBytes)}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.textSecondary,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (sub.requestsHwid) {
                                BadgeToggle(
                                    label = if (sub.sendHwidEnabled) "hwid: вкл" else "hwid: выкл",
                                    highlighted = true,
                                    onClick = { onToggleHwid(sub.id) },
                                )
                            }
                            if (sub.hasProviderRouting) {
                                BadgeToggle(
                                    label = if (sub.useProviderRouting) "роутинг: вкл" else "роутинг: выкл",
                                    highlighted = sub.useProviderRouting,
                                    onClick = { onToggleRouting(sub.id) },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (sub.url.isNotBlank()) {
                                BadgeToggle(
                                    label = "обновить",
                                    highlighted = false,
                                    onClick = { onRefreshSubscription(sub) },
                                )
                            } else {
                                Box(Modifier)
                            }
                            Text(
                                text = "удалить",
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.warning,
                                modifier = Modifier
                                    .clickable { onDeleteSubscription(sub.id) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddSubscriptionDialog(
            onDismiss = { showAddDialog = false },
            onAdd = onAddSubscription,
        )
    }
}

@Composable
private fun BadgeToggle(
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Box(
        modifier = Modifier
            .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.04f, glowColor = palette.glow)
            .background(
                if (highlighted) palette.accentSoft else palette.background.copy(alpha = 0.45f),
                SereneShapes.Capsule,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (highlighted) palette.accent else palette.textSecondary,
        )
    }
}
