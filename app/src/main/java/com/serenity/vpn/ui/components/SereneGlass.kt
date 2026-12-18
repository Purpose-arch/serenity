package com.serenity.vpn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Calm, refined Liquid Glass surface modeled directly on SereneType.
 * Soft translucent fill + delicate gradient rim, with NO harsh glaring white bars on wide cards.
 */
fun Modifier.sereneGlass(
    shape: Shape,
    fillColor: Color,
    rimTop: Color,
    rimBottom: Color,
    rimWidth: Dp = 0.75.dp,
    specularTopAlpha: Float = 0.08f,
    drawTopHairline: Boolean = false,
): Modifier = this
    .clip(shape)
    .background(color = fillColor, shape = shape)
    .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val strokePx = rimWidth.toPx()
        val rimBrush = Brush.verticalGradient(colors = listOf(rimTop, rimBottom))
        val sheenBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = specularTopAlpha),
                Color.Transparent,
            ),
            startY = 0f,
            endY = size.height * 0.42f,
        )
        val hairlinePx = 0.6.dp.toPx()
        val hairlineColor = Color(0xFFD7F0FF).copy(alpha = (specularTopAlpha * 2f).coerceIn(0f, 0.36f))
        val inset = size.width * 0.14f
        onDrawWithContent {
            drawContent()
            if (specularTopAlpha > 0f) {
                drawOutline(outline = outline, brush = sheenBrush)
            }
            if (drawTopHairline && size.width > inset * 2f) {
                drawLine(
                    color = hairlineColor,
                    start = Offset(inset, hairlinePx),
                    end = Offset(size.width - inset, hairlinePx),
                    strokeWidth = hairlinePx,
                )
            }
            drawOutline(
                outline = outline,
                brush = rimBrush,
                style = Stroke(width = strokePx),
            )
        }
    }

/**
 * Clean, glare-free matte card/row surface matching SereneType's grouped lists.
 * Zero radial shine or top specular streaks — crisp, calm, and legible.
 */
fun Modifier.sereneRowSurface(
    shape: Shape,
    fillColor: Color,
    borderColor: Color = Color.Transparent,
    borderWidth: Dp = 0.65.dp,
): Modifier = this
    .clip(shape)
    .background(color = fillColor, shape = shape)
    .then(
        if (borderColor != Color.Transparent) {
            Modifier.border(borderWidth, borderColor, shape)
        } else {
            Modifier
        },
    )
