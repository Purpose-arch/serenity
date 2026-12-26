package com.serenity.vpn.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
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
import com.serenity.vpn.ui.components.SereneFadingText
import com.serenity.vpn.ui.components.SereneGlassPillChip
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SmoothOdometerText
import com.serenity.vpn.ui.components.SmoothRollingText
import com.serenity.vpn.ui.components.SereneGlassTokens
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
    LaunchedEffect(subscriptions) {
        val validIds = subscriptions.mapTo(HashSet(subscriptions.size)) { it.id }
        editButtonBounds.keys.retainAll(validIds)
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
                text = stringResource(R.string.tab_subscriptions).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SereneGlassPillChip(
                    label = "qr",
                    selected = false,
                    onClick = {
                        val opts = com.journeyapps.barcodescanner.ScanOptions()
                            .setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                            .setBeepEnabled(false)
                            .setOrientationLocked(false)
                            .setPrompt(context.getString(R.string.qr_scan).lowercase())
                        qrScanLauncher.launch(opts)
                    },
                )
                if (hasRefreshable) {
                    Box(
                        modifier = Modifier
                            .size(SereneTokens.IconButtonSize)
                            .semantics(mergeDescendants = true) { role = Role.Button }
                            .sereneTactileCapsule(
                                shape = SereneShapes.Capsule,
                                pressScale = 1.08f,
                                glowColor = palette.glow,
                                glowAlpha = 0.16f,
                            )
                            .sereneGlass(
                                shape = SereneShapes.Capsule,
                                fillColor = palette.surfaceGlass,
                                rimTop = palette.rimTop,
                                rimBottom = palette.rimBottom,
                                specularTopAlpha = SereneGlassTokens.SPECULAR_TOP_BUTTON,
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = !isBusy,
                            ) { onRefreshAll() },
                        contentAlignment = Alignment.Center,
                    ) {
                        SpinningRefreshIcon(
                            spinning = isBusy,
                            contentDescription = stringResource(R.string.action_refresh_all),
                            tint = if (isBusy) palette.accent else palette.textPrimary,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(SereneTokens.IconButtonSize)
                        .semantics(mergeDescendants = true) { role = Role.Button }
                        .onGloballyPositioned { coords ->
                            plusButtonBounds = coords.boundsInRoot()
                        }
                        .sereneTactileCapsule(
                            shape = SereneShapes.Capsule,
                            pressScale = 1.08f,
                            glowColor = palette.glow,
                            glowAlpha = 0.16f,
                        )
                        .sereneGlass(
                            shape = SereneShapes.Capsule,
                            fillColor = palette.surfaceGlass,
                            rimTop = palette.rimTop,
                            rimBottom = palette.rimBottom,
                            specularTopAlpha = SereneGlassTokens.SPECULAR_TOP_BUTTON,
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { showAddDialog = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = SereneIcons.Plus,
                        contentDescription = stringResource(R.string.action_add_sub),
                        tint = palette.textPrimary,
                        modifier = Modifier
                            .size(SereneTokens.IconRow)
                            .graphicsLayer { rotationZ = plusRotation },
                    )
                }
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
                            text = stringResource(R.string.status_loading).lowercase(),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accent,
                        )
                    }
                }
                stateKey.startsWith("banner:") -> {
                    Text(
                        text = stateKey.removePrefix("banner:").lowercase(),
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SereneTokens.ScreenPaddingH)
                        .sereneRowSurface(
                            shape = SereneShapes.Outer,
                            fillColor = palette.surfaceRow,
                            borderColor = palette.rimTop,
                        )
                        .padding(SereneTokens.Space24),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                ) {
                    Icon(
                        imageVector = SereneIcons.Subscriptions,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(R.string.subs_empty).lowercase(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textSecondary,
                    )
                    SereneGlassPillChip(
                        label = stringResource(R.string.action_add_sub).lowercase(),
                        selected = false,
                        onClick = { showAddDialog = true },
                    )
                }
            } else {
                val nowSec = remember(subscriptions) { System.currentTimeMillis() / 1000L }
                val gbFormat = stringResource(R.string.unit_gb)
                val mbFormat = stringResource(R.string.unit_mb)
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
                items(subscriptions, key = { it.id }) { sub ->
                    val targetRatio = if (sub.usedBytes != null && sub.totalBytes != null && sub.totalBytes > 0L) {
                        (sub.usedBytes.toFloat() / sub.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else null
                    val animRatio by animateFloatAsState(
                        targetValue = targetRatio ?: 0f,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = 260f),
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
                        verticalArrangement = Arrangement.spacedBy(SereneTokens.CardInnerGap),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SereneFadingText(
                                text = sub.title.lowercase(),
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            SmoothRollingText(
                                text = stringResource(R.string.subs_nodes_count, sub.nodeCount).lowercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.textSecondary,
                                coalesceMs = 40L,
                            )
                        }

                        if (sub.usedBytes != null && sub.totalBytes != null && sub.totalBytes > 0L) {
                            val trafficWarn = (targetRatio ?: 0f) >= 0.90f
                            val trafficDanger = (targetRatio ?: 0f) >= 0.98f
                            val barColor = when {
                                trafficDanger -> palette.danger
                                trafficWarn -> palette.warning
                                else -> palette.accent
                            }
                            SmoothOdometerText(
                                text = "${formatBytesCompact(sub.usedBytes, gbFormat, mbFormat)} / ${formatBytesCompact(sub.totalBytes, gbFormat, mbFormat)}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (trafficWarn) barColor else palette.textSecondary,
                            )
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

                        sub.expireTimestampSec?.takeIf { it > 0L }?.let { sec ->
                            val remainingSec = sec - nowSec
                            val expireColor = when {
                                remainingSec <= 0L -> palette.danger
                                remainingSec <= 3L * 86_400L -> palette.warning
                                else -> palette.textSecondary
                            }
                            val dateStr = remember(sec, context) {
                                DateFormat.getMediumDateFormat(context).format(Date(sec * 1000L))
                            }
                            Text(
                                text = stringResource(R.string.subs_expires, dateStr).lowercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = expireColor,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }

                        if (sub.requestsHwid) {
                            Row(horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8)) {
                                SereneGlassPillChip(
                                    label = stringResource(
                                        if (sub.sendHwidEnabled) R.string.subs_hwid_on else R.string.subs_hwid_off,
                                    ).lowercase(),
                                    selected = sub.sendHwidEnabled,
                                    onClick = { onToggleHwid(sub.id) },
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.6.dp)
                                .background(palette.textSecondary.copy(alpha = 0.14f)),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (sub.url.isNotBlank()) {
                                Box(modifier = Modifier.graphicsLayer { alpha = if (isBusy) 0.45f else 1f }) {
                                    SereneGlassPillChip(
                                        label = stringResource(R.string.action_refresh).lowercase(),
                                        selected = false,
                                        onClick = { if (!isBusy) onRefreshSubscription(sub) },
                                    )
                                }
                            } else {
                                Box(Modifier)
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (sub.url.isNotBlank()) {
                                    SereneGlassPillChip(
                                        label = "qr",
                                        selected = false,
                                        onClick = { qrSub = sub },
                                    )
                                }
                                Box(
                                    modifier = Modifier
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
                                            fillColor = palette.surfaceSubtle.copy(alpha = 0.65f),
                                        )
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { editingSub = sub }
                                        .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.Space8),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = SereneIcons.Edit,
                                        contentDescription = stringResource(R.string.action_edit),
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(SereneTokens.IconInline),
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) { role = Role.Button }
                                        .sereneTactileCapsule(
                                            shape = SereneShapes.Capsule,
                                            pressScale = 1.06f,
                                            glowColor = if (isArmed) palette.danger else palette.glow,
                                        glowAlpha = 0.14f,
                                    )
                                    .sereneRowSurface(
                                        shape = SereneShapes.Capsule,
                                        fillColor = if (isArmed) palette.danger.copy(alpha = 0.14f) else palette.surfaceSubtle.copy(alpha = 0.65f),
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        if (isArmed) {
                                            armedDeleteId = null
                                            onDeleteSubscription(sub.id)
                                        } else {
                                            armedDeleteId = sub.id
                                        }
                                    }
                                    .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.Space8),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space4),
                            ) {
                                Icon(
                                    imageVector = SereneIcons.Trash,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = trashTint,
                                    modifier = Modifier.size(SereneTokens.IconInline),
                                )
                                AnimatedVisibility(
                                    visible = isArmed,
                                    enter = androidx.compose.animation.expandHorizontally(SereneMotion.ResizeSpring) + fadeIn(tween(180, easing = SereneMotion.FluidSheetEase)),
                                    exit = androidx.compose.animation.shrinkHorizontally(SereneMotion.CollapseHorizontalTween) + fadeOut(SereneMotion.ExitFadeHorizontalTween),
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_delete).lowercase(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.danger,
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
