package com.serenity.vpn.ui.screens

import java.util.Locale

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeDisplaySettings
import com.serenity.vpn.core.subgroup.CountryDictionary
import com.serenity.vpn.core.subgroup.NodeDisplayFormatter
import com.serenity.vpn.data.NodeLatencyTester
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.CountryFlagBadge
import com.serenity.vpn.ui.components.SereneFadingText
import com.serenity.vpn.ui.components.SereneGlassTokens
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SmoothOdometerText
import com.serenity.vpn.ui.components.SmoothRollingText
import com.serenity.vpn.ui.components.rememberPrefersReducedMotion
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneFocusable
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons
import kotlinx.coroutines.delay

internal fun latencyColor(ms: Int?, palette: SerenePalette): Color = when {
    ms == null -> palette.textSecondary
    ms == NodeLatencyTester.TIMEOUT_MS || ms <= 0 -> palette.danger
    ms < 130 -> palette.connected
    ms < 280 -> palette.warning
    else -> palette.danger
}

private enum class RefreshButtonState {
    IDLE,
    TESTING,
    DONE,
}

@Composable
internal fun SereneRefreshProgressButton(
    isTestingLatency: Boolean,
    pingProgress: Pair<Int, Int>?,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pullProgress: Float = 0f,
) {
    val palette = LocalSerenePalette.current
    val reducedMotion = rememberPrefersReducedMotion()
    var wasTesting by remember { mutableStateOf(false) }
    var showDoneFlash by remember { mutableStateOf(false) }

    LaunchedEffect(isTestingLatency) {
        if (wasTesting && !isTestingLatency) {
            showDoneFlash = true
            delay(750L)
            showDoneFlash = false
        }
        if (isTestingLatency) {
            showDoneFlash = false
        }
        wasTesting = isTestingLatency
    }

    val visualState = when {
        isTestingLatency -> RefreshButtonState.TESTING
        showDoneFlash -> RefreshButtonState.DONE
        else -> RefreshButtonState.IDLE
    }

    val pct = remember(pingProgress) {
        val pair = pingProgress
        if (pair == null || pair.second <= 0) {
            0
        } else {
            ((pair.first.toFloat() / pair.second.toFloat()) * 100f).toInt().coerceIn(0, 100)
        }
    }

    val targetWidth = if (visualState == RefreshButtonState.TESTING) 64.dp else SereneTokens.IconButtonSize
    val buttonWidth by animateDpAsState(
        targetValue = targetWidth,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.78f, stiffness = 360f),
        label = "RefreshCapsuleWidth",
    )
    val clampedPull = pullProgress.coerceIn(0f, 1.35f)
    val pullRatio = clampedPull.coerceIn(0f, 1f)
    val pullArmed = clampedPull >= 1f && visualState == RefreshButtonState.IDLE
    val idleFill = lerp(palette.surfaceGlass, palette.accentSoft, pullRatio * 0.65f)
    val idleRim = lerp(palette.rimTop, palette.accent.copy(alpha = 0.55f), pullRatio)

    val fillColor by animateColorAsState(
        targetValue = when (visualState) {
            RefreshButtonState.TESTING -> palette.accentSoft
            RefreshButtonState.DONE -> palette.connected.copy(alpha = 0.16f)
            RefreshButtonState.IDLE -> if (pullArmed) palette.accentSoft else idleFill
        },
        animationSpec = SereneMotion.ColorTween,
        label = "RefreshCapsuleFill",
    )
    val rimTopColor by animateColorAsState(
        targetValue = when (visualState) {
            RefreshButtonState.TESTING -> palette.accent.copy(alpha = 0.55f)
            RefreshButtonState.DONE -> palette.connected.copy(alpha = 0.55f)
            RefreshButtonState.IDLE -> if (pullArmed) palette.accent.copy(alpha = 0.62f) else idleRim
        },
        animationSpec = SereneMotion.ColorTween,
        label = "RefreshCapsuleRim",
    )

    Box(
        modifier = modifier
            .width(buttonWidth)
            .height(SereneTokens.IconButtonSize)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .sereneTactileCapsule(
                shape = SereneShapes.Capsule,
                pressScale = 1.08f,
                glowColor = when (visualState) {
                    RefreshButtonState.TESTING -> palette.accent
                    RefreshButtonState.DONE -> palette.connected
                    RefreshButtonState.IDLE -> palette.glow
                },
                glowAlpha = 0.16f,
            )
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = fillColor,
                rimTop = rimTopColor,
                rimBottom = palette.rimBottom,
                specularTopAlpha = SereneGlassTokens.SPECULAR_TOP_BUTTON,
            )
            .sereneClickable(enabled = !isTestingLatency, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = visualState,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (fadeIn(tween(180, easing = SereneMotion.ButterEase)) +
                        scaleIn(spring(dampingRatio = 0.74f, stiffness = 420f), initialScale = 0.82f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.82f))
                }
            },
            label = "RefreshCapsuleContent",
        ) { state ->
            when (state) {
                RefreshButtonState.TESTING -> {
                    SmoothOdometerText(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.accent,
                        coalesceMs = 60L,
                    )
                }
                RefreshButtonState.DONE -> {
                    Icon(
                        imageVector = SereneIcons.Check,
                        contentDescription = contentDescription,
                        tint = palette.connected,
                        modifier = Modifier.size(SereneTokens.IconInline),
                    )
                }
                RefreshButtonState.IDLE -> {
                    val iconTint = lerp(palette.textPrimary, palette.accent, pullRatio)
                    val iconRotation = if (reducedMotion) 0f else clampedPull * 280f
                    val iconScale = if (reducedMotion) 1f else 1f + pullRatio * 0.14f
                    Icon(
                        imageVector = SereneIcons.Refresh,
                        contentDescription = contentDescription,
                        tint = iconTint,
                        modifier = Modifier
                            .size(SereneTokens.IconInline)
                            .graphicsLayer {
                                rotationZ = iconRotation
                                scaleX = iconScale
                                scaleY = iconScale
                            },
                    )
                }
            }
        }
    }
}

@Composable
internal fun LatencyBadge(
    latencyMs: Int?,
    color: Color,
    useOdometer: Boolean = false,
    isPending: Boolean = false,
) {
    val palette = LocalSerenePalette.current
    val reducedMotion = rememberPrefersReducedMotion()
    val animColor by animateColorAsState(
        targetValue = color,
        animationSpec = SereneMotion.ColorTween,
        label = "LatencyBadgeColor",
    )
    val badgeMode = when {
        isPending -> 1
        latencyMs != null -> 2
        else -> 0
    }

    AnimatedContent(
        targetState = badgeMode,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                (fadeIn(tween(200, easing = SereneMotion.ButterEase)) +
                    scaleIn(spring(dampingRatio = 0.72f, stiffness = 420f), initialScale = 0.86f)) togetherWith
                    (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.9f))
            }
        },
        label = "LatencyBadgeState",
    ) { mode ->
        when (mode) {
            1 -> {
                val pulseAlpha = if (reducedMotion) {
                    0.55f
                } else {
                    val pulse = rememberInfiniteTransition(label = "LatencyPendingPulse")
                    pulse.animateFloat(
                        initialValue = 0.36f,
                        targetValue = 0.84f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(720, easing = SereneMotion.ButterEase),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "LatencyPendingAlpha",
                    ).value
                }
                Box(
                    modifier = Modifier
                        .graphicsLayer { alpha = pulseAlpha }
                        .background(palette.textSecondary.copy(alpha = 0.12f), SereneShapes.Capsule)
                        .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.BadgePaddingV),
                ) {
                    Text(
                        text = "···",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textSecondary,
                    )
                }
            }
            2 -> {
                val ms = latencyMs ?: return@AnimatedContent
                val text = if (ms == NodeLatencyTester.TIMEOUT_MS || ms <= 0) {
                    stringResource(R.string.servers_ms_timeout).lowercase(Locale.ROOT)
                } else {
                    stringResource(R.string.servers_ms, ms).lowercase(Locale.ROOT)
                }
                Box(
                    modifier = Modifier
                        .background(animColor.copy(alpha = 0.12f), SereneShapes.Capsule)
                        .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.BadgePaddingV),
                ) {
                    if (useOdometer) {
                        SmoothOdometerText(
                            text = text,
                            style = MaterialTheme.typography.labelMedium,
                            color = animColor,
                            coalesceMs = 80L,
                        )
                    } else {
                        SmoothRollingText(
                            text = text,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = com.serenity.vpn.theme.SereneMonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            color = animColor,
                            coalesceMs = 90L,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SpinningRefreshIcon(
    spinning: Boolean,
    contentDescription: String?,
    tint: Color,
) {
    if (spinning) {
        val spin = rememberInfiniteTransition(label = "PingSpin")
        val spinDeg by spin.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "PingSpinDeg",
        )
        Icon(
            imageVector = SereneIcons.Refresh,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(SereneTokens.IconInline)
                .graphicsLayer { rotationZ = spinDeg },
        )
    } else {
        Icon(
            imageVector = SereneIcons.Refresh,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(SereneTokens.IconInline),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SubgroupPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val bg by animateColorAsState(
        targetValue = if (selected) palette.accentSoft else palette.surfaceRow,
        animationSpec = SereneMotion.ColorTween,
        label = "SubgroupPillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.textSecondary,
        animationSpec = SereneMotion.ColorTween,
        label = "SubgroupPillFg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) palette.accent.copy(alpha = 0.45f) else palette.rimTop,
        animationSpec = SereneMotion.ColorTween,
        label = "SubgroupPillBorder",
    )
    Box(
        modifier = modifier
            .sereneTactileCapsule(
                shape = SereneShapes.Capsule,
                pressScale = 1.055f,
                maxDragDp = 4f,
                glowColor = palette.accent,
                glowAlpha = 0.16f,
            )
            .sereneRowSurface(
                shape = SereneShapes.Capsule,
                fillColor = bg,
                borderColor = border,
                borderWidth = 0.65.dp,
            )
            .sereneFocusable(shape = SereneShapes.Capsule)
            .combinedClickable(
                interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = SereneTokens.PillPaddingH, vertical = SereneTokens.PillPaddingV),
    ) {
        SmoothRollingText(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            coalesceMs = 40L,
        )
    }
}

@Composable
internal fun ServerNodeRow(
    node: Node,
    isSelected: Boolean,
    itemShape: Shape,
    nodeLatency: Int?,
    displaySettings: NodeDisplaySettings,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    isPending: Boolean = false,
    compactRows: Boolean = false,
) {
    val palette = LocalSerenePalette.current
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberPrefersReducedMotion()
    val badgeColor = latencyColor(nodeLatency, palette)
    val nodeIso = remember(node.countryCode, node.name) {
        node.countryCode?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
            ?: CountryDictionary.detectCountryCode(node.name)
    }
    val rowAlpha by animateFloatAsState(
        targetValue = if (isPending) 0.62f else 1f,
        animationSpec = if (reducedMotion) tween(0) else tween(260, easing = SereneMotion.ButterEase),
        label = "ServerRowAlpha_${node.nodeId}",
    )
    val flagScale by animateFloatAsState(
        targetValue = if (isSelected) 1.02f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 440f),
        label = "ServerFlagScale_${node.nodeId}",
    )
    val rowBg by animateColorAsState(
        targetValue = if (isSelected) palette.accentSoft else palette.surfaceRow,
        animationSpec = SereneMotion.ColorTween,
        label = "ServerRowBg_${node.nodeId}",
    )
    val rowBorder by animateColorAsState(
        targetValue = if (isSelected) palette.accent.copy(alpha = 0.48f) else Color.Transparent,
        animationSpec = SereneMotion.ColorTween,
        label = "ServerRowBorder_${node.nodeId}",
    )
    val titleColor by animateColorAsState(
        targetValue = if (isSelected) palette.accent else palette.textPrimary,
        animationSpec = SereneMotion.ColorTween,
        label = "ServerTitleColor_${node.nodeId}",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = if (compactRows) 44.dp else SereneTokens.RowMinHeight)
            .graphicsLayer { alpha = rowAlpha }
            .sereneTactileCapsule(
                shape = itemShape,
                pressScale = 1.015f,
                maxDragDp = 3f,
                glowColor = if (isSelected) palette.accent else palette.glow,
                glowAlpha = 0.12f,
            )
            .sereneRowSurface(
                shape = itemShape,
                fillColor = rowBg,
                borderColor = rowBorder,
                borderWidth = 0.8.dp,
            )
            .sereneClickable {
                if (!isSelected) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onSelect()
            }
            .padding(
                horizontal = SereneTokens.RowPaddingH,
                vertical = if (compactRows) 8.dp else SereneTokens.RowPaddingV,
            ),
        horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CountryFlagBadge(
            countryCode = nodeIso,
            height = 17.dp,
            cornerRadius = 4.dp,
            modifier = Modifier.graphicsLayer {
                scaleX = flagScale
                scaleY = flagScale
            },
        )
        val rowDisplay = remember(node.nodeId, node.name, node.protocol, node.countryCode, displaySettings) {
            NodeDisplayFormatter.format(node, displaySettings)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SereneFadingText(
                text = rowDisplay.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                color = titleColor,
                maxLines = 1,
            )
            if (rowDisplay.subtitle.isNotEmpty()) {
                SereneFadingText(
                    text = rowDisplay.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                    maxLines = 1,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
        ) {
            LatencyBadge(
                latencyMs = nodeLatency,
                color = badgeColor,
                useOdometer = true,
                isPending = isPending,
            )
            AnimatedVisibility(
                visible = isSelected,
                enter = scaleIn(spring(dampingRatio = 0.68f, stiffness = 460f)) + fadeIn(tween(160)),
                exit = scaleOut(SereneMotion.ExitPopScaleTween, targetScale = 0.68f) + fadeOut(SereneMotion.ExitPopFadeTween),
            ) {
                Icon(
                    imageVector = SereneIcons.Check,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(SereneTokens.IconInline),
                )
            }
        }
    }
}
