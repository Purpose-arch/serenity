package com.serenity.vpn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
 * Clean, refined Liquid Glass surface without straight top hairline artifacts.
 * Soft translucent fill + delicate vertical optical sheen + smooth curved gradient rim
 * following the exact shape contour.
 */
fun Modifier.sereneGlass(
    shape: Shape,
    fillColor: Color,
    rimTop: Color,
    rimBottom: Color,
    rimWidth: Dp = 0.75.dp,
    specularTopAlpha: Float = 0.08f,
): Modifier = this
    .clip(shape)
    .background(color = fillColor, shape = shape)
    .drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val strokePx = rimWidth.toPx()
        val rimBrush = Brush.verticalGradient(colors = listOf(rimTop, rimBottom))
        val sheenBrush = Brush.verticalGradient(
            0f to Color.White.copy(alpha = specularTopAlpha),
            1f to Color.Transparent,
            startY = 0f,
            endY = size.height,
        )
        onDrawWithContent {
            drawContent()
            if (specularTopAlpha > 0f) {
                drawOutline(outline = outline, brush = sheenBrush)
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
 * Intentionally avoids hard `.clip(shape)` so child tactile capsules can grow and
 * rubber-band stretch past the card boundary without getting sliced by a rectangle.
 */
fun Modifier.sereneRowSurface(
    shape: Shape,
    fillColor: Color,
    borderColor: Color = Color.Transparent,
    borderWidth: Dp = 0.65.dp,
): Modifier = this
    .background(color = fillColor, shape = shape)
    .then(
        if (borderColor != Color.Transparent) {
            Modifier.border(borderWidth, borderColor, shape)
        } else {
            Modifier
        },
    )

/**
 * Clean indication-free clickable modifier avoiding repeated
 * `remember { MutableInteractionSource() }` boilerplate across screens.
 */
@Composable
fun Modifier.sereneClickable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return this.clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        onClick = onClick,
    )
}
