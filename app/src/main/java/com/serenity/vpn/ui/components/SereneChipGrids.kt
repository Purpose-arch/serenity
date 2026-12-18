package com.serenity.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes

/**
 * Symmetric country chip grid displaying official rounded-rectangle [CountryFlagBadge]
 * flags alongside lowercase ISO codes with tactile spring press & selection bounce.
 */
@Composable
internal fun SereneCountryChipGrid(
    codes: List<String>,
    columns: Int,
    selected: Set<String>,
    accentColor: Color,
    onToggle: (String) -> Unit,
) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        codes.chunked(columns).forEach { rowCodes ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowCodes.forEach { code ->
                    val active = code in selected
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = when {
                            pressed -> 0.94f
                            active -> 1.02f
                            else -> 1f
                        },
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
                        label = "CountryChipScale_$code",
                    )
                    val bg by animateColorAsState(
                        targetValue = if (active) accentColor.copy(alpha = 0.20f) else palette.surfaceRow,
                        animationSpec = tween(160),
                        label = "CountryChipBg_$code",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (active) accentColor else palette.textPrimary.copy(alpha = 0.90f),
                        animationSpec = tween(160),
                        label = "CountryChipFg_$code",
                    )
                    val border by animateColorAsState(
                        targetValue = if (active) accentColor.copy(alpha = 0.58f) else palette.rimTop,
                        animationSpec = tween(160),
                        label = "CountryChipBorder_$code",
                    )

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .sereneRowSurface(
                                shape = SereneShapes.Capsule,
                                fillColor = bg,
                                borderColor = border,
                                borderWidth = 0.75.dp,
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onToggle(code) },
                            )
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CountryFlagBadge(
                            countryCode = code,
                            height = 13.dp,
                            cornerRadius = 3.dp,
                        )
                        Text(
                            text = code.lowercase(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = fg,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(columns - rowCodes.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Symmetric fixed-column pill grid with tactile spring press & selection bounce.
 */
@Composable
internal fun <T> SereneChipGrid(
    items: List<T>,
    columns: Int,
    label: (T) -> String,
    isSelected: (T) -> Boolean,
    accentColor: Color,
    onToggle: (T) -> Unit,
) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowItems.forEach { item ->
                    val active = isSelected(item)
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = when {
                            pressed -> 0.94f
                            active -> 1.02f
                            else -> 1f
                        },
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = 460f),
                        label = "GridChipScale",
                    )
                    val bg by animateColorAsState(
                        targetValue = if (active) accentColor.copy(alpha = 0.22f) else palette.surfaceRow,
                        animationSpec = tween(160),
                        label = "GridChipBg",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (active) accentColor else palette.textPrimary.copy(alpha = 0.88f),
                        animationSpec = tween(160),
                        label = "GridChipFg",
                    )
                    val border by animateColorAsState(
                        targetValue = if (active) accentColor.copy(alpha = 0.60f) else palette.rimTop,
                        animationSpec = tween(160),
                        label = "GridChipBorder",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .sereneRowSurface(
                                shape = SereneShapes.Capsule,
                                fillColor = bg,
                                borderColor = border,
                                borderWidth = 0.75.dp,
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onToggle(item) },
                            )
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label(item),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = fg,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(columns - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
