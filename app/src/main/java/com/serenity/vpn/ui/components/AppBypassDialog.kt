package com.serenity.vpn.ui.components

import java.util.Locale

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.PerAppMode
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

private data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val labelLower: String = label.lowercase(Locale.ROOT),
    val packageLower: String = packageName.lowercase(Locale.ROOT),
)

// Process-wide cache of ALL non-self apps, guarded by lock and invalidated on locale change
private val appCacheLock = Any()
private var cachedAllApps: List<InstalledAppItem>? = null
private var cachedAppsLocale: String? = null

@Composable
fun AppBypassDialog(
    selectedPackages: Set<String>,
    onTogglePackage: (String) -> Unit,
    onApplyRussianPreset: () -> Unit,
    onDismiss: () -> Unit,
    anchorBoundsInRoot: Rect? = null,
    perAppMode: PerAppMode = PerAppMode.BYPASS,
    onSelectPerAppMode: (PerAppMode) -> Unit = {},
    onImportPackages: (Set<String>) -> Unit = {},
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current
    var query by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(false) }
    val currentLocaleTag = context.resources.configuration.locales.get(0)?.toLanguageTag().orEmpty()
    var apps by remember {
        mutableStateOf(
            synchronized(appCacheLock) {
                if (cachedAppsLocale == currentLocaleTag) cachedAllApps else null
            },
        )
    }

    val modeAllLabel = stringResource(R.string.bypass_mode_all).lowercase(Locale.ROOT)
    val modeBypassLabel = stringResource(R.string.bypass_mode_bypass).lowercase(Locale.ROOT)
    val modeAllowLabel = stringResource(R.string.bypass_mode_allow).lowercase(Locale.ROOT)
    val perAppModeItems = remember(modeAllLabel, modeBypassLabel, modeAllowLabel) {
        listOf(
            PerAppMode.ALL to modeAllLabel,
            PerAppMode.BYPASS to modeBypassLabel,
            PerAppMode.ALLOW_ONLY to modeAllowLabel,
        )
    }

    LaunchedEffect(context, currentLocaleTag) {
        val cached = synchronized(appCacheLock) {
            if (cachedAppsLocale == currentLocaleTag) cachedAllApps else null
        }
        if (cached != null) {
            apps = cached
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                pm.getInstalledApplications(0)
                    .filter { it.packageName != context.packageName }
                    .map { info ->
                        val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        val label = runCatching { pm.getApplicationLabel(info).toString() }
                            .getOrDefault(info.packageName)
                        InstalledAppItem(info.packageName, label, isSystem)
                    }
                    .sortedBy { it.labelLower }
            }.getOrDefault(emptyList())
        }
        synchronized(appCacheLock) {
            cachedAllApps = loaded
            cachedAppsLocale = currentLocaleTag
        }
        apps = loaded
    }

    val filtered = remember(query, apps, selectedPackages, showSystemApps) {
        val current = apps ?: return@remember emptyList()
        val q = query.trim().lowercase(Locale.ROOT)
        val visible = current.filter { showSystemApps || !it.isSystem || it.packageName in selectedPackages }
        val list = if (q.isEmpty()) visible else visible.filter {
            it.labelLower.contains(q) || it.packageLower.contains(q)
        }
        list.sortedByDescending { it.packageName in selectedPackages }
    }

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        cardModifier = Modifier.fillMaxHeight(0.84f),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            // Header with selected count badge and preset pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    SereneFadingText(
                        text = stringResource(R.string.bypass_title).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                    )
                    if (selectedPackages.isNotEmpty()) {
                        DialogMiniActionPill(
                            label = "${selectedPackages.size}",
                            onClick = null,
                            accent = palette.accent,
                            active = true,
                        )
                    }
                }
                DialogMiniActionPill(
                    label = stringResource(R.string.bypass_preset_ru).lowercase(Locale.ROOT),
                    onClick = onApplyRussianPreset,
                    accent = palette.accent,
                    active = true,
                )
            }

            // Per-app mode segmented control (all / bypass / allow only)
            SereneLiquidSegmentedControl(
                items = perAppModeItems,
                selected = perAppMode,
                onSelect = onSelectPerAppMode,
                height = 34.dp,
            )

            // Show system apps toggle + clipboard export/import JSON backup
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable { showSystemApps = !showSystemApps },
                ) {
                    SereneGlassCheckbox(
                        checked = showSystemApps,
                        onCheckedChange = { showSystemApps = it },
                    )
                    Text(
                        text = stringResource(R.string.bypass_show_system).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DialogMiniActionPill(
                        label = stringResource(R.string.bypass_export).lowercase(Locale.ROOT),
                        onClick = {
                            val arr = JSONArray().apply { selectedPackages.sorted().forEach { put(it) } }
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("serenity_apps", arr.toString()))
                        },
                    )
                    DialogMiniActionPill(
                        label = stringResource(R.string.bypass_import).lowercase(Locale.ROOT),
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val raw = cm?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                                .orEmpty()
                            val parsed = runCatching {
                                val arr = JSONArray(raw.trim())
                                buildSet {
                                    for (i in 0 until arr.length()) {
                                        val pkg = arr.optString(i).trim()
                                        if (pkg.isNotEmpty() && !pkg.any { it.isWhitespace() }) add(pkg)
                                    }
                                }
                            }.getOrDefault(emptySet())
                            if (parsed.isNotEmpty()) onImportPackages(parsed)
                        },
                    )
                }
            }

            // Sleek lag-free search input matching all other dialogs
            DialogInsetTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.bypass_search_hint).lowercase(Locale.ROOT),
                singleLine = true,
                trailing = if (query.isNotEmpty()) {
                    {
                        DialogMiniActionPill(
                            label = "×",
                            onClick = { query = "" },
                        )
                    }
                } else {
                    null
                },
            )

            // Grouped inset app list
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
                            text = stringResource(R.string.status_loading).lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textSecondary,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
                    ) {
                        itemsIndexed(filtered, key = { _, app -> app.packageName }) { index, app ->
                            val checked = app.packageName in selectedPackages
                            val innerOuter = SereneShapes.InnerRadius
                            val shape = SereneShapes.expressiveGroupShape(
                                index = index,
                                count = filtered.size,
                                outer = innerOuter,
                                inner = SereneShapes.GroupInnerRadius,
                            )
                            val rowBg by animateColorAsState(
                                targetValue = if (checked) {
                                    palette.accentSoft
                                } else {
                                    palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.58f else 0.72f)
                                },
                                animationSpec = SereneMotion.ColorTween,
                                label = "BypassRowBg_${app.packageName}",
                            )
                            val rowBorder by animateColorAsState(
                                targetValue = if (checked) palette.accent.copy(alpha = 0.42f) else Color.Transparent,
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
                                        borderWidth = 0.7.dp,
                                    )
                                    .clickable(
                                        interactionSource = rowInteraction,
                                        indication = null,
                                    ) { onTogglePackage(app.packageName) }
                                    .padding(horizontal = SereneDialogTokens.SectionPadding, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(SereneDialogTokens.ItemGap),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    SereneFadingText(
                                        text = app.label.lowercase(Locale.ROOT),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                    )
                                    SereneFadingText(
                                        text = app.packageName.lowercase(Locale.ROOT),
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

            // Unified Apple-style footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${filtered.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(start = 4.dp),
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_done, selectedPackages.size).lowercase(Locale.ROOT),
                    enabled = true,
                    onClick = { dismissWithMorph() },
                )
            }
        }
    }
}
