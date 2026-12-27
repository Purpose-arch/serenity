package com.serenity.vpn.ui.screens

import java.util.Locale

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.semantics.stateDescription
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
    var showSummaryLabels by remember { mutableStateOf(false) }
    var summaryTapToken by remember { mutableStateOf(0) }
    var openMenuSubId by remember { mutableStateOf<String?>(null) }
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
        if (openMenuSubId != null && openMenuSubId !in validIds) {
            openMenuSubId = null
        }
    }
    val hasRefreshable = remember(subscriptions) { subscriptions.any { it.url.isNotBlank() } }

    val plusRotation by animateFloatAsState(
        targetValue = if (showAddDialog && !addDialogClosing) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "SubsPlusRotation",
    )

    LaunchedEffect(summaryTapToken) {
        if (summaryTapToken > 0) {
            showSummaryLabels = true
            delay(2600L)
            showSummaryLabels = false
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
                        val nearestUrgent = nearestExpireDays != null && nearestExpireDays <= 3
                        SummaryHairlineStrip(
                            nodesLabel = stringResource(R.string.subs_summary_nodes),
                            nodesValue = "$totalNodes",
                            leftLabel = stringResource(R.string.subs_summary_left),
                            leftValue = remainingBytes?.let { formatBytesCompact(it, gbFormat, mbFormat) } ?: dash,
                            nearestLabel = stringResource(R.string.subs_summary_nearest),
                            nearestValue = nearestExpireDays?.let { stringResource(R.string.subs_summary_days, it) } ?: dash,
                            nearestUrgent = nearestUrgent,
                            showLabels = showSummaryLabels,
                            onPeek = { summaryTapToken++ },
                        )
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
                                if (sub.requestsHwid) {
                                    val hwidBg by animateColorAsState(
                                        targetValue = if (sub.sendHwidEnabled) palette.accentSoft else palette.surfaceSubtle.copy(alpha = 0.72f),
                                        animationSpec = SereneMotion.ColorTween,
                                        label = "SubHwidBg",
                                    )
                                    val hwidFg by animateColorAsState(
                                        targetValue = if (sub.sendHwidEnabled) palette.accent else palette.textSecondary,
                                        animationSpec = SereneMotion.ColorTween,
                                        label = "SubHwidFg",
                                    )
                                    val hwidStateDesc = stringResource(
                                        if (sub.sendHwidEnabled) R.string.subs_hwid_on else R.string.subs_hwid_off,
                                    ).lowercase(Locale.ROOT)
                                    Box(
                                        modifier = Modifier
                                            .height(30.dp)
                                            .semantics(mergeDescendants = true) {
                                                role = Role.Switch
                                                stateDescription = hwidStateDesc
                                            }
                                            .sereneTactileCapsule(
                                                shape = SereneShapes.Capsule,
                                                pressScale = 1.05f,
                                                glowColor = palette.accent,
                                                glowAlpha = 0.14f,
                                            )
                                            .sereneRowSurface(
                                                shape = SereneShapes.Capsule,
                                                fillColor = hwidBg,
                                                borderColor = if (sub.sendHwidEnabled) palette.accent.copy(alpha = 0.32f) else palette.rimTop,
                                            )
                                            .sereneClickable { onToggleHwid(sub.id) }
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "hwid",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = hwidFg,
                                            maxLines = 1,
                                        )
                                    }
                                }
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
                                }
                                Box {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .semantics(mergeDescendants = true) { role = Role.Button }
                                            .onGloballyPositioned { coords ->
                                                editButtonBounds[sub.id] = coords.boundsInRoot()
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
                                            .sereneClickable { openMenuSubId = sub.id },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(2.5.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            repeat(3) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(3.dp)
                                                        .clip(CircleShape)
                                                        .background(palette.textSecondary),
                                                )
                                            }
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = openMenuSubId == sub.id,
                                        onDismissRequest = { openMenuSubId = null },
                                        shape = SereneShapes.Inner,
                                        containerColor = palette.surfaceElevated,
                                        tonalElevation = 0.dp,
                                        shadowElevation = 10.dp,
                                        border = BorderStroke(0.65.dp, palette.rimTop),
                                        modifier = Modifier.widthIn(min = 168.dp),
                                    ) {
                                        if (sub.url.isNotBlank()) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = stringResource(R.string.qr_title).lowercase(Locale.ROOT),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = palette.textPrimary,
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = SereneIcons.QrCode,
                                                        contentDescription = null,
                                                        tint = palette.textSecondary,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                                onClick = {
                                                    openMenuSubId = null
                                                    qrSub = sub
                                                },
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.action_edit).lowercase(Locale.ROOT),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = palette.textPrimary,
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = SereneIcons.Edit,
                                                    contentDescription = null,
                                                    tint = palette.textSecondary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                            onClick = {
                                                openMenuSubId = null
                                                editingSub = sub
                                            },
                                        )
                                        SereneHairlineDivider()
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.action_delete).lowercase(Locale.ROOT),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = palette.danger,
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = SereneIcons.Trash,
                                                    contentDescription = null,
                                                    tint = palette.danger,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                            onClick = {
                                                openMenuSubId = null
                                                onDeleteSubscription(sub.id)
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        if (sub.usedBytes != null && sub.totalBytes != null && sub.totalBytes > 0L) {
                            val trafficWarn = (targetRatio ?: 0f) >= 0.75f
                            val trafficDanger = (targetRatio ?: 0f) >= 0.90f
                            val barColor = when {
                                trafficDanger -> palette.danger
                                trafficWarn -> palette.warning
                                else -> palette.accent
                            }
                            val remainingSubBytes = (sub.totalBytes - sub.usedBytes).coerceAtLeast(0L)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SmoothOdometerText(
                                    text = stringResource(
                                        R.string.subs_remaining_format,
                                        formatBytesCompact(remainingSubBytes, gbFormat, mbFormat),
                                        formatBytesCompact(sub.totalBytes, gbFormat, mbFormat),
                                    ).lowercase(Locale.ROOT),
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
private fun SummaryHairlineStrip(
    nodesLabel: String,
    nodesValue: String,
    leftLabel: String,
    leftValue: String,
    nearestLabel: String,
    nearestValue: String,
    nearestUrgent: Boolean,
    showLabels: Boolean,
    onPeek: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val dividerHeight by animateDpAsState(
        targetValue = if (showLabels) 34.dp else 20.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
        label = "SummaryDividerHeight",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = SereneMotion.ResizeSpring)
            .sereneRowSurface(
                shape = SereneShapes.Outer,
                fillColor = palette.surfaceRow,
                borderColor = palette.rimTop,
            )
            .sereneClickable(onClick = onPeek)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SummaryStripCell(
            label = nodesLabel,
            value = nodesValue,
            valueColor = palette.textPrimary,
            showLabel = showLabels,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .width(0.65.dp)
                .height(dividerHeight)
                .background(palette.rimTop),
        )
        SummaryStripCell(
            label = leftLabel,
            value = leftValue,
            valueColor = palette.textPrimary,
            showLabel = showLabels,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .width(0.65.dp)
                .height(dividerHeight)
                .background(palette.rimTop),
        )
        SummaryStripCell(
            label = nearestLabel,
            value = nearestValue,
            valueColor = if (nearestUrgent) palette.warning else palette.textPrimary,
            showLabel = showLabels,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SummaryStripCell(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = modifier.padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SmoothOdometerText(
            text = value.lowercase(Locale.ROOT),
            style = MaterialTheme.typography.titleSmall,
            color = valueColor,
        )
        AnimatedVisibility(
            visible = showLabel,
            enter = expandVertically(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
            ) + fadeIn(tween(180, easing = SereneMotion.ButterEase)),
            exit = shrinkVertically(
                animationSpec = tween(220, easing = SereneMotion.FluidSheetEase),
            ) + fadeOut(tween(160, easing = SereneMotion.ButterEase)),
        ) {
            Text(
                text = label.lowercase(Locale.ROOT),
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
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
