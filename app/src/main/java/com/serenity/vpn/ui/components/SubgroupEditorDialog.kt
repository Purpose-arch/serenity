package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.DynamicRebuildSchedule
import com.serenity.vpn.core.model.GroupFilter
import com.serenity.vpn.core.model.GroupKind
import com.serenity.vpn.core.model.NetworkScope
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.CountryDictionary
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.core.subgroup.NodeGroupPresets
import com.serenity.vpn.core.subgroup.ProxyChainValidator
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.icons.SereneIcons
import java.util.UUID

private enum class CountryRuleMode { INCLUDE, EXCLUDE }

/**
 * Concentric Liquid Glass group editor supporting static filters (countries, include/exclude
 * protocols, keywords, regex) and dynamic auto top-% rules.
 */
@Composable
fun SubgroupEditorDialog(
    initial: NodeGroupRule?,
    allNodes: List<Node>,
    subscriptions: List<Subscription> = emptyList(),
    allGroups: List<NodeGroupRule> = emptyList(),
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (NodeGroupRule) -> Unit,
    onDelete: ((String) -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    val defaultName = stringResource(R.string.subgroup_default_name).lowercase(Locale.ROOT)

    var name by remember { mutableStateOf(initial?.name ?: "") }
    var groupKind by remember { mutableStateOf(initial?.kind ?: GroupKind.STATIC) }
    var selectionMode by remember { mutableStateOf(initial?.selectionMode ?: SelectionMode.AUTO_URLTEST) }
    var chainDetourGroupId by remember { mutableStateOf(initial?.chainDetourGroupId) }
    var networkScope by remember { mutableStateOf(initial?.networkScope ?: NetworkScope.ALL) }
    var topPercent by remember { mutableIntStateOf(initial?.topPercent ?: 10) }
    var rebuildSchedule by remember {
        mutableStateOf(initial?.rebuildSchedule ?: DynamicRebuildSchedule.TWICE_DAILY)
    }
    val draftGroupId = remember(initial) { initial?.id ?: "grp_${UUID.randomUUID().toString().take(8)}" }
    val availableDetourGroups = remember(allGroups, draftGroupId) {
        allGroups.filter { it.id != draftGroupId }
    }
    val hasCycleError = remember(allGroups, draftGroupId, chainDetourGroupId) {
        !ProxyChainValidator.canSetDetour(allGroups, draftGroupId, chainDetourGroupId)
    }
    var countryMode by remember {
        mutableStateOf(
            if (initial != null && initial.include.countries.isNotEmpty()) {
                CountryRuleMode.INCLUDE
            } else {
                CountryRuleMode.EXCLUDE
            },
        )
    }
    var includeCountries by remember { mutableStateOf(initial?.include?.countries.orEmpty().toSet()) }
    var excludeCountries by remember { mutableStateOf(initial?.exclude?.countries.orEmpty().toSet()) }
    val selectedCountries = if (countryMode == CountryRuleMode.INCLUDE) includeCountries else excludeCountries
    var countriesExpanded by remember { mutableStateOf(includeCountries.isNotEmpty() || excludeCountries.isNotEmpty()) }
    var countryQuery by remember { mutableStateOf("") }
    var includeKeywords by remember { mutableStateOf(initial?.include?.keywords?.joinToString(", ") ?: "") }
    var excludeKeywords by remember { mutableStateOf(initial?.exclude?.keywords?.joinToString(", ") ?: "") }
    var includeRegex by remember { mutableStateOf(initial?.include?.regex.orEmpty()) }
    var excludeRegex by remember { mutableStateOf(initial?.exclude?.regex.orEmpty()) }
    var selectedProtocols by remember { mutableStateOf(initial?.include?.protocols?.toSet() ?: emptySet()) }
    var excludedProtocols by remember { mutableStateOf(initial?.exclude?.protocols?.toSet() ?: emptySet()) }
    var protocolsExpanded by remember { mutableStateOf(selectedProtocols.isNotEmpty()) }
    var excludeProtocolsExpanded by remember { mutableStateOf(excludedProtocols.isNotEmpty()) }
    var selectedSubIds by remember { mutableStateOf(initial?.selectedSubscriptionIds?.toSet() ?: emptySet()) }

    val countryCounts = remember(allNodes) {
        buildMap<String, Int> {
            allNodes.forEach { node ->
                val code = node.countryCode?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
                    ?: CountryDictionary.detectCountryCode(node.name)
                if (code != null) put(code, (get(code) ?: 0) + 1)
            }
        }
    }
    val activeLocale = LocalConfiguration.current.locales.get(0) ?: java.util.Locale.getDefault()
    val countryNameMaps = remember(countryCounts, activeLocale) {
        val localized = HashMap<String, String>(countryCounts.size)
        val english = HashMap<String, String>(countryCounts.size)
        countryCounts.keys.forEach { code ->
            localized[code] = localizedCountryName(code, activeLocale)
            english[code] = java.util.Locale.Builder().setRegion(code).build()
                .getDisplayCountry(java.util.Locale.ENGLISH).lowercase(java.util.Locale.ENGLISH)
        }
        localized to english
    }
    val availableCountries = remember(countryNameMaps) {
        countryNameMaps.first.keys.sortedBy { countryNameMaps.first[it].orEmpty() }
    }
    val filteredCountries = remember(availableCountries, countryQuery, countryNameMaps, activeLocale) {
        val q = countryQuery.trim().lowercase(activeLocale)
        if (q.isEmpty()) availableCountries else availableCountries.filter { code ->
            val localized = countryNameMaps.first[code].orEmpty()
            val english = countryNameMaps.second[code].orEmpty()
            code.lowercase(java.util.Locale.ROOT).contains(q) || localized.contains(q) || english.contains(q)
        }
    }
    val availableProtocols = remember(allNodes) {
        allNodes.map { it.protocol }.distinct().sortedBy { it.ordinal }.ifEmpty {
            listOf(
                NodeProtocol.VLESS,
                NodeProtocol.HYSTERIA2,
                NodeProtocol.TROJAN,
                NodeProtocol.SHADOWSOCKS,
                NodeProtocol.TUIC,
            )
        }
    }

    val draftRule = remember(
        initial, draftGroupId, name, groupKind, selectionMode, chainDetourGroupId, topPercent, rebuildSchedule, networkScope,
        includeCountries, excludeCountries, includeKeywords, excludeKeywords,
        includeRegex, excludeRegex, selectedProtocols, excludedProtocols, selectedSubIds, defaultName,
    ) {
        val inKw = includeKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val exKw = excludeKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val newInclude = GroupFilter(
            countries = includeCountries.toList(),
            keywords = inKw,
            regex = includeRegex.trim().takeIf { it.isNotEmpty() },
            protocols = selectedProtocols.toList(),
        )
        val newExclude = GroupFilter(
            countries = excludeCountries.toList(),
            keywords = exKw,
            regex = excludeRegex.trim().takeIf { it.isNotEmpty() },
            protocols = excludedProtocols.toList(),
        )
        val resolvedName = name.trim().lowercase(Locale.ROOT).ifBlank { defaultName }
        initial?.copy(
            name = resolvedName,
            networkScope = networkScope,
            selectionMode = selectionMode,
            chainDetourGroupId = chainDetourGroupId,
            include = newInclude,
            exclude = newExclude,
            selectedSubscriptionIds = selectedSubIds.toList(),
            kind = groupKind,
            topPercent = topPercent,
            rebuildSchedule = rebuildSchedule,
        ) ?: NodeGroupRule(
            id = draftGroupId,
            name = resolvedName,
            networkScope = networkScope,
            selectionMode = selectionMode,
            chainDetourGroupId = chainDetourGroupId,
            include = newInclude,
            exclude = newExclude,
            selectedSubscriptionIds = selectedSubIds.toList(),
            kind = groupKind,
            topPercent = topPercent,
            rebuildSchedule = rebuildSchedule,
        )
    }

    val preview = remember(draftRule, allNodes) {
        NodeGroupEngine.evaluate(CompiledNodeGroupRule(draftRule), allNodes, enableFallback = false)
    }
    val matchRatio = if (allNodes.isNotEmpty()) preview.matched.size.toFloat() / allNodes.size else 0f
    val animRatio by animateFloatAsState(
        targetValue = matchRatio.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 340f),
        label = "SubgroupMatchBar",
    )

    val allText = stringResource(R.string.net_all).lowercase(Locale.ROOT)
    val excludeWord = stringResource(R.string.subgroup_countries_exclude).lowercase(Locale.ROOT)
    val includeWord = stringResource(R.string.subgroup_countries_include).lowercase(Locale.ROOT)
    val countryChevronRot by animateFloatAsState(
        targetValue = if (countriesExpanded) 90f else 0f,
        animationSpec = SereneMotion.SpatialFast,
        label = "CountryChevron",
    )
    val modeAccent by animateColorAsState(
        targetValue = if (countryMode == CountryRuleMode.EXCLUDE) palette.danger else palette.accent,
        animationSpec = SereneMotion.ColorTween,
        label = "CountryModeAccent",
    )

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
        cardModifier = Modifier.heightIn(max = 640.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (initial == null) R.string.subgroup_new_title else R.string.subgroup_edit_title,
                        ).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .sereneRowSurface(
                                shape = SereneShapes.Capsule,
                                fillColor = palette.accentSoft,
                                borderColor = palette.accent.copy(alpha = 0.40f),
                                borderWidth = 0.7.dp,
                            )
                            .padding(horizontal = 11.dp, vertical = 4.dp),
                    ) {
                        SmoothOdometerText(
                            text = "${preview.matched.size} / ${allNodes.size}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent,
                            coalesceMs = 35L,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(SereneShapes.Capsule)
                        .background(palette.surfaceSubtle),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animRatio.coerceAtLeast(if (preview.matched.isEmpty()) 0f else 0.02f))
                            .fillMaxHeight()
                            .background(palette.accent, SereneShapes.Capsule),
                    )
                }
            }

            DialogInsetTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = stringResource(R.string.subgroup_name_hint).lowercase(Locale.ROOT),
                singleLine = true,
                trailing = if (name.isNotEmpty()) {
                    { DialogMiniActionPill(label = "×", onClick = { name = "" }) }
                } else {
                    null
                },
            )

            SereneLiquidSegmentedControl(
                items = listOf(
                    GroupKind.STATIC to stringResource(R.string.subgroup_kind_static).lowercase(Locale.ROOT),
                    GroupKind.DYNAMIC_TOP to stringResource(R.string.subgroup_kind_dynamic).lowercase(Locale.ROOT),
                ),
                selected = groupKind,
                onSelect = { groupKind = it },
                height = 38.dp,
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SubgroupAdvancedRoutingSection(
                    selectionMode = selectionMode,
                    onSelectionModeChange = { selectionMode = it },
                    chainDetourGroupId = chainDetourGroupId,
                    availableDetourGroups = availableDetourGroups,
                    hasCycleError = hasCycleError,
                    onSelectDetour = { chainDetourGroupId = it },
                    onApplyWifiPreset = {
                        val preset = NodeGroupPresets.wifiFastRule(id = draftGroupId)
                        name = preset.name
                        networkScope = preset.networkScope
                        selectionMode = preset.selectionMode
                        selectedProtocols = preset.include.protocols.toSet()
                        protocolsExpanded = true
                    },
                    onApplyCellularPreset = {
                        val preset = NodeGroupPresets.cellularAntiDpiRule(id = draftGroupId)
                        name = preset.name
                        networkScope = preset.networkScope
                        selectionMode = preset.selectionMode
                        selectedProtocols = preset.include.protocols.toSet()
                        protocolsExpanded = true
                    },
                )
                DynamicGroupSection(
                    visible = groupKind == GroupKind.DYNAMIC_TOP,
                    topPercent = topPercent,
                    estimatedCount = preview.matched.size,
                    schedule = rebuildSchedule,
                    onSelectPercent = { topPercent = it },
                    onSelectSchedule = { rebuildSchedule = it },
                )
                if (availableCountries.isNotEmpty()) {
                    DialogInsetCard(
                        borderColor = if (selectedCountries.isNotEmpty()) modeAccent.copy(alpha = 0.36f) else null,
                        contentPadding = 12.dp,
                        contentSpacing = 10.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { countriesExpanded = !countriesExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.subgroup_mode_label).lowercase(Locale.ROOT),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (selectedCountries.isEmpty()) {
                                    Text(text = allText, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                                } else {
                                    val sorted = selectedCountries.sorted()
                                    Text(
                                        text = if (countryMode == CountryRuleMode.EXCLUDE) excludeWord else includeWord,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = modeAccent,
                                    )
                                    sorted.take(3).forEach { code ->
                                        CountryFlagBadge(countryCode = code, height = 12.dp, cornerRadius = 2.5.dp)
                                    }
                                    if (sorted.size > 3) {
                                        Text(text = "+${sorted.size - 3}", style = MaterialTheme.typography.labelMedium, color = modeAccent)
                                    }
                                }
                                Icon(
                                    imageVector = SereneIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = countryChevronRot },
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = countriesExpanded,
                            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180)),
                            exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SereneLiquidSegmentedControl(
                                    items = listOf(CountryRuleMode.EXCLUDE to excludeWord, CountryRuleMode.INCLUDE to includeWord),
                                    selected = countryMode,
                                    onSelect = { countryMode = it },
                                    height = 36.dp,
                                )
                                if (availableCountries.size > 8) {
                                    DialogInsetTextField(
                                        value = countryQuery,
                                        onValueChange = { countryQuery = it },
                                        placeholder = stringResource(R.string.bypass_search_hint).lowercase(Locale.ROOT),
                                        minHeight = 44.dp,
                                        trailing = if (countryQuery.isNotEmpty()) {
                                            { DialogMiniActionPill(label = "×", onClick = { countryQuery = "" }) }
                                        } else null,
                                    )
                                }
                                SereneCountryPickerList(
                                    codes = filteredCountries,
                                    counts = countryCounts,
                                    selected = selectedCountries,
                                    accentColor = modeAccent,
                                    onToggle = { code ->
                                        if (countryMode == CountryRuleMode.INCLUDE) {
                                            includeCountries = if (code in includeCountries) includeCountries - code else includeCountries + code
                                        } else {
                                            excludeCountries = if (code in excludeCountries) excludeCountries - code else excludeCountries + code
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                SubgroupProtocolsCard(
                    title = stringResource(R.string.subgroup_protocols_label).lowercase(Locale.ROOT),
                    availableProtocols = availableProtocols,
                    selectedProtocols = selectedProtocols,
                    expanded = protocolsExpanded,
                    accentColor = palette.accent,
                    allText = allText,
                    onToggleExpanded = { protocolsExpanded = !protocolsExpanded },
                    onToggleProtocol = { proto ->
                        selectedProtocols = if (proto in selectedProtocols) selectedProtocols - proto else selectedProtocols + proto
                    },
                )

                SubgroupProtocolsCard(
                    title = stringResource(R.string.subgroup_protocols_exclude_label).lowercase(Locale.ROOT),
                    availableProtocols = availableProtocols,
                    selectedProtocols = excludedProtocols,
                    expanded = excludeProtocolsExpanded,
                    accentColor = palette.danger,
                    allText = "—",
                    onToggleExpanded = { excludeProtocolsExpanded = !excludeProtocolsExpanded },
                    onToggleProtocol = { proto ->
                        excludedProtocols = if (proto in excludedProtocols) excludedProtocols - proto else excludedProtocols + proto
                    },
                )

                if (subscriptions.size > 1) {
                    SubgroupSubscriptionsCard(
                        subscriptions = subscriptions,
                        selectedSubIds = selectedSubIds,
                        onToggleSub = { id ->
                            selectedSubIds = if (id in selectedSubIds) selectedSubIds - id else selectedSubIds + id
                        },
                    )
                }

                SubgroupKeywordsAndRegexCard(
                    includeKeywords = includeKeywords,
                    excludeKeywords = excludeKeywords,
                    includeRegex = includeRegex,
                    excludeRegex = excludeRegex,
                    onIncludeKeywordsChange = { includeKeywords = it },
                    onExcludeKeywordsChange = { excludeKeywords = it },
                    onIncludeRegexChange = { includeRegex = it },
                    onExcludeRegexChange = { excludeRegex = it },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.spacedBy(SereneDialogTokens.FooterButtonGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val isEditing = initial != null && onDelete != null
                DialogFooterGhostButton(
                    text = stringResource(if (isEditing) R.string.action_delete else R.string.action_cancel).lowercase(Locale.ROOT),
                    color = if (isEditing) palette.danger else palette.textSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        dismissWithMorph { if (isEditing) onDelete(initial.id) }
                    },
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_save).lowercase(Locale.ROOT),
                    enabled = !hasCycleError,
                    modifier = Modifier.weight(1f),
                    fillWidth = true,
                    onClick = {
                        if (!hasCycleError) {
                            val ruleToSave = draftRule
                            dismissWithMorph { onSave(ruleToSave) }
                        }
                    },
                )
            }
        }
    }
}
