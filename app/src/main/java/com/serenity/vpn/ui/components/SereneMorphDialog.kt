package com.serenity.vpn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneTokens
import kotlinx.coroutines.launch

/**
 * Scope provided to [SereneMorphDialog] content so action buttons (cancel/save/delete/import)
 * can trigger the reverse morph collapse back into the anchor button before invoking callbacks.
 */
interface SereneMorphDialogScope {
    fun dismissWithMorph(afterClose: (() -> Unit)? = null)
}

/**
 * True FlClash-style button-to-card morph dialog:
 * - Starts at the EXACT pixel center and capsule size of [anchorBoundsInRoot] (e.g. the `+` button)
 * - Expands both X & Y dimensions smoothly from the button straight into the modal card
 * - Morphs corner radius cleanly from button circle/capsule (`startRadius`) to `28.dp`
 * - Fades the dimmed scrim in sync and reveals inner content smoothly once the card opens
 * - Collapses cleanly back into the exact `+` button on scrim tap, back press, or action button
 */
@Composable
fun SereneMorphDialog(
    onDismiss: () -> Unit,
    anchorBoundsInRoot: Rect? = null,
    cardModifier: Modifier = Modifier,
    padding: Dp = SereneTokens.DialogPadding,
    content: @Composable SereneMorphDialogScope.(contentAlpha: Float) -> Unit,
) {
    val palette = LocalSerenePalette.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var isClosing by remember { mutableStateOf(false) }

    val progress = remember { Animatable(0f) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    var cardTopLeftX by remember { mutableFloatStateOf(0f) }
    var cardTopLeftY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.86f,
                stiffness = 360f,
            ),
        )
    }

    val morphScope = remember(onDismiss, scope) {
        object : SereneMorphDialogScope {
            override fun dismissWithMorph(afterClose: (() -> Unit)?) {
                if (isClosing) return
                isClosing = true
                scope.launch {
                    progress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(
                            durationMillis = 200,
                            easing = SereneMotion.ButterEase,
                        ),
                    )
                    afterClose?.invoke()
                    onDismiss()
                }
            }
        }
    }

    val p = progress.value.coerceIn(0f, 1.05f)
    val clamped = p.coerceIn(0f, 1f)
    val contentAlpha = ((clamped - 0.28f) / 0.58f).coerceIn(0f, 1f)

    val startRadiusDp = remember(anchorBoundsInRoot, density) {
        if (anchorBoundsInRoot != null && anchorBoundsInRoot.height > 0f) {
            with(density) { (anchorBoundsInRoot.height / 2f).toDp() }.coerceIn(22.dp, 48.dp)
        } else {
            24.dp
        }
    }
    val cornerRadius = lerp(startRadiusDp, 28.dp, clamped)

    val hasGeometry = anchorBoundsInRoot != null && cardSize.width > 0 && cardSize.height > 0
    val deltaX = if (hasGeometry) {
        val cardCenterX = cardTopLeftX + cardSize.width / 2f
        anchorBoundsInRoot!!.center.x - cardCenterX
    } else {
        0f
    }
    val deltaY = if (hasGeometry) {
        val cardCenterY = cardTopLeftY + cardSize.height / 2f
        anchorBoundsInRoot!!.center.y - cardCenterY
    } else {
        -60f
    }
    val startScaleX = if (hasGeometry) {
        (anchorBoundsInRoot!!.width / cardSize.width).coerceIn(0.10f, 0.90f)
    } else {
        0.82f
    }
    val startScaleY = if (hasGeometry) {
        (anchorBoundsInRoot!!.height / cardSize.height).coerceIn(0.08f, 0.90f)
    } else {
        0.82f
    }
    val scaleXVal = startScaleX + (1f - startScaleX) * p
    val scaleYVal = startScaleY + (1f - startScaleY) * p

    Dialog(
        onDismissRequest = { morphScope.dismissWithMorph() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f * clamped))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { morphScope.dismissWithMorph() },
                )
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SereneTokens.DialogMarginH)
                    .then(cardModifier)
                    .onGloballyPositioned { coords ->
                        cardSize = coords.size
                        val pos = coords.positionInRoot()
                        cardTopLeftX = pos.x
                        cardTopLeftY = pos.y
                    }
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0.5f)
                        translationX = deltaX * (1f - p)
                        translationY = deltaY * (1f - p)
                        scaleX = scaleXVal
                        scaleY = scaleYVal
                        alpha = (clamped * 2.2f).coerceIn(0f, 1f)
                    }
                    .sereneRowSurface(
                        shape = RoundedCornerShape(cornerRadius),
                        fillColor = palette.surfaceElevated,
                        borderColor = palette.rimTop,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(padding),
            ) {
                morphScope.content(contentAlpha)
            }
        }
    }
}
