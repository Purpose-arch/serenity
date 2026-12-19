package com.serenity.vpn.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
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
 * Uses an offscreen layer with [BlendMode.DstIn] so it looks native on any background
 * (glass, solid, tinted active rows, OLED black) without fake color overlays.
 */
fun Modifier.fadingEdgeEnd(
    width: Dp = 22.dp,
    strength: Float = 1f,
): Modifier {
    if (strength <= 0.001f) return this
    return this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val fadePx = width.toPx().coerceAtMost(size.width * 0.6f)
            if (fadePx > 0f && size.width > 0f) {
                val startX = (size.width - fadePx).coerceAtLeast(0f)
                val endAlpha = (1f - strength.coerceIn(0f, 1f))
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Black,
                            Color.Black.copy(alpha = endAlpha),
                        ),
                        startX = startX,
                        endX = size.width,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}

/**
 * Drop-in replacement for single- or multi-line [Text] that never shows `...` ellipsis.
 * When the text fits cleanly it renders crisp with zero dimming; when it overflows,
 * a smooth horizontal transparency fade glides onto the trailing edge.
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
    var isOverflowing by remember { mutableStateOf(false) }
    val fadeStrength by animateFloatAsState(
        targetValue = if (isOverflowing) 1f else 0f,
        animationSpec = tween(180, easing = SereneMotion.ButterEase),
        label = "TextFadeStrength",
    )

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
            isOverflowing = result.hasVisualOverflow || result.didOverflowWidth
        },
        modifier = modifier.fadingEdgeEnd(width = fadeWidth, strength = fadeStrength),
    )
}
