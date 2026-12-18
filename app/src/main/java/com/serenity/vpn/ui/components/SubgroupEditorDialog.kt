package com.serenity.vpn.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
    var includeKeywords by remember {
        mutableStateOf(initial?.include?.keywords?.joinToString(", ") ?: "")
    }
    var selectedProtocols by remember {
        mutableStateOf(initial?.include?.protocols?.toSet() ?: emptySet())
    }
    var selectedSubIds by remember {
        mutableStateOf(initial?.selectedSubscriptionIds?.toSet() ?: emptySet())
    }

    val availableCountries = remember(allNodes) {
        allNodes.mapNotNull { node ->
            node.countryCode?.uppercase()?.takeIf { it.isNotBlank() }
                ?: CountryDictionary.detectCountryCode(node.name)
        }.distinct().sorted()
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SereneTokens.DialogMarginH)
                .sereneRowSurface(
                    shape = SereneShapes.Modal,
                    fillColor = palette.surfaceElevated,
                    borderColor = palette.rimTop,
                )
                .padding(SereneTokens.DialogPadding)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.DialogGap),
        ) {
            Text(
                text = stringResource(
                    if (initial == null) R.string.subgroup_new_title else R.string.subgroup_edit_title,
                ).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )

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

            SectionLabel(stringResource(R.string.subgroup_scope_label))
            SereneLiquidSegmentedControl(
                items = listOf(
                    NetworkScope.ALL to stringResource(R.string.net_all).lowercase(),
                    NetworkScope.WIFI_ONLY to stringResource(R.string.net_wifi).lowercase(),
                    NetworkScope.CELLULAR_ONLY to stringResource(R.string.net_lte).lowercase(),
                ),
                selected = scope,
                onSelect = { scope = it },
                height = SereneTokens.SegmentedHeight,
            )

            if (availableCountries.isNotEmpty()) {
                SectionLabel(stringResource(R.string.subgroup_mode_label))
                SereneLiquidSegmentedControl(
                    items = listOf(
                        CountryRuleMode.EXCLUDE to stringResource(R.string.subgroup_countries_exclude).lowercase(),
                        CountryRuleMode.INCLUDE to stringResource(R.string.subgroup_countries_include).lowercase(),
                    ),
                    selected = countryMode,
                    onSelect = { countryMode = it },
                    height = SereneTokens.SegmentedCompactHeight,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                    verticalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                ) {
                    availableCountries.forEach { code ->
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

            if (subscriptions.size > 1) {
                SectionLabel(stringResource(R.string.subgroup_subs_label))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                    verticalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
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

            SectionLabel(stringResource(R.string.subgroup_protocols_label))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                verticalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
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

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .sereneRowSurface(
                        shape = SereneShapes.Inner,
                        fillColor = palette.accentSoft.copy(alpha = 0.65f),
                    )
                    .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.Space12),
                verticalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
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

@Composable
private fun SectionLabel(text: String) {
    val palette = LocalSerenePalette.current
    Text(
        text = text.lowercase(),
        style = MaterialTheme.typography.labelMedium,
        color = palette.textSecondary,
    )
}

private fun countryCodeToFlag(code: String): String {
    val upper = code.uppercase()
    if (upper.length != 2 || !upper.all { it in 'A'..'Z' }) return ""
    val first = Character.codePointAt(upper, 0) - 0x41 + 0x1F1E6
    val second = Character.codePointAt(upper, 1) - 0x41 + 0x1F1E6
    return String(Character.toChars(first)) + String(Character.toChars(second))
}
