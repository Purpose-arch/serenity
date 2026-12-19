package com.serenity.vpn.ui.components

import android.content.pm.ApplicationInfo
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledAppItem(
    val packageName: String,
    val label: String,
)

// Process-wide cache so reopening the Apps dialog is instant with zero reload flash
private var cachedUserApps: List<InstalledAppItem>? = null

@Composable
fun AppBypassDialog(
    selectedPackages: Set<String>,
    onTogglePackage: (String) -> Unit,
    onApplyRussianPreset: () -> Unit,
    onDismiss: () -> Unit,
    anchorBoundsInRoot: Rect? = null,
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf(cachedUserApps) }

    LaunchedEffect(context) {
        if (cachedUserApps != null) {
            apps = cachedUserApps
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                pm.getInstalledApplications(0)
                    .filter { info ->
                        val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        info.packageName != context.packageName &&
                            (!isSystem || info.packageName in selectedPackages)
                    }
                    .map { info ->
                        val label = runCatching { pm.getApplicationLabel(info).toString() }
                            .getOrDefault(info.packageName)
                        InstalledAppItem(info.packageName, label)
                    }
                    .sortedBy { it.label.lowercase() }
            }.getOrDefault(emptyList())
        }
        cachedUserApps = loaded
        apps = loaded
    }

    val filtered = remember(query, apps, selectedPackages) {
        val current = apps ?: return@remember emptyList()
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) current else current.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
        list.sortedByDescending { it.packageName in selectedPackages }
    }

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        cardModifier = Modifier.fillMaxHeight(0.82f),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.DialogGap),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.bypass_title).lowercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.textPrimary,
                )
                SereneGlassPillChip(
                    label = stringResource(R.string.bypass_preset_ru).lowercase(),
                    selected = true,
                    onClick = onApplyRussianPreset,
                )
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.bypass_search_hint).lowercase()) },
                singleLine = true,
                shape = SereneShapes.Inner,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.rimTop,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    focusedLabelColor = palette.accent,
                    unfocusedLabelColor = palette.textSecondary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            AnimatedContent(
                targetState = apps == null,
                transitionSpec = {
                    val enter = fadeIn(tween(220, easing = SereneMotion.FluidSheetEase)) +
                        scaleIn(tween(220, easing = SereneMotion.FluidSheetEase), initialScale = 0.97f)
                    val exit = fadeOut(tween(110, easing = SereneMotion.ButterEase))
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "BypassAppsContent",
            ) { isLoading ->
                if (isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.status_loading).lowercase(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textSecondary,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
                    ) {
                        itemsIndexed(filtered, key = { _, app -> app.packageName }) { index, app ->
                            val checked = app.packageName in selectedPackages
                            val innerOuter = SereneTokens.concentric(SereneTokens.DialogRadius, SereneTokens.Space12)
                            val shape = SereneShapes.expressiveGroupShape(
                                index = index,
                                count = filtered.size,
                                outer = innerOuter,
                                inner = SereneShapes.GroupInnerRadius,
                            )
                            val rowBg by animateColorAsState(
                                targetValue = if (checked) palette.accentSoft else palette.surfaceRow,
                                animationSpec = SereneMotion.ColorTween,
                                label = "BypassRowBg_${app.packageName}",
                            )
                            val rowBorder by animateColorAsState(
                                targetValue = if (checked) palette.accent.copy(alpha = 0.4f) else Color.Transparent,
                                animationSpec = SereneMotion.ColorTween,
                                label = "BypassRowBorder_${app.packageName}",
                            )
                            val rowInteraction = remember { MutableInteractionSource() }
                            val rowPressed by rowInteraction.collectIsPressedAsState()
                            val rowScale by animateFloatAsState(
                                targetValue = if (rowPressed) 0.985f else 1f,
                                animationSpec = SereneMotion.AnchorMorphSpring,
                                label = "BypassRowScale_${app.packageName}",
                            )
                            Row(
                                modifier = Modifier
                                    .animateItem(
                                        fadeInSpec = tween(200, easing = SereneMotion.FluidSheetEase),
                                        placementSpec = SereneMotion.PlacementSpring,
                                        fadeOutSpec = tween(120),
                                    )
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
                                    .graphicsLayer {
                                        scaleX = rowScale
                                        scaleY = rowScale
                                    }
                                    .sereneRowSurface(
                                        shape = shape,
                                        fillColor = rowBg,
                                        borderColor = rowBorder,
                                    )
                                    .clickable(
                                        interactionSource = rowInteraction,
                                        indication = null,
                                    ) { onTogglePackage(app.packageName) }
                                    .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.Space12),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    SereneFadingText(
                                        text = app.label.lowercase(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                    )
                                    SereneFadingText(
                                        text = app.packageName.lowercase(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textSecondary,
                                        maxLines = 1,
                                    )
                                }
                                SereneGlassCheckbox(
                                    checked = checked,
                                    onCheckedChange = { onTogglePackage(app.packageName) },
                                )
                            }
                        }
                    }
                }
            }

            SereneGlassPrimaryButton(
                text = stringResource(R.string.action_done, selectedPackages.size).lowercase(),
                onClick = { dismissWithMorph() },
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}
