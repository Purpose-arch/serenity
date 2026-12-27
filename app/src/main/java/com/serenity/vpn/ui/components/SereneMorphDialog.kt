package com.serenity.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneMonoFontFamily
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Scope provided to [SereneMorphDialog] and [SereneMorphMenu] content so action buttons
 * (cancel/save/delete/import/menu items) can trigger the reverse droplet morph before invoking callbacks.
 */
interface SereneMorphDialogScope {
    fun dismissWithMorph(afterClose: (() -> Unit)? = null)
}

/**
 * Unified Liquid Glass droplet morph implementation in Compose:
 * - Zero-relayout `drawBehind` platter (rounded capsule ↔ card/menu) running at full 120Hz.
 * - `withFrameNanos` clock is read strictly in `drawBehind` and `graphicsLayer` via [derivedStateOf]
 *   so inner `content` (text fields, lists, toggles, menu items) NEVER recomposes per frame.
 * - Matched coordinate spaces (`boundsInRoot`) + scaled inner clip radius so content corners
 *   never poke past the shrinking platter during dismiss.
 * - Android default dialog window animations and dim disabled so dismiss never flashes.
 */
@Composable
fun SereneMorphDialog(
    onDismiss: () -> Unit,
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: (() -> Unit)? = null,
    cardModifier: Modifier = Modifier,
    padding: Dp = SereneTokens.DialogPadding,
    content: @Composable SereneMorphDialogScope.(contentAlpha: Float) -> Unit,
) {
    SereneMorphSurface(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
        cardRadius = SereneTokens.DialogRadius,
        scrimMaxAlpha = 0.54f,
        anchoredMenuMode = false,
        cardModifier = cardModifier,
        padding = padding,
        content = content,
    )
}

/**
 * Unified anchored menu using the exact same [PrismPopupPhysics] droplet morph as [SereneMorphDialog].
 * Morphs physically out of [anchorBoundsInRoot] (e.g. `group ▾` or `⋮`) and folds back into it on dismiss.
 */
@Composable
internal fun SereneMorphMenu(
    onDismiss: () -> Unit,
    anchorBoundsInRoot: Rect?,
    onDismissStart: (() -> Unit)? = null,
    width: Dp? = null,
    minWidth: Dp = 176.dp,
    maxWidth: Dp = 248.dp,
    content: @Composable SereneMorphDialogScope.() -> Unit,
) {
    SereneMorphSurface(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
        cardRadius = 18.dp,
        scrimMaxAlpha = 0.30f,
        anchoredMenuMode = true,
        cardModifier = if (width != null) {
            Modifier.width(width)
        } else {
            Modifier.widthIn(min = minWidth, max = maxWidth).width(IntrinsicSize.Max)
        },
        padding = 6.dp,
    ) {
        content()
    }
}

@Composable
private fun SereneMorphSurface(
    onDismiss: () -> Unit,
    anchorBoundsInRoot: Rect?,
    onDismissStart: (() -> Unit)?,
    cardRadius: Dp,
    scrimMaxAlpha: Float,
    anchoredMenuMode: Boolean,
    cardModifier: Modifier,
    padding: Dp,
    content: @Composable SereneMorphDialogScope.(contentAlpha: Float) -> Unit,
) {
    val palette = LocalSerenePalette.current
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val parentContext = LocalContext.current
    val parentLayoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()

    val isClosing = remember { mutableStateOf(false) }
    val elapsedS = remember { mutableDoubleStateOf(0.0) }
    val closeElapsedS = remember { mutableDoubleStateOf(0.0) }
    val closingStart = remember { mutableStateOf<PrismPopupPhysics.MorphFrameState?>(null) }
    val cardBounds = remember { mutableStateOf(Rect.Zero) }
    val measuredMenuSize = remember { mutableStateOf(IntSize.Zero) }

    val screenW = with(density) { config.screenWidthDp.dp.toPx() }.coerceAtLeast(1f)
    val screenH = with(density) { config.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)
    val cardRadiusPx = with(density) { cardRadius.toPx() }
    val rimWidthPx = with(density) { 0.75.dp.toPx() }
    val menuGapPx = with(density) { 6.dp.toPx() }
    val screenEdgeMarginPx = with(density) { 16.dp.toPx() }
    val anchorShift = remember { mutableStateOf(Offset.Zero) }
    val safeAnchor = remember(anchorBoundsInRoot, anchorShift.value, screenW, screenH) {
        if (anchorBoundsInRoot != null && anchorBoundsInRoot.width > 0f && anchorBoundsInRoot.height > 0f) {
            val dx = anchorShift.value.x
            val dy = anchorShift.value.y
            Rect(
                left = (anchorBoundsInRoot.left + dx).coerceIn(0f, screenW),
                top = (anchorBoundsInRoot.top + dy).coerceIn(0f, screenH),
                right = (anchorBoundsInRoot.right + dx).coerceIn(0f, screenW),
                bottom = (anchorBoundsInRoot.bottom + dy).coerceIn(0f, screenH),
            )
        } else {
            null
        }
    }

    val fallbackCard = remember(screenW, screenH, density.density, anchoredMenuMode, safeAnchor) {
        if (anchoredMenuMode && safeAnchor != null) {
            val w = with(density) { 212.dp.toPx() }
            val h = with(density) { 150.dp.toPx() }
            val left = if (safeAnchor.center.x > screenW / 2f) {
                (safeAnchor.right - w).coerceIn(screenEdgeMarginPx, (screenW - w - screenEdgeMarginPx).coerceAtLeast(screenEdgeMarginPx))
            } else {
                safeAnchor.left.coerceIn(screenEdgeMarginPx, (screenW - w - screenEdgeMarginPx).coerceAtLeast(screenEdgeMarginPx))
            }
            val top = (safeAnchor.bottom + menuGapPx).coerceIn(screenEdgeMarginPx, (screenH - h - screenEdgeMarginPx).coerceAtLeast(screenEdgeMarginPx))
            Rect(left, top, left + w, top + h)
        } else {
            val marginH = with(density) { SereneTokens.DialogMarginH.toPx() }
            val w = (screenW - marginH * 2f).coerceAtLeast(100f)
            val h = (screenH * 0.45f).coerceAtLeast(180f)
            Rect(marginH, (screenH - h) / 2f, marginH + w, (screenH + h) / 2f)
        }
    }

    // Drive open spring clock using exact frame nanos (no artificial Tween approximation)
    LaunchedEffect(Unit) {
        if (reducedMotion) {
            elapsedS.doubleValue = PrismPopupPhysics.OPEN_DURATION_S
            return@LaunchedEffect
        }
        val startNs = withFrameNanos { it }
        while (!isClosing.value) {
            val nowNs = withFrameNanos { it }
            val t = (nowNs - startNs) / 1_000_000_000.0
            elapsedS.doubleValue = t
            if (t >= PrismPopupPhysics.OPEN_DURATION_S + 0.15) break
        }
    }

    val morphScope = remember(onDismiss, onDismissStart, scope, reducedMotion, safeAnchor, cardRadiusPx, density.density) {
        object : SereneMorphDialogScope {
            override fun dismissWithMorph(afterClose: (() -> Unit)?) {
                if (isClosing.value) return
                isClosing.value = true
                onDismissStart?.invoke()
                val currentCard = cardBounds.value
                if (currentCard.width > 0f && !reducedMotion) {
                    closingStart.value = PrismPopupPhysics.computeOpenFrame(
                        timeS = elapsedS.doubleValue,
                        card = currentCard,
                        anchor = safeAnchor,
                        cardRadiusPx = cardRadiusPx,
                        density = density.density,
                    )
                }
                scope.launch {
                    if (reducedMotion) {
                        afterClose?.invoke()
                        onDismiss()
                        return@launch
                    }
                    val startNs = withFrameNanos { it }
                    while (true) {
                        val nowNs = withFrameNanos { it }
                        val t = (nowNs - startNs) / 1_000_000_000.0
                        closeElapsedS.doubleValue = t
                        if (t >= PrismPopupPhysics.DISMISS_DURATION_S) break
                    }
                    if (isActive) {
                        afterClose?.invoke()
                        onDismiss()
                    }
                }
            }
        }
    }

    // Read strictly inside drawBehind & graphicsLayer so content never recomposes during open/close
    val frameState = remember(reducedMotion, safeAnchor, cardRadiusPx, density.density, fallbackCard) {
        derivedStateOf {
            val cb = cardBounds.value
            val effectiveCard = if (cb.width > 0f && cb.height > 0f) cb else fallbackCard
            when {
                reducedMotion -> PrismPopupPhysics.MorphFrameState(
                    platter = effectiveCard,
                    radiusPx = cardRadiusPx,
                    progress = 1.0,
                    contentAlpha = 1f,
                    contentScale = 1f,
                    scrimAlpha = 1f,
                    fillAlpha = 1f,
                )
                isClosing.value -> PrismPopupPhysics.computeReturnFrame(
                    timeS = closeElapsedS.doubleValue,
                    card = effectiveCard,
                    anchor = safeAnchor,
                    cardRadiusPx = cardRadiusPx,
                    density = density.density,
                    startOpening = closingStart.value,
                )
                else -> PrismPopupPhysics.computeOpenFrame(
                    timeS = elapsedS.doubleValue,
                    card = effectiveCard,
                    anchor = safeAnchor,
                    cardRadiusPx = cardRadiusPx,
                    density = density.density,
                )
            }
        }
    }

    val menuTargetOffset = remember(safeAnchor, measuredMenuSize.value, screenW, screenH, menuGapPx, screenEdgeMarginPx) {
        if (!anchoredMenuMode || safeAnchor == null) {
            IntOffset.Zero
        } else {
            val mw = measuredMenuSize.value.width.toFloat().takeIf { it > 0f } ?: with(density) { 212.dp.toPx() }
            val mh = measuredMenuSize.value.height.toFloat().takeIf { it > 0f } ?: with(density) { 150.dp.toPx() }
            val rawX = if (safeAnchor.center.x > screenW / 2f) safeAnchor.right - mw else safeAnchor.left
            val maxLeft = (screenW - mw - screenEdgeMarginPx).coerceAtLeast(screenEdgeMarginPx)
            val x = rawX.coerceIn(screenEdgeMarginPx, maxLeft)
            val belowY = safeAnchor.bottom + menuGapPx
            val y = if (belowY + mh + screenEdgeMarginPx <= screenH) {
                belowY
            } else {
                (safeAnchor.top - mh - menuGapPx).coerceAtLeast(screenEdgeMarginPx)
            }
            IntOffset(x.roundToInt(), y.roundToInt())
        }
    }

    Dialog(
        onDismissRequest = { morphScope.dismissWithMorph() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // Strip Android's default dialog window animation and dim so our morph controls 100% of open & close
        val dialogView = LocalView.current
        val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.let { w ->
                w.setDimAmount(0f)
                w.setWindowAnimations(0)
                w.setLayout(
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                )
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    val attrs = w.attributes
                    attrs.layoutInDisplayCutoutMode =
                        android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    w.attributes = attrs
                }
            }
        }

        CompositionLocalProvider(
            LocalContext provides parentContext,
            LocalConfiguration provides config,
            LocalLayoutDirection provides parentLayoutDirection,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned {
                        val hostDecor = (parentContext as? android.app.Activity)?.window?.decorView
                        if (hostDecor != null) {
                            val dlgLoc = IntArray(2)
                            val hostLoc = IntArray(2)
                            dialogView.getLocationOnScreen(dlgLoc)
                            hostDecor.getLocationOnScreen(hostLoc)
                            val next = Offset(
                                (hostLoc[0] - dlgLoc[0]).toFloat(),
                                (hostLoc[1] - dlgLoc[1]).toFloat(),
                            )
                            if (next != anchorShift.value) {
                                anchorShift.value = next
                            }
                        }
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { morphScope.dismissWithMorph() },
                    )
                    .drawBehind {
                        val frame = frameState.value
                        if (frame.scrimAlpha > 0.002f) {
                            drawRect(color = Color.Black.copy(alpha = scrimMaxAlpha * frame.scrimAlpha))
                        }
                        val cb = cardBounds.value
                        if (cb.width > 0f && cb.height > 0f && frame.fillAlpha > 0.005f) {
                            val cr = CornerRadius(frame.radiusPx, frame.radiusPx)
                            val topLeft = Offset(frame.platter.left, frame.platter.top)
                            val sz = Size(frame.platter.width, frame.platter.height)
                            val fillBaseAlpha = if (anchoredMenuMode) {
                                if (palette.isDark) 0.985f else 0.995f
                            } else {
                                palette.surfaceElevated.alpha
                            }
                            drawRoundRect(
                                color = palette.surfaceElevated.copy(alpha = fillBaseAlpha * frame.fillAlpha),
                                topLeft = topLeft,
                                size = sz,
                                cornerRadius = cr,
                            )
                            drawRoundRect(
                                color = palette.rimTop.copy(alpha = palette.rimTop.alpha * frame.fillAlpha),
                                topLeft = topLeft,
                                size = sz,
                                cornerRadius = cr,
                                style = Stroke(width = rimWidthPx),
                            )
                        }
                    }
                    .imePadding(),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = if (anchoredMenuMode && safeAnchor != null) Alignment.TopStart else Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .then(
                                if (anchoredMenuMode && safeAnchor != null) {
                                    Modifier.offset { menuTargetOffset }
                                } else {
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = SereneTokens.DialogMarginH)
                                },
                            )
                            .then(cardModifier)
                            .onGloballyPositioned { coords ->
                                if (anchoredMenuMode && coords.size != measuredMenuSize.value) {
                                    measuredMenuSize.value = coords.size
                                }
                                val b = coords.boundsInRoot()
                                if (!isClosing.value && b.width > 0f && b.height > 0f && b != cardBounds.value) {
                                    cardBounds.value = b
                                }
                            }
                            .graphicsLayer {
                                val cb = cardBounds.value
                                if (cb.width > 0f && cb.height > 0f) {
                                    val frame = frameState.value
                                    val isAnimating = isClosing.value || frame.progress < 0.999
                                    val clipRadiusPx = (frame.radiusPx / frame.contentScale.coerceAtLeast(0.08f))
                                        .coerceAtLeast(0f)
                                    translationX = frame.platter.center.x - cb.center.x
                                    translationY = frame.platter.center.y - cb.center.y
                                    scaleX = frame.contentScale
                                    scaleY = frame.contentScale
                                    shape = RoundedCornerShape(clipRadiusPx.toDp())
                                    clip = isAnimating
                                    alpha = frame.contentAlpha
                                } else {
                                    alpha = if (reducedMotion) 1f else 0f
                                }
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .padding(padding),
                        verticalArrangement = Arrangement.spacedBy(if (anchoredMenuMode) 2.dp else 0.dp),
                    ) {
                        morphScope.content(1f)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SereneMorphMenuItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    selected: Boolean = false,
    destructive: Boolean = false,
    countText: String? = null,
    trailingActionIcon: ImageVector? = null,
    trailingActionDesc: String? = null,
    onTrailingAction: (() -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val itemShape = RoundedCornerShape(12.dp)
    val bg by animateColorAsState(
        targetValue = when {
            pressed && destructive -> palette.danger.copy(alpha = 0.14f)
            pressed -> palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.85f else 0.95f)
            selected -> palette.accentSoft
            else -> Color.Transparent
        },
        animationSpec = tween(120),
        label = "MorphMenuItemBg",
    )
    val fg = when {
        destructive -> palette.danger
        selected -> palette.accent
        else -> palette.textPrimary
    }
    val iconTint = when {
        destructive -> palette.danger
        selected -> palette.accent
        else -> palette.textSecondary
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 40.dp)
            .clip(itemShape)
            .background(bg, itemShape)
            .semantics { role = Role.Button }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp),
                )
            } else if (selected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(palette.accent),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (countText != null || (trailingActionIcon != null && onTrailingAction != null)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 6.dp),
            ) {
                if (countText != null) {
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = SereneMonoFontFamily,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (selected) palette.accent else palette.textSecondary,
                        maxLines = 1,
                    )
                }
                if (trailingActionIcon != null && onTrailingAction != null) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(SereneShapes.Capsule)
                            .background(palette.surfaceSubtle.copy(alpha = 0.6f), SereneShapes.Capsule)
                            .sereneClickable(onClick = onTrailingAction),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = trailingActionIcon,
                            contentDescription = trailingActionDesc,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SereneMorphMenuDivider(
    modifier: Modifier = Modifier,
) {
    SereneHairlineDivider(
        modifier = modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
