package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.SereneMonoFontFamily
import kotlinx.coroutines.delay

/**
 * Silky, lightweight single-container text transition:
 * - Asymmetric timing: fast exit (`85ms`) clears old glyphs before new glyphs settle (`175ms`)
 *   so old & new text never smear on top of each other.
 * - Subtle optical scale settle (`0.96 -> 1.0`) for crisp clarity without wobble.
 * - Respects system reduced motion (gentle crossfade without vertical travel).
 * - Coalesces rapid state changes cleanly when [coalesceMs] > 0.
 */
@Composable
fun SmoothRollingText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
    coalesceMs: Long = 0L,
    slideUp: Boolean = true,
    contentAlignment: Alignment = Alignment.CenterStart,
) {
    val reducedMotion = rememberPrefersReducedMotion()
    var displayed by remember { mutableStateOf(text) }
    val currentDisplayed by rememberUpdatedState(displayed)
    LaunchedEffect(text, coalesceMs) {
        if (coalesceMs > 0L && text != currentDisplayed) {
            delay(coalesceMs)
        }
        displayed = text
    }

    AnimatedContent(
        targetState = displayed,
        transitionSpec = {
            if (reducedMotion) {
                (fadeIn(tween(110, easing = SereneMotion.ButterEase)) togetherWith
                    fadeOut(tween(80, easing = SereneMotion.ButterEase)))
                    .using(SizeTransform(clip = false))
            } else {
                val dir = if (slideUp) 1 else -1
                val enter = fadeIn(tween(175, easing = SereneMotion.ButterEase)) +
                    scaleIn(tween(175, easing = SereneMotion.ButterEase), initialScale = 0.96f) +
                    slideInVertically(tween(190, easing = SereneMotion.FluidSheetEase)) { (dir * it * 0.28f).toInt() }
                val exit = fadeOut(tween(85, easing = SereneMotion.ButterEase)) +
                    slideOutVertically(tween(105, easing = SereneMotion.ButterEase)) { (-dir * it * 0.24f).toInt() }
                (enter togetherWith exit).using(
                    SizeTransform(
                        clip = false,
                        sizeAnimationSpec = { _, _ -> tween(155, easing = SereneMotion.FluidSheetEase) },
                    ),
                )
            }
        },
        contentAlignment = contentAlignment,
        modifier = modifier,
        label = "SmoothRollingText",
    ) { value ->
        SereneFadingText(
            text = value,
            color = color,
            style = style,
            fontWeight = fontWeight,
            maxLines = maxLines,
            fadeWidth = 20.dp,
        )
    }
}

/**
 * Per-character odometer ticker for hero numeric displays (uptime clock, home latency,
 * active banner latency, match pill, bypass count).
 * Keys digits from right to left so length changes (e.g. `99 ms` -> `100 ms`) keep the
 * units and low-order digits aligned, and exposes a single merged accessibility string.
 */
@Composable
fun SmoothOdometerText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    coalesceMs: Long = 0L,
) {
    val reducedMotion = rememberPrefersReducedMotion()
    var displayed by remember { mutableStateOf(text) }
    var previous by remember { mutableStateOf(text) }
    val currentDisplayed by rememberUpdatedState(displayed)

    LaunchedEffect(text, coalesceMs) {
        if (coalesceMs > 0L && text != currentDisplayed) {
            delay(coalesceMs)
        }
        if (text != currentDisplayed) {
            previous = currentDisplayed
            displayed = text
        }
    }

    val resolvedWeight = fontWeight ?: style.fontWeight
    val numericStyle = remember(style, resolvedWeight) {
        style.copy(
            fontFamily = SereneMonoFontFamily,
            fontWeight = resolvedWeight,
            fontFeatureSettings = "tnum",
        )
    }

    Row(
        modifier = modifier.clearAndSetSemantics {
            contentDescription = displayed
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val len = displayed.length
        val prevLen = previous.length
        displayed.forEachIndexed { index, ch ->
            val keyFromEnd = len - 1 - index
            key(keyFromEnd) {
                val prevIndex = prevLen - 1 - keyFromEnd
                val prevChar = if (prevIndex >= 0) previous.getOrNull(prevIndex) else null
                val slideUp = when {
                    prevChar == null -> true
                    ch.isDigit() && prevChar.isDigit() -> ch >= prevChar
                    else -> true
                }
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        if (reducedMotion) {
                            (fadeIn(tween(100, easing = SereneMotion.ButterEase)) togetherWith
                                fadeOut(tween(75, easing = SereneMotion.ButterEase)))
                                .using(SizeTransform(clip = false))
                        } else {
                            val dir = if (slideUp) 1 else -1
                            val enter = fadeIn(tween(150, easing = SereneMotion.ButterEase)) +
                                slideInVertically(tween(175, easing = SereneMotion.FluidSheetEase)) { (dir * it * 0.40f).toInt() }
                            val exit = fadeOut(tween(80, easing = SereneMotion.ButterEase)) +
                                slideOutVertically(tween(100, easing = SereneMotion.ButterEase)) { (-dir * it * 0.36f).toInt() }
                            (enter togetherWith exit).using(SizeTransform(clip = false))
                        }
                    },
                    label = "OdometerChar_$keyFromEnd",
                ) { char ->
                    Text(
                        text = char.toString(),
                        color = color,
                        style = numericStyle,
                        fontWeight = fontWeight,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}
