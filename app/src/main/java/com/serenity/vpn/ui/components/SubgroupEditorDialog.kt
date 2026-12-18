package com.serenity.vpn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.serenity.vpn.core.model.GroupFilter
import com.serenity.vpn.core.model.NetworkScope
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubgroupEditorDialog(
    initial: NodeGroupRule?,
    allNodes: List<Node>,
    onDismiss: () -> Unit,
    onSave: (NodeGroupRule) -> Unit,
    onDelete: ((String) -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var scope by remember { mutableStateOf(initial?.networkScope ?: NetworkScope.ALL) }
    var excludeRu by remember { mutableStateOf(initial?.exclude?.countries?.contains("RU") ?: true) }
    var includeKeywords by remember { mutableStateOf(initial?.include?.keywords?.joinToString(", ") ?: "") }
    var selectedProtocols by remember { mutableStateOf(initial?.include?.protocols?.toSet() ?: emptySet()) }

    val draftRule = remember(name, scope, excludeRu, includeKeywords, selectedProtocols) {
        val kw = includeKeywords.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        NodeGroupRule(
            id = initial?.id ?: "grp_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().ifBlank { "подгруппа" },
            networkScope = scope,
            include = GroupFilter(keywords = kw, protocols = selectedProtocols.toList()),
            exclude = GroupFilter(countries = if (excludeRu) listOf("RU") else emptyList()),
        )
    }
    val preview = remember(draftRule, allNodes) {
        NodeGroupEngine.evaluate(CompiledNodeGroupRule(draftRule), allNodes, enableFallback = false)
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .sereneGlass(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceElevated,
                    rimTop = palette.rimTop,
                    rimBottom = palette.rimBottom,
                )
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = if (initial == null) "новая подгруппа" else "редактировать подгруппу",
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("название (например, lte без рф)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("сеть", style = MaterialTheme.typography.labelLarge, color = palette.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(NetworkScope.ALL to "все", NetworkScope.WIFI_ONLY to "wi-fi", NetworkScope.CELLULAR_ONLY to "lte")
                    .forEach { (s, label) ->
                        FilterChipPill(label = label, selected = scope == s, onClick = { scope = s })
                    }
            }

            FilterChipPill(
                label = "исключить рф (ru / 🇷🇺)",
                selected = excludeRu,
                onClick = { excludeRu = !excludeRu },
            )

            OutlinedTextField(
                value = includeKeywords,
                onValueChange = { includeKeywords = it },
                label = { Text("слова в имени (через запятую)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("протоколы", style = MaterialTheme.typography.labelLarge, color = palette.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(NodeProtocol.VLESS, NodeProtocol.HYSTERIA2, NodeProtocol.TROJAN, NodeProtocol.SHADOWSOCKS, NodeProtocol.TUIC)
                    .forEach { proto ->
                        val active = proto in selectedProtocols
                        FilterChipPill(
                            label = proto.name.lowercase(),
                            selected = active,
                            onClick = {
                                selectedProtocols = if (active) selectedProtocols - proto else selectedProtocols + proto
                            },
                        )
                    }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.accentSoft, SereneShapes.Inner)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text = "подходит: ${preview.matched.size} из ${allNodes.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.accent,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (initial != null && onDelete != null) {
                    Text(
                        text = "удалить",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.warning,
                        modifier = Modifier
                            .clickable { onDelete(initial.id); onDismiss() }
                            .padding(8.dp),
                    )
                } else {
                    Text(
                        text = "отмена",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .clickable { onDismiss() }
                            .padding(8.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.05f, glowColor = palette.glow)
                        .background(palette.accent, SereneShapes.Capsule)
                        .clickable { onSave(draftRule); onDismiss() }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "сохранить",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.background,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Box(
        modifier = Modifier
            .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.04f, glowColor = palette.glow)
            .background(
                if (selected) palette.accentSoft else palette.background.copy(alpha = 0.45f),
                SereneShapes.Capsule,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) palette.accent else palette.textSecondary,
        )
    }
}
