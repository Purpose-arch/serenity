package com.serenity.vpn.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.components.SubgroupEditorDialog
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ServersScreen(
    nodes: List<Node>,
    groups: List<NodeGroupRule>,
    pinnedGroupId: String?,
    selectionMode: SelectionMode,
    manualNodeId: String?,
    onSetSelectionMode: (SelectionMode) -> Unit,
    onSelectNode: (String) -> Unit,
    onPinGroup: (String?) -> Unit,
    onSaveGroup: (NodeGroupRule) -> Unit,
    onDeleteGroup: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    var showEditor by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<NodeGroupRule?>(null) }

    val activeRule = remember(groups, pinnedGroupId) {
        groups.firstOrNull { it.id == pinnedGroupId }
    }
    val evaluation = remember(activeRule, nodes) {
        activeRule?.let {
            NodeGroupEngine.evaluate(CompiledNodeGroupRule(it), nodes, enableFallback = true)
        }
    }
    val visibleNodes = evaluation?.matched ?: nodes

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.tab_servers).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.055f, glowColor = palette.glow)
                    .sereneGlass(
                        shape = SereneShapes.Capsule,
                        fillColor = palette.surfaceGlass,
                        rimTop = palette.rimTop,
                        rimBottom = palette.rimBottom,
                    )
                    .clickable { editingGroup = null; showEditor = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = SereneIcons.Plus,
                    contentDescription = "новая подгруппа",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Auto / Manual switch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(palette.surfaceGlass, SereneShapes.Capsule)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(SelectionMode.AUTO_URLTEST to "авто", SelectionMode.MANUAL to "вручную")
                .forEach { (mode, label) ->
                    val selected = selectionMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.04f, glowColor = palette.glow)
                            .background(
                                if (selected) palette.accentSoft else palette.background.copy(alpha = 0f),
                                SereneShapes.Capsule,
                            )
                            .clickable { onSetSelectionMode(mode) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) palette.accent else palette.textSecondary,
                        )
                    }
                }
        }

        // Horizontal user subgroups bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SubgroupPill(
                label = "все (${nodes.size})",
                selected = pinnedGroupId == null,
                onClick = { onPinGroup(null) },
                onLongClick = {},
            )
            groups.forEach { group ->
                val count = remember(group, nodes) {
                    NodeGroupEngine.evaluate(CompiledNodeGroupRule(group), nodes, enableFallback = false).matched.size
                }
                SubgroupPill(
                    label = "${group.name.lowercase()} ($count)",
                    selected = pinnedGroupId == group.id,
                    onClick = { onPinGroup(group.id) },
                    onLongClick = { editingGroup = group; showEditor = true },
                )
            }
        }

        if (evaluation?.usedFallback == true) {
            Text(
                text = "пусто — показан резервный список",
                style = MaterialTheme.typography.labelMedium,
                color = palette.warning,
            )
        }

        if (visibleNodes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .sereneGlass(
                        shape = SereneShapes.Outer,
                        fillColor = palette.surfaceGlass,
                        rimTop = palette.rimTop,
                        rimBottom = palette.rimBottom,
                    )
                    .padding(24.dp),
            ) {
                Text(
                    text = "добавьте подписку, чтобы увидеть серверы",
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textSecondary,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(visibleNodes, key = { it.nodeId }) { node ->
                    val isSelected = selectionMode == SelectionMode.MANUAL && manualNodeId == node.nodeId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .sereneTactileCapsule(shape = SereneShapes.Inner, pressScale = 1.025f, glowColor = palette.glow)
                            .sereneGlass(
                                shape = SereneShapes.Inner,
                                fillColor = if (isSelected) palette.accentSoft else palette.surfaceGlass,
                                rimTop = if (isSelected) palette.accent.copy(alpha = 0.6f) else palette.rimTop,
                                rimBottom = palette.rimBottom,
                            )
                            .clickable { onSelectNode(node.nodeId) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = node.name.lowercase(),
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isSelected) palette.accent else palette.textPrimary,
                            )
                            Text(
                                text = listOfNotNull(
                                    node.protocol.name.lowercase(),
                                    node.transport.takeIf { it.isNotBlank() }?.lowercase(),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                            )
                        }
                        Text(
                            text = node.latencyMs?.let { "$it ms" } ?: "— ms",
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.textSecondary,
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        SubgroupEditorDialog(
            initial = editingGroup,
            allNodes = nodes,
            onDismiss = { showEditor = false },
            onSave = onSaveGroup,
            onDelete = onDeleteGroup,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SubgroupPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Box(
        modifier = Modifier
            .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.04f, glowColor = palette.glow)
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = if (selected) palette.accentSoft else palette.surfaceGlass,
                rimTop = if (selected) palette.accent.copy(alpha = 0.6f) else palette.rimTop,
                rimBottom = palette.rimBottom,
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) palette.accent else palette.textSecondary,
        )
    }
}
