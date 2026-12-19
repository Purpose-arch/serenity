package com.serenity.vpn.ui.components

import androidx.compose.animation.core.Animatable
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
 * can trigger the reverse collapse before invoking callbacks.
 */
interface SereneMorphDialogScope {
    fun dismissWithMorph(afterClose: (() -> Unit)? = null)
}

/**
 * Crisp, zero-wobble FlClash v0.9.4 anchored morph dialog:
 * - Unfolds cleanly from [anchorBoundsInRoot]'s top-right corner (`TransformOrigin(1f, 0f)`)
 *   with critically-damped [SereneMotion.AnchorMorphSpring] (zero rubbery overshoot)
 * - Morphs corner radius smoothly (`22.dp -> 28.dp`)
 * - Smoothly fades scrim & content in sync
 * - Folds cleanly back into the corner on close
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
            animationSpec = SereneMotion.AnchorMorphSpring,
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
                            durationMillis = 175,
                            easing = SereneMotion.ButterEase,
                        ),
                    )
                    afterClose?.invoke()
                    onDismiss()
                }
            }
        }
    }

    val p = progress.value.coerceIn(0f, 1f)
    val contentAlpha = ((p - 0.12f) / 0.72f).coerceIn(0f, 1f)
    val cornerRadius = lerp(22.dp, 28.dp, p)

    val shiftY = if (anchorBoundsInRoot != null && cardSize.height > 0) {
        (anchorBoundsInRoot.bottom - cardTopLeftY).coerceIn(-220f, 0f)
    } else {
        -48f
    }
    val cardScale = 0.86f + 0.14f * p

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
                .background(Color.Black.copy(alpha = 0.42f * p))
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
                            TransformOrigin(0.92f, 0.0f)
                        } else {
                            TransformOrigin(0.5f, 0.5f)
                        }
                        translationY = shiftY * (1f - p) * 0.25f
                        scaleX = cardScale
                        scaleY = cardScale
                        alpha = (p * 1.35f).coerceIn(0f, 1f)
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
