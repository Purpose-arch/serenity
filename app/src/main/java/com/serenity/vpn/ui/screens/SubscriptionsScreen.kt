package com.serenity.vpn.ui.screens

import java.util.Locale

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.AddSubscriptionDialog
import com.serenity.vpn.ui.components.EditSubscriptionDialog
import android.text.format.DateFormat
import java.util.Date
import androidx.compose.ui.platform.LocalContext
import com.serenity.vpn.ui.components.SereneEmptyStateCard
import com.serenity.vpn.ui.components.SereneFadingText
import com.serenity.vpn.ui.components.SereneGlassIconButton
import com.serenity.vpn.ui.components.SereneGlassPillChip
import com.serenity.vpn.ui.components.SereneHairlineDivider
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SmoothOdometerText
import com.serenity.vpn.ui.components.rememberPrefersReducedMotion
import com.serenity.vpn.ui.components.SmoothRollingText
import com.serenity.vpn.ui.components.SereneGlassTokens
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons
import kotlinx.coroutines.delay

@Composable
fun SubscriptionsScreen(
    subscriptions: List<Subscription>,
    isBusy: Boolean,
    statusBanner: String?,
    onAddSubscription: (title: String, payload: String) -> Unit,
    onRefreshSubscription: (Subscription) -> Unit,
    onToggleHwid: (String) -> Unit,
    onDeleteSubscription: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRefreshAll: () -> Unit = {},
    onUpdateSubscription: (subId: String, title: String, url: String) -> Unit = { _, _, _ -> },
    ui: com.serenity.vpn.core.model.UiCustomizationSettings = com.serenity.vpn.core.model.UiCustomizationSettings(),
) {
    val palette = LocalSerenePalette.current
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogClosing by remember { mutableStateOf(false) }
    var plusButtonBounds by remember { mutableStateOf<Rect?>(null) }
    var armedDeleteId by remember { mutableStateOf<String?>(null) }
    var editingSub by remember { mutableStateOf<Subscription?>(null) }
    var qrSub by remember { mutableStateOf<Subscription?>(null) }
    val qrScanLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = com.journeyapps.barcodescanner.ScanContract(),
    ) { result ->
        val contents = result.contents?.trim().orEmpty()
        if (contents.isNotEmpty()) {
            onAddSubscription("", contents)
        }
    }
    val editButtonBounds = remember { androidx.compose.runtime.mutableStateMapOf<String, Rect>() }
    val qrButtonBounds = remember { androidx.compose.runtime.mutableStateMapOf<String, Rect>() }
    LaunchedEffect(subscriptions) {
        val validIds = subscriptions.mapTo(HashSet(subscriptions.size)) { it.id }
        editButtonBounds.keys.retainAll(validIds)
        qrButtonBounds.keys.retainAll(validIds)
    }
    val hasRefreshable = remember(subscriptions) { subscriptions.any { it.url.isNotBlank() } }

    val plusRotation by animateFloatAsState(
        targetValue = if (showAddDialog && !addDialogClosing) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "SubsPlusRotation",
    )

    LaunchedEffect(armedDeleteId) {
        if (armedDeleteId != null) {
            delay(3000L)
            armedDeleteId = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = SereneTokens.ScreenPaddingTop),
        verticalArrangement = Arrangement.spacedBy(SereneTokens.ItemGap),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SereneTokens.HeaderHeight)
                .padding(horizontal = SereneTokens.ScreenPaddingH + SereneTokens.HeaderTitleInset),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.tab_subscriptions).lowercase(Locale.ROOT),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SereneGlassIconButton(
                    onClick = {
                        val opts = com.journeyapps.barcodescanner.ScanOptions()
                            .setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                            .setBeepEnabled(false)
                            .setOrientationLocked(true)
                            .setPrompt(context.getString(R.string.qr_scan).lowercase(Locale.ROOT))
                        qrScanLauncher.launch(opts)
                    },
                ) {
                    Icon(
                        imageVector = SereneIcons.QrCode,
                        contentDescription = stringResource(R.string.qr_scan),
                        tint = palette.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (hasRefreshable) {
                    SereneGlassIconButton(
                        enabled = !isBusy,
                        onClick = onRefreshAll,
                    ) {
                        SpinningRefreshIcon(
                            spinning = isBusy,
                            contentDescription = stringResource(R.string.action_refresh_all),
                            tint = if (isBusy) palette.accent else palette.textPrimary,
                        )
                    }
                }
                SereneGlassIconButton(
                    icon = SereneIcons.Plus,
                    contentDescription = stringResource(R.string.action_add_sub),
                    iconRotationDeg = plusRotation,
                    modifier = Modifier.onGloballyPositioned { coords ->
                        plusButtonBounds = coords.boundsInRoot()
                    },
                    onClick = { showAddDialog = true },
                )
            }
        }

        AnimatedContent(
            targetState = when {
                isBusy -> "busy"
                !statusBanner.isNullOrBlank() -> "banner:$statusBanner"
                else -> "none"
            },
            transitionSpec = {
                fadeIn(tween(180, easing = SereneMotion.ButterEase)) togetherWith fadeOut(tween(120))
            },
            label = "SubsBannerAnim",
        ) { stateKey ->
            when {
                stateKey == "busy" -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                        modifier = Modifier.padding(horizontal = SereneTokens.ScreenPaddingH + SereneTokens.HeaderTitleInset),
                    ) {
                        SpinningRefreshIcon(
                            spinning = true,
                            contentDescription = null,
                            tint = palette.accent,
                        )
                        Text(
                            text = stringResource(R.string.status_loading).lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accent,
                        )
                    }
                }
                stateKey.startsWith("banner:") -> {
                    Text(
                        text = stateKey.removePrefix("banner:").lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(horizontal = SereneTokens.ScreenPaddingH + SereneTokens.HeaderTitleInset),
                    )
                }
                else -> Unit
            }
        }

        AnimatedContent(
            targetState = subscriptions.isEmpty(),
            transitionSpec = {
                (fadeIn(tween(220, easing = SereneMotion.ButterEase)) +
                    androidx.compose.animation.scaleIn(
                        spring(dampingRatio = 0.85f, stiffness = 360f),
                        initialScale = 0.97f,
                    )) togetherWith
                    (fadeOut(tween(150)) + androidx.compose.animation.scaleOut(tween(150), targetScale = 0.98f))
            },
            modifier = Modifier.weight(1f),
            label = "SubsListOrEmpty",
        ) { isEmpty ->
            if (isEmpty) {
                SereneEmptyStateCard(
                    icon = SereneIcons.Subscriptions,
                    message = stringResource(R.string.subs_empty),
                    actionLabel = stringResource(R.string.action_add_sub),
                    onAction = { showAddDialog = true },
                )
            } else {
                val nowSec = remember(subscriptions) { System.currentTimeMillis() / 1000L }
                val gbFormat = stringResource(R.string.unit_gb)
                val mbFormat = stringResource(R.string.unit_mb)
                val reducedMotion = rememberPrefersReducedMotion()
                var barsEntered by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { barsEntered = true }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = SereneTokens.ScreenPaddingH,
                        end = SereneTokens.ScreenPaddingH,
                        top = 4.dp,
                        bottom = SereneTokens.BottomBarClearance,
                    ),
                    verticalArrangement = Arrangement.spacedBy(SereneTokens.ItemGap),
                ) {
                if (ui.showSubsSummary) {
                    item(key = "__subs_summary__") {
                        val totalNodes = subscriptions.sumOf { it.nodeCount }
                        val remainingBytes = subscriptions.mapNotNull { sub ->
                            if (sub.totalBytes != null && sub.usedBytes != null && sub.totalBytes > 0L) {
                                (sub.totalBytes - sub.usedBytes).coerceAtLeast(0L)
                            } else {
                                null
                            }
                        }.takeIf { it.isNotEmpty() }?.sum()
                        val nearestExpireDays = subscriptions
                            .mapNotNull { it.expireTimestampSec?.takeIf { sec -> sec > nowSec } }
                            .minOrNull()
                            ?.let { ((it - nowSec) / 86_400L).toInt().coerceAtLeast(0) }
                        val dash = stringResource(R.string.subs_summary_dash)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                        ) {
                            SummaryStatTile(
                                label = stringResource(R.string.subs_summary_nodes),
                                value = "$totalNodes",
                                modifier = Modifier.weight(1f),
                            )
                            SummaryStatTile(
                                label = stringResource(R.string.subs_summary_left),
                                value = remainingBytes?.let { formatBytesCompact(it, gbFormat, mbFormat) } ?: dash,
                                modifier = Modifier.weight(1f),
                            )
                            SummaryStatTile(
                                label = stringResource(R.string.subs_summary_nearest),
                                value = nearestExpireDays?.let { stringResource(R.string.subs_summary_days, it) } ?: dash,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                items(subscriptions, key = { it.id }) { sub ->
                    val targetRatio = if (sub.usedBytes != null && sub.totalBytes != null && sub.totalBytes > 0L) {
                        (sub.usedBytes.toFloat() / sub.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else null
                    val animRatio by animateFloatAsState(
                        targetValue = if (barsEntered || reducedMotion) targetRatio ?: 0f else 0f,
                        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = 0.80f, stiffness = 260f),
                        label = "SubTrafficBar",
                    )
                    val isArmed = armedDeleteId == sub.id
                    val trashTint by animateColorAsState(
                        targetValue = if (isArmed) palette.danger else palette.textSecondary,
                        animationSpec = SereneMotion.ColorTween,
                        label = "TrashTint",
                    )

                    Column(
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = tween(220, easing = SereneMotion.FluidSheetEase),
                                placementSpec = SereneMotion.PlacementSpring,
                                fadeOutSpec = tween(120, easing = SereneMotion.ButterEase),
                            )
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = SereneMotion.ResizeSpring)
                            .sereneRowSurface(
                                shape = SereneShapes.Outer,
                                fillColor = palette.surfaceRow,
                                borderColor = palette.rimTop,
                            )
                            .padding(SereneTokens.CardPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val expireSec = sub.expireTimestampSec?.takeIf { it > 0L }
                        val expireColor = expireSec?.let { sec ->
                            val remainingSec = sec - nowSec
                            when {
                                remainingSec <= 0L -> palette.danger
                                remainingSec <= 3L * 86_400L -> palette.warning
                                else -> palette.textSecondary
                            }
                        } ?: palette.textSecondary
                        val metaText = remember(sub.nodeCount, expireSec, sub.updatedAtMillis, ui.showSubLastSync, context) {
                            buildList {
                                add(context.getString(R.string.subs_nodes_count, sub.nodeCount).lowercase(Locale.ROOT))
                                expireSec?.let { sec ->
                                    val dateStr = DateFormat.getMediumDateFormat(context).format(Date(sec * 1000L))
                                    add(context.getString(R.string.subs_expires, dateStr).lowercase(Locale.ROOT))
                                }
                                if (ui.showSubLastSync && sub.updatedAtMillis > 0L) {
                                    add(formatRelativeSync(sub.updatedAtMillis, context))
                                }
                            }.joinToString(" · ")
                        }

                        // Variant A header: prominent title + quiet meta on the left, comfortable icon capsules top-right
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = SereneTokens.Space8),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                SereneFadingText(
                                    text = sub.title.lowercase(Locale.ROOT),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = metaText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (expireColor == palette.danger || expireColor == palette.warning) expireColor else palette.textSecondary,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (sub.url.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .semantics(mergeDescendants = true) { role = Role.Button }
                                            .sereneTactileCapsule(
                                                shape = SereneShapes.Capsule,
                                                pressScale = 1.06f,
                                                glowColor = if (isBusy) palette.accent else palette.glow,
                                                glowAlpha = 0.14f,
                                            )
                                            .sereneRowSurface(
                                                shape = SereneShapes.Capsule,
                                                fillColor = palette.surfaceSubtle.copy(alpha = 0.72f),
                                            )
                                            .sereneClickable(enabled = !isBusy) { onRefreshSubscription(sub) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SpinningRefreshIcon(
                                            spinning = isBusy,
                                            contentDescription = stringResource(R.string.action_refresh),
                                            tint = if (isBusy) palette.accent else palette.textSecondary,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .semantics(mergeDescendants = true) { role = Role.Button }
                                            .onGloballyPositioned { coords ->
                                                qrButtonBounds[sub.id] = coords.boundsInRoot()
                                            }
                                            .sereneTactileCapsule(
                                                shape = SereneShapes.Capsule,
                                                pressScale = 1.06f,
                                                glowColor = palette.glow,
                                                glowAlpha = 0.14f,
                                            )
                                            .sereneRowSurface(
                                                shape = SereneShapes.Capsule,
                                                fillColor = palette.surfaceSubtle.copy(alpha = 0.72f),
                                            )
                                            .sereneClickable { qrSub = sub },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = SereneIcons.QrCode,
                                            contentDescription = stringResource(R.string.qr_title),
                                            tint = palette.textSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .semantics(mergeDescendants = true) { role = Role.Button }
                                        .onGloballyPositioned { coords ->
                                            editButtonBounds[sub.id] = coords.boundsInRoot()
                                        }
                                        .sereneTactileCapsule(
                                            shape = SereneShapes.Capsule,
                                            pressScale = 1.06f,
                                            glowColor = palette.glow,
                                            glowAlpha = 0.14f,
                                        )
                                        .sereneRowSurface(
                                            shape = SereneShapes.Capsule,
                                            fillColor = palette.surfaceSubtle.copy(alpha = 0.72f),
                                        )
                                        .sereneClickable { editingSub = sub },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = SereneIcons.Edit,
                                        contentDescription = stringResource(R.string.action_edit),
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .semantics(mergeDescendants = true) { role = Role.Button }
                                        .sereneTactileCapsule(
                                            shape = SereneShapes.Capsule,
                                            pressScale = 1.06f,
                                            glowColor = if (isArmed) palette.danger else palette.glow,
                                            glowAlpha = 0.14f,
                                        )
                                        .sereneRowSurface(
                                            shape = SereneShapes.Capsule,
                                            fillColor = if (isArmed) palette.danger.copy(alpha = 0.16f) else palette.surfaceSubtle.copy(alpha = 0.72f),
                                        )
                                        .sereneClickable {
                                            if (isArmed) {
                                                armedDeleteId = null
                                                onDeleteSubscription(sub.id)
                                            } else {
                                                armedDeleteId = sub.id
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = SereneIcons.Trash,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = trashTint,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }

                        if (sub.usedBytes != null && sub.totalBytes != null && sub.totalBytes > 0L) {
                            val trafficWarn = (targetRatio ?: 0f) >= 0.90f
                            val trafficDanger = (targetRatio ?: 0f) >= 0.98f
                            val barColor = when {
                                trafficDanger -> palette.danger
                                trafficWarn -> palette.warning
                                else -> palette.accent
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SmoothOdometerText(
                                    text = "${formatBytesCompact(sub.usedBytes, gbFormat, mbFormat)} / ${formatBytesCompact(sub.totalBytes, gbFormat, mbFormat)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (trafficWarn) barColor else palette.textSecondary,
                                )
                                if (ui.showQuotaPercent && targetRatio != null) {
                                    Text(
                                        text = "${(targetRatio * 100f).toInt()}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = barColor,
                                    )
                                }
                            }
                            if (targetRatio != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(SereneTokens.ProgressBarHeight)
                                        .clip(SereneShapes.Capsule)
                                        .background(palette.surfaceSubtle),
                                ) {
                                    if (animRatio > 0.005f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(animRatio.coerceIn(0f, 1f))
                                                .fillMaxHeight()
                                                .background(barColor, SereneShapes.Capsule),
                                        )
                                    }
                                }
                            }
                        }

                        if (sub.requestsHwid) {
                            Row(horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8)) {
                                SereneGlassPillChip(
                                    label = stringResource(
                                        if (sub.sendHwidEnabled) R.string.subs_hwid_on else R.string.subs_hwid_off,
                                    ).lowercase(Locale.ROOT),
                                    selected = sub.sendHwidEnabled,
                                    onClick = { onToggleHwid(sub.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    }

    if (showAddDialog) {
        AddSubscriptionDialog(
            anchorBoundsInRoot = plusButtonBounds,
            onDismissStart = { addDialogClosing = true },
            onDismiss = {
                addDialogClosing = false
                showAddDialog = false
            },
            onAdd = onAddSubscription,
        )
    }

    qrSub?.let { sub ->
        com.serenity.vpn.ui.components.QrShareDialog(
            title = sub.title,
            payload = sub.url,
            anchorBoundsInRoot = qrButtonBounds[sub.id],
            onDismiss = { qrSub = null },
        )
    }

    editingSub?.let { sub ->
        EditSubscriptionDialog(
            subscription = sub,
            anchorBoundsInRoot = editButtonBounds[sub.id],
            onDismiss = { editingSub = null },
            onSave = { title, url ->
                onUpdateSubscription(sub.id, title, url)
            },
        )
    }
}

@Composable
private fun SummaryStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = modifier
            .sereneRowSurface(
                shape = SereneShapes.Inner,
                fillColor = palette.surfaceRow,
                borderColor = palette.rimTop,
            )
            .padding(horizontal = SereneTokens.Space12, vertical = SereneTokens.Space8 + 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label.lowercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
            maxLines = 1,
        )
        SmoothOdometerText(
            text = value.lowercase(Locale.ROOT),
            style = MaterialTheme.typography.titleSmall,
            color = palette.textPrimary,
        )
    }
}

private fun formatRelativeSync(updatedAtMillis: Long, context: android.content.Context): String {
    val diffMin = ((System.currentTimeMillis() - updatedAtMillis).coerceAtLeast(0L)) / 60_000L
    return when {
        diffMin < 1L -> context.getString(R.string.subs_sync_just_now)
        diffMin < 60L -> context.getString(R.string.subs_sync_min, diffMin.toInt())
        diffMin < 1440L -> context.getString(R.string.subs_sync_hour, (diffMin / 60L).toInt())
        else -> context.getString(R.string.subs_sync_day, (diffMin / 1440L).toInt())
    }.lowercase(Locale.ROOT)
}
