package com.serenity.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import java.util.Locale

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
                            pressed -> 0.95f
                            active -> 1.02f
                            else -> 1f
                        },
                        animationSpec = SereneMotion.SpatialFast,
                        label = "CountryChipScale_$code",
                    )
                    val bg by animateColorAsState(
                        targetValue = if (active) accentColor.copy(alpha = 0.20f) else palette.surfaceRow,
                        animationSpec = SereneMotion.ColorTween,
                        label = "CountryChipBg_$code",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (active) accentColor else palette.textPrimary.copy(alpha = 0.90f),
                        animationSpec = SereneMotion.ColorTween,
                        label = "CountryChipFg_$code",
                    )
                    val border by animateColorAsState(
                        targetValue = if (active) accentColor.copy(alpha = 0.58f) else palette.rimTop,
                        animationSpec = SereneMotion.ColorTween,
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
                        SereneFadingText(
                            text = code.lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = fg,
                            maxLines = 1,
                            fadeWidth = 14.dp,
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
                            pressed -> 0.95f
                            active -> 1.02f
                            else -> 1f
                        },
                        animationSpec = SereneMotion.SpatialFast,
                        label = "GridChipScale",
                    )
                    val bg by animateColorAsState(
                        targetValue = if (active) accentColor.copy(alpha = 0.22f) else palette.surfaceRow,
                        animationSpec = SereneMotion.ColorTween,
                        label = "GridChipBg",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (active) accentColor else palette.textPrimary.copy(alpha = 0.88f),
                        animationSpec = SereneMotion.ColorTween,
                        label = "GridChipFg",
                    )
                    val border by animateColorAsState(
                        targetValue = if (active) accentColor.copy(alpha = 0.60f) else palette.rimTop,
                        animationSpec = SereneMotion.ColorTween,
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
                        SereneFadingText(
                            text = label(item),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = fg,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            fadeWidth = 14.dp,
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

/**
 * Resolves a human-readable lowercase country name for an ISO-3166 code
 * using the active device locale, falling back to the lowercase ISO code.
 */
internal fun localizedCountryName(code: String, locale: Locale = Locale.getDefault()): String {
    val iso = code.trim().uppercase(Locale.US)
    val name = runCatching { Locale.Builder().setRegion(iso).build().getDisplayCountry(locale) }.getOrDefault("")
    return if (name.isBlank() || name.equals(iso, ignoreCase = true)) {
        iso.lowercase(Locale.US)
    } else {
        name.lowercase(locale)
    }
}

/**
 * Calm, minimalist grouped country picker list with rounded-rectangle flag,
 * localized country name, server count, and crisp animated circular check indicator.
 */
@Composable
internal fun SereneCountryPickerList(
    codes: List<String>,
    counts: Map<String, Int>,
    selected: Set<String>,
    accentColor: Color,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val activeLocale = androidx.compose.ui.platform.LocalConfiguration.current.locales.get(0) ?: Locale.getDefault()
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 228.dp),
    ) {
        itemsIndexed(codes, key = { _, code -> code }) { index, code ->
            val active = code in selected
            val displayName = remember(code, activeLocale) { localizedCountryName(code, activeLocale) }
            val count = counts[code] ?: 0
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()

            val rowBg by animateColorAsState(
                targetValue = when {
                    active -> accentColor.copy(alpha = if (palette.isDark) 0.12f else 0.08f)
                    pressed -> palette.surfaceRow.copy(alpha = 0.72f)
                    else -> Color.Transparent
                },
                animationSpec = SereneMotion.ColorTween,
                label = "CountryRowBg_$code",
            )
            val checkFill by animateColorAsState(
                targetValue = if (active) accentColor else Color.Transparent,
                animationSpec = SereneMotion.ColorTween,
                label = "CountryCheckFill_$code",
            )
            val checkBorder by animateColorAsState(
                targetValue = if (active) accentColor else palette.textSecondary.copy(alpha = 0.32f),
                animationSpec = SereneMotion.ColorTween,
                label = "CountryCheckBorder_$code",
            )
            val checkScale by animateFloatAsState(
                targetValue = if (active) 1f else 0.92f,
                animationSpec = SereneMotion.SpatialFast,
                label = "CountryCheckScale_$code",
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(rowBg, SereneDialogTokens.FieldShape)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onToggle(code) },
                    )
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CountryFlagBadge(
                    countryCode = code,
                    height = 16.dp,
                    cornerRadius = 3.5.dp,
                )
                SereneFadingText(
                    text = displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) palette.textPrimary else palette.textPrimary.copy(alpha = 0.88f),
                    maxLines = 1,
                    fadeWidth = 18.dp,
                    modifier = Modifier.weight(1f),
                )
                if (count > 0) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) accentColor else palette.textSecondary.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer {
                            scaleX = checkScale
                            scaleY = checkScale
                        }
                        .background(checkFill, SereneShapes.Capsule)
                        .border(1.2.dp, checkBorder, SereneShapes.Capsule),
                    contentAlignment = Alignment.Center,
                ) {
                    if (active) {
                        Canvas(modifier = Modifier.size(11.dp)) {
                            val checkPath = Path().apply {
                                moveTo(size.width * 0.16f, size.height * 0.52f)
                                lineTo(size.width * 0.41f, size.height * 0.78f)
                                lineTo(size.width * 0.86f, size.height * 0.22f)
                            }
                            drawPath(
                                path = checkPath,
                                color = Color.White,
                                style = Stroke(
                                    width = 1.8.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }
                    }
                }
            }

            if (index < codes.lastIndex) {
                DialogHairlineDivider(modifier = Modifier.padding(start = 38.dp, end = 10.dp))
            }
        }
    }
}
