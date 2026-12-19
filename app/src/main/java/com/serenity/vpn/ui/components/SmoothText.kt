package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
 * Silky, lightweight single-container text transition:
 * - Zero ghosting or width jumping
 * - Coalesces rapid state changes cleanly when [coalesceMs] > 0
 * - Safe inside large scrolling lists (only 1 AnimatedContent per label)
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
            val enter = fadeIn(tween(180, easing = SereneMotion.ButterEase)) +
                slideInVertically(tween(200, easing = SereneMotion.ButterEase)) { (dir * it * 0.28f).toInt() }
            val exit = fadeOut(tween(95, easing = SereneMotion.ButterEase)) +
                slideOutVertically(tween(115, easing = SereneMotion.ButterEase)) { (-dir * it * 0.28f).toInt() }
            (enter togetherWith exit).using(
                SizeTransform(
                    clip = false,
                    sizeAnimationSpec = { _, _ -> tween(160, easing = SereneMotion.ButterEase) },
                ),
            )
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
 * Per-character odometer ticker for hero numeric displays (uptime clock, home latency,
 * active banner latency, match pill, bypass count).
 * Uses tabular numerals (`tnum`) so static digits never wobble horizontally.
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
                        val enter = fadeIn(tween(150, easing = SereneMotion.ButterEase)) +
                            slideInVertically(tween(180, easing = SereneMotion.ButterEase)) { (dir * it * 0.42f).toInt() }
                        val exit = fadeOut(tween(90, easing = SereneMotion.ButterEase)) +
                            slideOutVertically(tween(110, easing = SereneMotion.ButterEase)) { (-dir * it * 0.42f).toInt() }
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
