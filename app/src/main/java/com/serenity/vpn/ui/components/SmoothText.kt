package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay

/**
 * Coalesces rapid state changes (e.g. fast auto-select server switches during a ping sweep)
 * and transitions text with a silky vertical roll + fade + subtle scale.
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
    var displayed by remember { mutableStateOf(text) }
    LaunchedEffect(text) {
        if (coalesceMs > 0L && text != displayed) {
            delay(coalesceMs)
        }
        displayed = text
    }

    AnimatedContent(
        targetState = displayed,
        transitionSpec = {
            val dir = if (slideUp) 1 else -1
            val enter = fadeIn(tween(220, easing = SereneMotion.ButterEase)) +
                slideInVertically(tween(240, easing = SereneMotion.ButterEase)) { dir * it / 3 } +
                scaleIn(tween(220, easing = SereneMotion.ButterEase), initialScale = 0.96f)
            val exit = fadeOut(tween(130, easing = SereneMotion.ButterEase)) +
                slideOutVertically(tween(150, easing = SereneMotion.ButterEase)) { -dir * it / 3 } +
                scaleOut(tween(130), targetScale = 0.97f)
            (enter togetherWith exit).using(SizeTransform(clip = false))
        },
        contentAlignment = contentAlignment,
        modifier = modifier,
        label = "SmoothRollingText",
    ) { value ->
        Text(
            text = value,
            color = color,
            style = style,
            fontWeight = fontWeight,
            maxLines = maxLines,
            softWrap = maxLines > 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Per-character odometer ticker for numeric strings (timers, latency `42 ms`,
 * counters `12 / 48`, traffic `1.2 gb / 100.0 gb`).
 * Only the characters that actually change roll vertically, so static digits and
 * units stay rock-steady like an iOS clock. Falls back to a smooth full-string roll
 * when the string length changes dramatically.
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
    var displayed by remember { mutableStateOf(text) }
    var previous by remember { mutableStateOf(text) }

    LaunchedEffect(text) {
        if (coalesceMs > 0L && text != displayed) {
            delay(coalesceMs)
        }
        if (text != displayed) {
            previous = displayed
            displayed = text
        }
    }

    val numericStyle = remember(style) {
        style.copy(fontFeatureSettings = "tnum")
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        displayed.forEachIndexed { index, ch ->
            key(index) {
                val prevChar = previous.getOrNull(index)
                val slideUp = when {
                    prevChar == null -> true
                    ch.isDigit() && prevChar.isDigit() -> ch >= prevChar
                    else -> true
                }
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        val dir = if (slideUp) 1 else -1
                        val enter = fadeIn(tween(180, easing = SereneMotion.ButterEase)) +
                            slideInVertically(tween(210, easing = SereneMotion.ButterEase)) { dir * it / 2 }
                        val exit = fadeOut(tween(120, easing = SereneMotion.ButterEase)) +
                            slideOutVertically(tween(140, easing = SereneMotion.ButterEase)) { -dir * it / 2 }
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    },
                    label = "OdometerChar_$index",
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
