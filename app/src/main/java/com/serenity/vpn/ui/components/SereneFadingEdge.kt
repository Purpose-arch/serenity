package com.serenity.vpn.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Smoothly dissolves overflowing content into transparency at the trailing (right) edge.
 * Uses [drawWithCache] to avoid per-frame gradient allocations, and only enables the
 * offscreen [BlendMode.DstIn] layer when [strength] > 0.
 */
fun Modifier.fadingEdgeEnd(
    width: Dp = 22.dp,
    strength: Float = 1f,
): Modifier {
    if (strength <= 0.001f) return this
    return this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithCache {
            val fadePx = width.toPx().coerceAtMost(size.width * 0.6f)
            val startX = (size.width - fadePx).coerceAtLeast(0f)
            val endAlpha = (1f - strength.coerceIn(0f, 1f))
            val brush = Brush.horizontalGradient(
                colors = listOf(
                    Color.Black,
                    Color.Black.copy(alpha = endAlpha),
                ),
                startX = startX,
                endX = size.width,
            )
            onDrawWithContent {
                drawContent()
                if (fadePx > 0f && size.width > 0f) {
                    drawRect(brush = brush, blendMode = BlendMode.DstIn)
                }
            }
        }
}

/**
 * Lightweight drop-in replacement for single- or multi-line [Text] that never shows `...`.
 * Zero animation coroutines allocated per row; offscreen GPU layer activates strictly
 * when text actually overflows its layout width.
 */
@Composable
fun SereneFadingText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = 1,
    fadeWidth: Dp = 22.dp,
) {
    var isOverflowing by remember(text) { mutableStateOf(false) }

    Text(
        text = text,
        color = color,
        style = style,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = maxLines,
        softWrap = maxLines > 1,
        overflow = TextOverflow.Clip,
        onTextLayout = { result ->
            val next = result.hasVisualOverflow || result.didOverflowWidth
            if (next != isOverflowing) isOverflowing = next
        },
        modifier = if (isOverflowing) {
            modifier.fadingEdgeEnd(width = fadeWidth, strength = 1f)
        } else {
            modifier
        },
    )
}
