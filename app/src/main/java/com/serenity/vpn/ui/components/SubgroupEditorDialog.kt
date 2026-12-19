package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.CountryDictionary
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.icons.SereneIcons
import java.util.UUID

private enum class CountryRuleMode { INCLUDE, EXCLUDE }

/**
 * Redesigned from scratch: calm, fast, concentric Liquid Glass group editor.
 * - Live odometer match count + slim animated match ratio bar pinned under header.
 * - Sleek inset `name` field with zero Material floating-label clutter.
 * - Collapsible concentric cards for Countries & Protocols with synchronized exits.
 * - Color-coded include (green dot) / exclude (red dot) keyword rules.
 * - Sticky footer with `delete`/`cancel` and `save`.
 */
@Composable
fun SubgroupEditorDialog(
    initial: NodeGroupRule?,
    allNodes: List<Node>,
    subscriptions: List<Subscription> = emptyList(),
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (NodeGroupRule) -> Unit,
    onDelete: ((String) -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    val defaultName = stringResource(R.string.subgroup_default_name).lowercase()

    var name by remember { mutableStateOf(initial?.name ?: "") }
    var groupKind by remember { mutableStateOf(initial?.kind ?: GroupKind.STATIC) }
    var topPercent by remember { mutableStateOf(initial?.topPercent ?: 10) }
    var rebuildSchedule by remember {
        mutableStateOf(initial?.rebuildSchedule ?: DynamicRebuildSchedule.TWICE_DAILY)
    }
    val scope = remember(initial) { initial?.networkScope ?: NetworkScope.ALL }
    var countryMode by remember {
        mutableStateOf(
            if (initial != null && initial.include.countries.isNotEmpty()) {
                CountryRuleMode.INCLUDE
            } else {
                CountryRuleMode.EXCLUDE
            },
        )
    }
    var selectedCountries by remember {
        mutableStateOf(
            (initial?.include?.countries.orEmpty() + initial?.exclude?.countries.orEmpty()).toSet(),
        )
    }
    var countriesExpanded by remember { mutableStateOf(selectedCountries.isNotEmpty()) }
    var countryQuery by remember { mutableStateOf("") }
    var includeKeywords by remember {
        mutableStateOf(initial?.include?.keywords?.joinToString(", ") ?: "")
    }
    var excludeKeywords by remember {
        mutableStateOf(initial?.exclude?.keywords?.joinToString(", ") ?: "")
    }
    var selectedProtocols by remember {
        mutableStateOf(initial?.include?.protocols?.toSet() ?: emptySet())
    }
    var protocolsExpanded by remember { mutableStateOf(selectedProtocols.isNotEmpty()) }
    var selectedSubIds by remember {
        mutableStateOf(initial?.selectedSubscriptionIds?.toSet() ?: emptySet())
    }

    val countryCounts = remember(allNodes) {
        buildMap<String, Int> {
            allNodes.forEach { node ->
                val code = node.countryCode?.uppercase()?.takeIf { it.isNotBlank() }
                    ?: CountryDictionary.detectCountryCode(node.name)
                if (code != null) {
                    put(code, (get(code) ?: 0) + 1)
                }
            }
        }
    }
    val availableCountries = remember(countryCounts) {
        countryCounts.keys.sortedBy { localizedCountryName(it) }
    }
    val filteredCountries = remember(availableCountries, countryQuery) {
        val q = countryQuery.trim().lowercase()
        if (q.isEmpty()) {
            availableCountries
        } else {
            availableCountries.filter { code ->
                val localized = localizedCountryName(code)
                val english = java.util.Locale("", code).getDisplayCountry(java.util.Locale.ENGLISH).lowercase()
                code.lowercase().contains(q) || localized.contains(q) || english.contains(q)
            }
        }
    }

    val availableProtocols = remember(allNodes) {
        val detected = allNodes.map { it.protocol }.distinct().sortedBy { it.ordinal }
        detected.ifEmpty {
            listOf(
                NodeProtocol.VLESS,
                NodeProtocol.HYSTERIA2,
                NodeProtocol.TROJAN,
                NodeProtocol.SHADOWSOCKS,
                NodeProtocol.TUIC,
                NodeProtocol.WIREGUARD,
            )
        }
    }

    val draftRule = remember(
        name,
        groupKind,
        topPercent,
        rebuildSchedule,
        scope,
        countryMode,
        selectedCountries,
        includeKeywords,
        excludeKeywords,
        selectedProtocols,
        selectedSubIds,
        defaultName,
    ) {
        val inKw = includeKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val exKw = excludeKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val includeCountries = if (countryMode == CountryRuleMode.INCLUDE) selectedCountries.toList() else emptyList()
        val excludeCountries = if (countryMode == CountryRuleMode.EXCLUDE) selectedCountries.toList() else emptyList()
        NodeGroupRule(
            id = initial?.id ?: "grp_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().lowercase().ifBlank { defaultName },
            networkScope = scope,
            include = GroupFilter(
                countries = includeCountries,
                keywords = inKw,
                regex = initial?.include?.regex,
                protocols = selectedProtocols.toList(),
            ),
            exclude = GroupFilter(
                countries = excludeCountries,
                keywords = exKw,
                regex = initial?.exclude?.regex,
                protocols = initial?.exclude?.protocols.orEmpty(),
            ),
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

    val allText = stringResource(R.string.net_all).lowercase()
    val excludeWord = stringResource(R.string.subgroup_countries_exclude).lowercase()
    val includeWord = stringResource(R.string.subgroup_countries_include).lowercase()
    val protocolSummary = if (selectedProtocols.isEmpty()) {
        allText
    } else {
        selectedProtocols.sortedBy { it.ordinal }.joinToString(", ") { it.name.lowercase() }
    }

    val countryChevronRot by animateFloatAsState(
        targetValue = if (countriesExpanded) 90f else 0f,
        animationSpec = SereneMotion.SpatialFast,
        label = "CountryChevron",
    )
    val protoChevronRot by animateFloatAsState(
        targetValue = if (protocolsExpanded) 90f else 0f,
        animationSpec = SereneMotion.SpatialFast,
        label = "ProtoChevron",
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
        Column(
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            // Header + live match pill + slim progress track
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (initial == null) R.string.subgroup_new_title else R.string.subgroup_edit_title,
                        ).lowercase(),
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

            // Sleek inline group name field
            DialogInsetTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = stringResource(R.string.subgroup_name_hint).lowercase(),
                singleLine = true,
                trailing = if (name.isNotEmpty()) {
                    {
                        DialogMiniActionPill(label = "×", onClick = { name = "" })
                    }
                } else {
                    null
                },
            )

            // Group mode: static filters vs dynamic auto top-%
            SereneLiquidSegmentedControl(
                items = listOf(
                    GroupKind.STATIC to stringResource(R.string.subgroup_kind_static).lowercase(),
                    GroupKind.DYNAMIC_TOP to stringResource(R.string.subgroup_kind_dynamic).lowercase(),
                ),
                selected = groupKind,
                onSelect = { groupKind = it },
                height = 38.dp,
            )

            // Scrollable rule cards
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DynamicGroupSection(
                    visible = groupKind == GroupKind.DYNAMIC_TOP,
                    topPercent = topPercent,
                    estimatedCount = preview.matched.size,
                    schedule = rebuildSchedule,
                    onSelectPercent = { topPercent = it },
                    onSelectSchedule = { rebuildSchedule = it },
                )
                // Countries card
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
                                text = stringResource(R.string.subgroup_mode_label).lowercase(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (selectedCountries.isEmpty()) {
                                    Text(
                                        text = allText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textSecondary,
                                    )
                                } else {
                                    val sorted = selectedCountries.sorted()
                                    Text(
                                        text = if (countryMode == CountryRuleMode.EXCLUDE) excludeWord else includeWord,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = modeAccent,
                                    )
                                    sorted.take(3).forEach { code ->
                                        CountryFlagBadge(
                                            countryCode = code,
                                            height = 12.dp,
                                            cornerRadius = 2.5.dp,
                                        )
                                    }
                                    if (sorted.size > 3) {
                                        Text(
                                            text = "+${sorted.size - 3}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = modeAccent,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = SereneIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = palette.textSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .graphicsLayer { rotationZ = countryChevronRot },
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
                                    items = listOf(
                                        CountryRuleMode.EXCLUDE to excludeWord,
                                        CountryRuleMode.INCLUDE to includeWord,
                                    ),
                                    selected = countryMode,
                                    onSelect = { countryMode = it },
                                    height = 36.dp,
                                )
                                if (availableCountries.size > 8) {
                                    DialogInsetTextField(
                                        value = countryQuery,
                                        onValueChange = { countryQuery = it },
                                        placeholder = stringResource(R.string.bypass_search_hint).lowercase(),
                                        minHeight = 38.dp,
                                        trailing = if (countryQuery.isNotEmpty()) {
                                            { DialogMiniActionPill(label = "×", onClick = { countryQuery = "" }) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                                if (selectedCountries.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${selectedCountries.size} / ${availableCountries.size}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = modeAccent,
                                        )
                                        DialogMiniActionPill(
                                            label = stringResource(R.string.action_clear).lowercase(),
                                            accent = modeAccent,
                                            onClick = { selectedCountries = emptySet() },
                                        )
                                    }
                                }
                                SereneCountryPickerList(
                                    codes = filteredCountries,
                                    counts = countryCounts,
                                    selected = selectedCountries,
                                    accentColor = modeAccent,
                                    onToggle = { code ->
                                        selectedCountries = if (code in selectedCountries) {
                                            selectedCountries - code
                                        } else {
                                            selectedCountries + code
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // Protocols card
                DialogInsetCard(
                    borderColor = if (selectedProtocols.isNotEmpty()) palette.accent.copy(alpha = 0.36f) else null,
                    contentPadding = 12.dp,
                    contentSpacing = 10.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { protocolsExpanded = !protocolsExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.subgroup_protocols_label).lowercase(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SereneFadingText(
                                text = protocolSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selectedProtocols.isEmpty()) palette.textSecondary else palette.accent,
                                maxLines = 1,
                                fadeWidth = 14.dp,
                            )
                            Icon(
                                imageVector = SereneIcons.ChevronRight,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer { rotationZ = protoChevronRot },
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = protocolsExpanded,
                        enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180)),
                        exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
                    ) {
                        SereneChipGrid(
                            items = availableProtocols,
                            columns = 3,
                            label = { proto -> proto.name.lowercase() },
                            isSelected = { proto -> proto in selectedProtocols },
                            accentColor = palette.accent,
                            onToggle = { proto ->
                                selectedProtocols = if (proto in selectedProtocols) {
                                    selectedProtocols - proto
                                } else {
                                    selectedProtocols + proto
                                }
                            },
                        )
                    }
                }

                // Subscriptions filter card (only when >1 sub exists)
                if (subscriptions.size > 1) {
                    DialogInsetCard(
                        contentPadding = 12.dp,
                        contentSpacing = 8.dp,
                    ) {
                        Text(
                            text = stringResource(R.string.subgroup_subs_label).lowercase(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                        )
                        SereneChipGrid(
                            items = subscriptions,
                            columns = 2,
                            label = { sub -> sub.title.lowercase() },
                            isSelected = { sub -> sub.id in selectedSubIds },
                            accentColor = palette.accent,
                            onToggle = { sub ->
                                selectedSubIds = if (sub.id in selectedSubIds) {
                                    selectedSubIds - sub.id
                                } else {
                                    selectedSubIds + sub.id
                                }
                            },
                        )
                    }
                }

                // Keywords card (include / exclude with subtle color dots)
                DialogInsetCard(
                    contentPadding = 12.dp,
                    contentSpacing = 8.dp,
                ) {
                    Text(
                        text = stringResource(R.string.subgroup_keywords_hint).lowercase(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                    )
                    DialogInsetTextField(
                        value = includeKeywords,
                        onValueChange = { includeKeywords = it },
                        placeholder = stringResource(R.string.subgroup_keywords_include_hint).lowercase(),
                        leadingDotColor = palette.connected,
                        accentColor = palette.connected,
                        minHeight = 40.dp,
                    )
                    DialogInsetTextField(
                        value = excludeKeywords,
                        onValueChange = { excludeKeywords = it },
                        placeholder = stringResource(R.string.subgroup_keywords_exclude_hint).lowercase(),
                        leadingDotColor = palette.danger,
                        accentColor = palette.danger,
                        minHeight = 40.dp,
                    )
                }
            }

            // Sticky footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val isEditing = initial != null && onDelete != null
                DialogFooterGhostButton(
                    text = stringResource(if (isEditing) R.string.action_delete else R.string.action_cancel).lowercase(),
                    color = if (isEditing) palette.danger else palette.textSecondary,
                    onClick = {
                        dismissWithMorph {
                            if (isEditing) onDelete(initial.id)
                        }
                    },
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_save).lowercase(),
                    enabled = true,
                    onClick = {
                        val ruleToSave = draftRule
                        dismissWithMorph { onSave(ruleToSave) }
                    },
                )
            }
        }
    }
}
