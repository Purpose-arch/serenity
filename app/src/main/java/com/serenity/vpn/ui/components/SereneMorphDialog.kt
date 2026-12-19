package com.serenity.vpn.ui.components

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneTokens
import kotlinx.coroutines.launch

/**
 * Scope provided to [SereneMorphDialog] content so action buttons (cancel/save/delete/import)
 * can trigger the reverse FlClash droplet morph before invoking callbacks.
 */
interface SereneMorphDialogScope {
    fun dismissWithMorph(afterClose: (() -> Unit)? = null)
}

/**
 * 1:1 Compose implementation of FlClash's `prism_ui/lib/popup.dart` morph:
 * - Zero-relayout `drawBehind` platter (rounded capsule ↔ card) running at full 120Hz.
 * - `withFrameNanos` clock is read strictly in `drawBehind` and `graphicsLayer` via [derivedStateOf]
 *   so the dialog's inner `content` (text fields, lists, toggles) NEVER recomposes per frame.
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
    val palette = LocalSerenePalette.current
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()

    val isClosing = remember { mutableStateOf(false) }
    val elapsedS = remember { mutableDoubleStateOf(0.0) }
    val closeElapsedS = remember { mutableDoubleStateOf(0.0) }
    val closingStart = remember { mutableStateOf<PrismPopupPhysics.MorphFrameState?>(null) }
    val cardBounds = remember { mutableStateOf(Rect.Zero) }

    val screenW = with(density) { config.screenWidthDp.dp.toPx() }.coerceAtLeast(1f)
    val screenH = with(density) { config.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)
    val cardRadiusPx = with(density) { SereneTokens.DialogRadius.toPx() }
    val rimWidthPx = with(density) { 0.85.dp.toPx() }
    val safeAnchor = remember(anchorBoundsInRoot, screenW, screenH) {
        if (anchorBoundsInRoot != null && anchorBoundsInRoot.width > 0f && anchorBoundsInRoot.height > 0f) {
            Rect(
                left = anchorBoundsInRoot.left.coerceIn(0f, screenW),
                top = anchorBoundsInRoot.top.coerceIn(0f, screenH),
                right = anchorBoundsInRoot.right.coerceIn(0f, screenW),
                bottom = anchorBoundsInRoot.bottom.coerceIn(0f, screenH),
            )
        } else {
            null
        }
    }

    val fallbackCard = remember(screenW, screenH, density.density) {
        val marginH = 16f * density.density
        val w = (screenW - marginH * 2f).coerceAtLeast(100f)
        val h = (screenH * 0.45f).coerceAtLeast(180f)
        Rect(marginH, (screenH - h) / 2f, marginH + w, (screenH + h) / 2f)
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
                    afterClose?.invoke()
                    onDismiss()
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
                    contentBlurPx = 0f,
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

    val settledShape = remember { RoundedCornerShape(SereneTokens.DialogRadius) }

    Dialog(
        onDismissRequest = { morphScope.dismissWithMorph() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // Strip Android's default dialog window animation and dim so our morph controls 100% of open & close
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.setDimAmount(0f)
            dialogWindow?.setWindowAnimations(0)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { morphScope.dismissWithMorph() },
                )
                .drawBehind {
                    val frame = frameState.value
                    if (frame.scrimAlpha > 0.002f) {
                        drawRect(color = Color.Black.copy(alpha = 0.42f * frame.scrimAlpha))
                    }
                    val cb = cardBounds.value
                    if (cb.width > 0f && cb.height > 0f && frame.fillAlpha > 0.005f) {
                        val cr = CornerRadius(frame.radiusPx, frame.radiusPx)
                        val topLeft = Offset(frame.platter.left, frame.platter.top)
                        val sz = Size(frame.platter.width, frame.platter.height)
                        drawRoundRect(
                            color = palette.surfaceElevated.copy(alpha = palette.surfaceElevated.alpha * frame.fillAlpha),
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
            // Full-size measured content layer clipped & scaled strictly in graphicsLayer (zero recomposition!)
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SereneTokens.DialogMarginH)
                        .then(cardModifier)
                        .onGloballyPositioned { coords ->
                            val b = coords.boundsInRoot()
                            if (!isClosing.value && b.width > 0f && b.height > 0f && b != cardBounds.value) {
                                cardBounds.value = b
                            }
                        }
                        .graphicsLayer {
                            val cb = cardBounds.value
                            if (cb.width > 0f && cb.height > 0f) {
                                val frame = frameState.value
                                val clipRadiusPx = (frame.radiusPx / frame.contentScale.coerceAtLeast(0.08f))
                                    .coerceAtLeast(0f)
                                translationX = frame.platter.center.x - cb.center.x
                                translationY = frame.platter.center.y - cb.center.y
                                scaleX = frame.contentScale
                                scaleY = frame.contentScale
                                shape = RoundedCornerShape(clipRadiusPx.toDp())
                                clip = true
                                alpha = frame.contentAlpha
                                renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && frame.contentBlurPx > 0.4f) {
                                    RenderEffect.createBlurEffect(
                                        frame.contentBlurPx,
                                        frame.contentBlurPx,
                                        Shader.TileMode.CLAMP,
                                    ).asComposeRenderEffect()
                                } else {
                                    null
                                }
                            } else {
                                alpha = 1f
                            }
                        }
                        .clip(settledShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .padding(padding),
                ) {
                    morphScope.content(1f)
                }
            }
        }
    }
}
