package com.serenity.vpn.ui.components

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Liquid Glass surface without heavy RenderEffect blur (60/120/165 fps safe).
 * Uses `drawWithCache` to avoid allocating outlines/brushes every frame.
 */
fun Modifier.sereneGlass(
    shape: Shape,
    fillColor: Color,
    rimTop: Color,
    rimBottom: Color,
    rimWidth: Dp = 0.7.dp,
): Modifier = this
    .clip(shape)
    .background(color = fillColor, shape = shape)
    .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val strokePx = rimWidth.toPx()
        val brush = Brush.verticalGradient(colors = listOf(rimTop, rimBottom))
        onDrawWithContent {
            drawContent()
            drawOutline(
                outline = outline,
                brush = brush,
                style = Stroke(width = strokePx),
            )
        }
    }
