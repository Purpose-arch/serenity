package com.serenity.vpn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
 * Reusable FlClash-inspired OpenContainer-style morph dialog:
 * - Expands smoothly out of [anchorBoundsInRoot] (e.g. a top-right `+` capsule button)
 * - Morphs corner radius smoothly from capsule (`42.dp`) to modal (`28.dp`)
 * - Fades the dimmed scrim in sync with expansion
 * - Fades and rises inner content slightly after the frame expands
 * - Collapses cleanly back into the anchor on scrim tap, back press, or action button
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
                dampingRatio = 0.80f,
                stiffness = 340f,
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
                            durationMillis = 210,
                            easing = SereneMotion.ButterEase,
                        ),
                    )
                    afterClose?.invoke()
                    onDismiss()
                }
            }
        }
    }

    val p = progress.value.coerceIn(0f, 1.15f)
    val clamped = p.coerceIn(0f, 1f)
    val contentAlpha = ((clamped - 0.20f) / 0.65f).coerceIn(0f, 1f)
    val cornerRadius = lerp(42.dp, 28.dp, clamped)

    val deltaX = if (anchorBoundsInRoot != null && cardSize.width > 0) {
        val cardCenterX = cardTopLeftX + cardSize.width / 2f
        anchorBoundsInRoot.center.x - cardCenterX
    } else {
        0f
    }
    val deltaY = if (anchorBoundsInRoot != null && cardSize.height > 0) {
        val cardCenterY = cardTopLeftY + cardSize.height / 2f
        anchorBoundsInRoot.center.y - cardCenterY
    } else {
        -110f
    }

    val cardScale = if (anchorBoundsInRoot != null && cardSize.width > 0) {
        val startScale = (anchorBoundsInRoot.width / cardSize.width).coerceIn(0.14f, 0.35f)
        startScale + (1f - startScale) * p
    } else {
        0.22f + 0.78f * p
    }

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
                .background(Color.Black.copy(alpha = 0.44f * clamped))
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
                        transformOrigin = if (anchorBoundsInRoot != null) {
                            TransformOrigin(0.5f, 0.5f)
                        } else {
                            TransformOrigin(0.88f, 0.12f)
                        }
                        translationX = deltaX * (1f - clamped)
                        translationY = deltaY * (1f - clamped)
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = (clamped * 1.45f).coerceIn(0f, 1f)
                    }
                    .sereneRowSurface(
                        shape = RoundedCornerShape(cornerRadius),
                        fillColor = palette.surfaceElevated,
                        borderColor = palette.rimTop,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}, // Consume taps inside card so scrim doesn't close it
                    )
                    .padding(padding),
            ) {
                morphScope.content(contentAlpha)
            }
        }
    }
}
