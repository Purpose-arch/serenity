package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.serenity.vpn.R
import com.serenity.vpn.core.model.GroupFilter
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
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.icons.SereneIcons
import java.util.UUID

private enum class CountryRuleMode { INCLUDE, EXCLUDE }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubgroupEditorDialog(
    initial: NodeGroupRule?,
    allNodes: List<Node>,
    subscriptions: List<Subscription> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (NodeGroupRule) -> Unit,
    onDelete: ((String) -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    val defaultName = stringResource(R.string.subgroup_default_name).lowercase()

    var name by remember { mutableStateOf(initial?.name ?: "") }
    var scope by remember { mutableStateOf(initial?.networkScope ?: NetworkScope.ALL) }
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
    var countriesExpanded by remember { mutableStateOf(false) }
    var countryQuery by remember { mutableStateOf("") }
    var includeKeywords by remember {
        mutableStateOf(initial?.include?.keywords?.joinToString(", ") ?: "")
    }
    var selectedProtocols by remember {
        mutableStateOf(initial?.include?.protocols?.toSet() ?: emptySet())
    }
    var protocolsExpanded by remember { mutableStateOf(false) }
    var selectedSubIds by remember {
        mutableStateOf(initial?.selectedSubscriptionIds?.toSet() ?: emptySet())
    }

    val availableCountries = remember(allNodes) {
        allNodes.mapNotNull { node ->
            node.countryCode?.uppercase()?.takeIf { it.isNotBlank() }
                ?: CountryDictionary.detectCountryCode(node.name)
        }.distinct().sorted()
    }
    val filteredCountries = remember(availableCountries, countryQuery) {
        val q = countryQuery.trim().lowercase()
        if (q.isEmpty()) availableCountries else availableCountries.filter { it.lowercase().contains(q) }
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
        scope,
        countryMode,
        selectedCountries,
        includeKeywords,
        selectedProtocols,
        selectedSubIds,
        defaultName,
    ) {
        val kw = includeKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val includeCountries = if (countryMode == CountryRuleMode.INCLUDE) selectedCountries.toList() else emptyList()
        val excludeCountries = if (countryMode == CountryRuleMode.EXCLUDE) selectedCountries.toList() else emptyList()
        NodeGroupRule(
            id = initial?.id ?: "grp_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().lowercase().ifBlank { defaultName },
            networkScope = scope,
            include = GroupFilter(
                countries = includeCountries,
                keywords = kw,
                protocols = selectedProtocols.toList(),
            ),
            exclude = GroupFilter(countries = excludeCountries),
            selectedSubscriptionIds = selectedSubIds.toList(),
        )
    }

    val preview = remember(draftRule, allNodes) {
        NodeGroupEngine.evaluate(CompiledNodeGroupRule(draftRule), allNodes, enableFallback = false)
    }
    val matchRatio = if (allNodes.isNotEmpty()) preview.matched.size.toFloat() / allNodes.size else 0f
    val animRatio by animateFloatAsState(
        targetValue = matchRatio.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f),
        label = "SubgroupMatchBar",
    )

    val allText = stringResource(R.string.net_all).lowercase()
    val countrySummary = when {
        selectedCountries.isEmpty() -> allText
        else -> {
            val prefix = if (countryMode == CountryRuleMode.EXCLUDE) "−" else "+"
            val sorted = selectedCountries.sorted()
            val head = sorted.take(3).joinToString(" ") { "${countryCodeToFlag(it)} ${it.lowercase()}".trim() }
            val tail = if (sorted.size > 3) " +${sorted.size - 3}" else ""
            "$prefix $head$tail"
        }
    }
    val protocolSummary = if (selectedProtocols.isEmpty()) {
        allText
    } else {
        selectedProtocols.sortedBy { it.ordinal }.joinToString(", ") { it.name.lowercase() }
    }

    val countryChevronRot by animateFloatAsState(
        targetValue = if (countriesExpanded) 90f else 0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f),
        label = "CountryChevron",
    )
    val protoChevronRot by animateFloatAsState(
        targetValue = if (protocolsExpanded) 90f else 0f,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 420f),
        label = "ProtoChevron",
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // Bounded modal height + pinned header/footer so it ALWAYS fits cleanly on screen
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp)
                .imePadding()
                .padding(horizontal = SereneTokens.DialogMarginH)
                .sereneRowSurface(
                    shape = SereneShapes.Modal,
                    fillColor = palette.surfaceElevated,
                    borderColor = palette.rimTop,
                )
                .padding(SereneTokens.DialogPadding),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.DialogGap),
        ) {
            // Pinned header
            Text(
                text = stringResource(
                    if (initial == null) R.string.subgroup_new_title else R.string.subgroup_edit_title,
                ).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )

            // Scrollable compact body
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SereneTokens.DialogGap),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.subgroup_name_hint).lowercase()) },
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

                SereneLiquidSegmentedControl(
                    items = listOf(
                        NetworkScope.ALL to stringResource(R.string.net_all).lowercase(),
                        NetworkScope.WIFI_ONLY to stringResource(R.string.net_wifi).lowercase(),
                        NetworkScope.CELLULAR_ONLY to stringResource(R.string.net_lte).lowercase(),
                    ),
                    selected = scope,
                    onSelect = { scope = it },
                    height = SereneTokens.SegmentedCompactHeight,
                )

                // Collapsed country picker row (expands smoothly on tap)
                if (availableCountries.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .sereneRowSurface(
                                shape = SereneShapes.Inner,
                                fillColor = palette.background.copy(alpha = 0.55f),
                                borderColor = palette.rimTop,
                                borderWidth = 0.65.dp,
                            ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { countriesExpanded = !countriesExpanded }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.subgroup_mode_label).lowercase(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.textPrimary,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = countrySummary,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selectedCountries.isEmpty()) palette.textSecondary else palette.accent,
                                )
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
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SereneLiquidSegmentedControl(
                                    items = listOf(
                                        CountryRuleMode.EXCLUDE to stringResource(R.string.subgroup_countries_exclude).lowercase(),
                                        CountryRuleMode.INCLUDE to stringResource(R.string.subgroup_countries_include).lowercase(),
                                    ),
                                    selected = countryMode,
                                    onSelect = { countryMode = it },
                                    height = 36.dp,
                                )
                                if (availableCountries.size > 8) {
                                    OutlinedTextField(
                                        value = countryQuery,
                                        onValueChange = { countryQuery = it },
                                        label = { Text(stringResource(R.string.bypass_search_hint).lowercase()) },
                                        singleLine = true,
                                        shape = SereneShapes.Small,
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
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    filteredCountries.forEach { code ->
                                        val active = code in selectedCountries
                                        val flag = countryCodeToFlag(code)
                                        SereneGlassPillChip(
                                            label = "$flag ${code.lowercase()}".trim(),
                                            selected = active,
                                            accentColor = if (countryMode == CountryRuleMode.EXCLUDE) palette.danger else palette.accent,
                                            onClick = {
                                                selectedCountries = if (active) selectedCountries - code else selectedCountries + code
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Collapsed protocol picker row
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sereneRowSurface(
                            shape = SereneShapes.Inner,
                            fillColor = palette.background.copy(alpha = 0.55f),
                            borderColor = palette.rimTop,
                            borderWidth = 0.65.dp,
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { protocolsExpanded = !protocolsExpanded }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.subgroup_protocols_label).lowercase(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = protocolSummary,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selectedProtocols.isEmpty()) palette.textSecondary else palette.accent,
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
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        FlowRow(
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            availableProtocols.forEach { proto ->
                                val active = proto in selectedProtocols
                                SereneGlassPillChip(
                                    label = proto.name.lowercase(),
                                    selected = active,
                                    onClick = {
                                        selectedProtocols = if (active) selectedProtocols - proto else selectedProtocols + proto
                                    },
                                )
                            }
                        }
                    }
                }

                if (subscriptions.size > 1) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        subscriptions.forEach { sub ->
                            val active = sub.id in selectedSubIds
                            SereneGlassPillChip(
                                label = sub.title.lowercase(),
                                selected = active,
                                onClick = {
                                    selectedSubIds = if (active) selectedSubIds - sub.id else selectedSubIds + sub.id
                                },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = includeKeywords,
                    onValueChange = { includeKeywords = it },
                    label = { Text(stringResource(R.string.subgroup_keywords_hint).lowercase()) },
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

                // Live match count bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sereneRowSurface(
                            shape = SereneShapes.Inner,
                            fillColor = palette.accentSoft.copy(alpha = 0.55f),
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.subgroup_preview_count, preview.matched.size, allNodes.size).lowercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accent,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(SereneTokens.ProgressBarHeight)
                            .clip(SereneShapes.Capsule)
                            .background(palette.surfaceSubtle),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animRatio.coerceAtLeast(0.02f))
                                .fillMaxHeight()
                                .background(palette.accent, SereneShapes.Capsule),
                        )
                    }
                }
            }

            // Pinned footer buttons (always visible!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val secondaryText = if (initial != null && onDelete != null) {
                    stringResource(R.string.action_delete)
                } else {
                    stringResource(R.string.action_cancel)
                }.lowercase()
                val secondaryColor = if (initial != null && onDelete != null) {
                    palette.danger
                } else {
                    palette.textSecondary
                }
                Text(
                    text = secondaryText,
                    style = MaterialTheme.typography.labelLarge,
                    color = secondaryColor,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (initial != null && onDelete != null) onDelete(initial.id)
                            onDismiss()
                        }
                        .padding(horizontal = SereneTokens.Space12, vertical = SereneTokens.PillPaddingV + 2.dp),
                )
                SereneGlassPrimaryButton(
                    text = stringResource(R.string.action_save).lowercase(),
                    onClick = { onSave(draftRule); onDismiss() },
                )
            }
        }
    }
}

private fun countryCodeToFlag(code: String): String {
    val upper = code.uppercase()
    if (upper.length != 2 || !upper.all { it in 'A'..'Z' }) return ""
    val first = Character.codePointAt(upper, 0) - 0x41 + 0x1F1E6
    val second = Character.codePointAt(upper, 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(first)) + String(Character.toChars(second))
}
