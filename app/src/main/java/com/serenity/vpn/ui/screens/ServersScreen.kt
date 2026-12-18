package com.serenity.vpn.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneMotion
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.SubgroupEditorDialog
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ServersScreen(
    nodes: List<Node>,
    subscriptions: List<Subscription>,
    groups: List<NodeGroupRule>,
    pinnedGroupId: String?,
    selectionMode: SelectionMode,
    manualNodeId: String?,
    isTestingLatency: Boolean,
    onSetSelectionMode: (SelectionMode) -> Unit,
    onSelectNode: (String) -> Unit,
    onPinGroup: (String?) -> Unit,
    onSaveGroup: (NodeGroupRule) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onPingNodes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    var showEditor by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<NodeGroupRule?>(null) }
    var autoPingedNodeCount by rememberSaveable { mutableStateOf(0) }

    val uniqueNodes = remember(nodes) { nodes.distinctBy { it.nodeId } }

    val activeRule = remember(groups, pinnedGroupId) {
        groups.firstOrNull { it.id == pinnedGroupId }
    }
    val evaluation = remember(activeRule, uniqueNodes) {
        activeRule?.let {
            NodeGroupEngine.evaluate(CompiledNodeGroupRule(it), uniqueNodes, enableFallback = true)
        }
    }
    val visibleNodes = evaluation?.matched ?: uniqueNodes

    val groupCounts = remember(groups, uniqueNodes) {
        groups.associate { group ->
            group.id to NodeGroupEngine.evaluate(
                CompiledNodeGroupRule(group),
                uniqueNodes,
                enableFallback = false,
            ).matched.size
        }
    }

    // Automatically measure latency once per node-list size when opening with unmeasured nodes
    LaunchedEffect(uniqueNodes.size) {
        if (uniqueNodes.isNotEmpty() &&
            autoPingedNodeCount != uniqueNodes.size &&
            uniqueNodes.all { it.latencyMs == null } &&
            !isTestingLatency
        ) {
            autoPingedNodeCount = uniqueNodes.size
            onPingNodes()
        }
    }

    val autoBestNodeId = remember(visibleNodes, selectionMode) {
        if (selectionMode == SelectionMode.AUTO_URLTEST) {
            visibleNodes.filter { it.latencyMs != null }.minByOrNull { it.latencyMs!! }?.nodeId
        } else {
            null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = SereneTokens.ScreenPaddingH, vertical = SereneTokens.ScreenPaddingTop),
        verticalArrangement = Arrangement.spacedBy(SereneTokens.ItemGap),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SereneTokens.HeaderHeight)
                .padding(horizontal = SereneTokens.HeaderTitleInset),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.tab_servers).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (uniqueNodes.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(SereneTokens.IconButtonSize)
                            .sereneTactileCapsule(
                                shape = SereneShapes.Capsule,
                                pressScale = 1.09f,
                                glowColor = palette.glow,
                                glowAlpha = 0.16f,
                            )
                            .sereneGlass(
                                shape = SereneShapes.Capsule,
                                fillColor = palette.surfaceGlass,
                                rimTop = palette.rimTop,
                                rimBottom = palette.rimBottom,
                                specularTopAlpha = 0.12f,
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                enabled = !isTestingLatency,
                            ) { onPingNodes() },
                        contentAlignment = Alignment.Center,
                    ) {
                        SpinningRefreshIcon(
                            spinning = isTestingLatency,
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = if (isTestingLatency) palette.accent else palette.textPrimary,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(SereneTokens.IconButtonSize)
                        .sereneTactileCapsule(
                            shape = SereneShapes.Capsule,
                            pressScale = 1.09f,
                            glowColor = palette.glow,
                            glowAlpha = 0.16f,
                        )
                        .sereneGlass(
                            shape = SereneShapes.Capsule,
                            fillColor = palette.surfaceGlass,
                            rimTop = palette.rimTop,
                            rimBottom = palette.rimBottom,
                            specularTopAlpha = 0.12f,
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { editingGroup = null; showEditor = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = SereneIcons.Plus,
                        contentDescription = stringResource(R.string.action_new_subgroup),
                        tint = palette.textPrimary,
                        modifier = Modifier.size(SereneTokens.IconRow),
                    )
                }
            }
        }

        SereneLiquidSegmentedControl(
            items = listOf(
                SelectionMode.AUTO_URLTEST to stringResource(R.string.mode_auto).lowercase(),
                SelectionMode.MANUAL to stringResource(R.string.mode_manual).lowercase(),
            ),
            selected = selectionMode,
            onSelect = onSetSelectionMode,
            height = SereneTokens.SegmentedHeight,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
        ) {
            SubgroupPill(
                label = stringResource(R.string.servers_all_count, uniqueNodes.size).lowercase(),
                selected = pinnedGroupId == null,
                onClick = { onPinGroup(null) },
                onLongClick = {},
            )
            groups.forEach { group ->
                val count = groupCounts[group.id] ?: 0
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
                text = stringResource(R.string.servers_fallback_notice).lowercase(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.warning,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = SereneTokens.HeaderTitleInset),
            )
        }

        if (visibleNodes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .sereneRowSurface(
                        shape = SereneShapes.Outer,
                        fillColor = palette.surfaceRow,
                        borderColor = palette.rimTop,
                    )
                    .padding(SereneTokens.Space24),
            ) {
                Text(
                    text = stringResource(R.string.servers_empty).lowercase(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textSecondary,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = SereneTokens.BottomBarClearance),
                verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
            ) {
                itemsIndexed(visibleNodes, key = { index, node -> "${node.nodeId}_$index" }) { index, node ->
                    val isManualSelected = selectionMode == SelectionMode.MANUAL && manualNodeId == node.nodeId
                    val isAutoSelected = selectionMode == SelectionMode.AUTO_URLTEST && autoBestNodeId == node.nodeId
                    val isSelected = isManualSelected || isAutoSelected
                    val itemShape = SereneShapes.expressiveGroupShape(index, visibleNodes.size)
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val rowScale by animateFloatAsState(
                        targetValue = if (pressed) 0.985f else 1f,
                        animationSpec = SereneMotion.AppleInteractive,
                        label = "ServerRowScale",
                    )
                    val rowBg by animateColorAsState(
                        targetValue = if (isSelected) palette.accentSoft else palette.surfaceRow,
                        animationSpec = tween(160),
                        label = "ServerRowBg",
                    )
                    val latencyMs = node.latencyMs
                    val latencyColor = when {
                        latencyMs == null -> palette.textSecondary
                        latencyMs < 130 -> palette.connected
                        latencyMs < 280 -> palette.warning
                        else -> palette.danger
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
                            .graphicsLayer {
                                scaleX = rowScale
                                scaleY = rowScale
                            }
                            .sereneRowSurface(
                                shape = itemShape,
                                fillColor = rowBg,
                                borderColor = if (isSelected) palette.accent.copy(alpha = 0.45f) else Color.Transparent,
                                borderWidth = 0.8.dp,
                            )
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelectNode(node.nodeId) },
                            )
                            .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.RowPaddingV),
                        horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = node.name.lowercase(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) palette.accent else palette.textPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(
                                    node.protocol.name.lowercase(),
                                    node.transport.takeIf { it.isNotBlank() }?.lowercase(),
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                        ) {
                            if (latencyMs != null) {
                                Text(
                                    text = stringResource(R.string.servers_ms, latencyMs).lowercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = latencyColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier
                                        .background(latencyColor.copy(alpha = 0.12f), SereneShapes.Capsule)
                                        .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.BadgePaddingV),
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = SereneIcons.Check,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(SereneTokens.IconInline),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        SubgroupEditorDialog(
            initial = editingGroup,
            allNodes = uniqueNodes,
            subscriptions = subscriptions,
            onDismiss = { showEditor = false },
            onSave = onSaveGroup,
            onDelete = onDeleteGroup,
        )
    }
}

@Composable
private fun SpinningRefreshIcon(
    spinning: Boolean,
    contentDescription: String?,
    tint: Color,
) {
    if (spinning) {
        val spin = rememberInfiniteTransition(label = "PingSpin")
        val spinDeg by spin.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "PingSpinDeg",
        )
        Icon(
            imageVector = SereneIcons.Refresh,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(SereneTokens.IconInline)
                .graphicsLayer { rotationZ = spinDeg },
        )
    } else {
        Icon(
            imageVector = SereneIcons.Refresh,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(SereneTokens.IconInline),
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
    val bg by animateColorAsState(
        targetValue = if (selected) palette.accentSoft else palette.surfaceRow,
        animationSpec = tween(160),
        label = "SubgroupPillBg",
    )
    Box(
        modifier = Modifier
            .sereneRowSurface(
                shape = SereneShapes.Capsule,
                fillColor = bg,
                borderColor = if (selected) palette.accent.copy(alpha = 0.45f) else palette.rimTop,
                borderWidth = 0.65.dp,
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = SereneTokens.PillPaddingH, vertical = SereneTokens.PillPaddingV),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) palette.accent else palette.textSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
