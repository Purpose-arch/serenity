package com.serenity.vpn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

/** Global runtime toggle synced from [com.serenity.vpn.theme.SerenityTheme] for Liquid Glass effects. */
object SereneGlassState {
    var enabled: Boolean by mutableStateOf(true)
}

/**
 * Unified Liquid Glass optical tokens shared across all 5 theme presets.
 * Specular alphas stay restrained in dark themes (8%-16% White) and crisper
 * in light themes (60%-72% White) for consistent optical separation.
 */
object SereneGlassTokens {
    const val SPECULAR_TOP_DEFAULT: Float = 0.08f
    const val SPECULAR_TOP_BUTTON: Float = 0.12f
    const val SPECULAR_TOP_CONTROL: Float = 0.14f

    const val RIM_TOP_ALPHA_DARK: Float = 0.16f
    const val RIM_BOTTOM_ALPHA_DARK: Float = 0.06f
    const val RIM_TOP_ALPHA_LIGHT: Float = 0.72f
    const val RIM_BOTTOM_ALPHA_LIGHT: Float = 0.36f

    val RimWidthDefault: Dp = 0.75.dp
    val BorderWidthRow: Dp = 0.65.dp

    fun rimTop(isDark: Boolean): Color =
        Color.White.copy(alpha = if (isDark) RIM_TOP_ALPHA_DARK else RIM_TOP_ALPHA_LIGHT)

    fun rimBottom(isDark: Boolean): Color =
        Color.White.copy(alpha = if (isDark) RIM_BOTTOM_ALPHA_DARK else RIM_BOTTOM_ALPHA_LIGHT)
}

/**
 * Clean, refined Liquid Glass surface without straight top hairline artifacts.
 * Soft translucent fill + delicate vertical optical sheen + smooth curved gradient rim
 * following the exact shape contour. When [SereneGlassState.enabled] is false, falls back
 * to a crisp matte surface with no specular sheen.
 */
fun Modifier.sereneGlass(
    shape: Shape,
    fillColor: Color,
    rimTop: Color,
    rimBottom: Color,
    rimWidth: Dp = SereneGlassTokens.RimWidthDefault,
    specularTopAlpha: Float = SereneGlassTokens.SPECULAR_TOP_DEFAULT,
): Modifier {
    val glassOn = SereneGlassState.enabled
    return this
        .clip(shape)
        .background(color = fillColor, shape = shape)
        .drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            val strokePx = rimWidth.toPx()
            val rimBrush = if (glassOn) {
                Brush.verticalGradient(colors = listOf(rimTop, rimBottom))
            } else {
                null
            }
            val sheenBrush = if (glassOn && specularTopAlpha > 0f) {
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = specularTopAlpha),
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = size.height,
                )
            } else {
                null
            }
            onDrawWithContent {
                drawContent()
                if (sheenBrush != null) {
                    drawOutline(outline = outline, brush = sheenBrush)
                }
                if (rimBrush != null) {
                    drawOutline(
                        outline = outline,
                        brush = rimBrush,
                        style = Stroke(width = strokePx),
                    )
                }
            }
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
    borderWidth: Dp = SereneGlassTokens.BorderWidthRow,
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
    return this
        .sereneFocusable(enabled = enabled)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}
