package com.serenity.vpn.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import com.serenity.vpn.data.NodeLatencyTester
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.SereneMotion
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
    liveLatencies: Map<String, Int> = emptyMap(),
    pingProgress: Pair<Int, Int>? = null,
    onSetSelectionMode: (SelectionMode) -> Unit,
    onSelectNode: (String) -> Unit,
    onPinGroup: (String?) -> Unit,
    onSaveGroup: (NodeGroupRule) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onPingNodes: (List<Node>) -> Unit,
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
    val groupNodes = evaluation?.matched ?: uniqueNodes
    val visibleNodes = remember(groupNodes, liveLatencies) {
        groupNodes
            .map { node -> node to (liveLatencies[node.nodeId] ?: node.latencyMs) }
            .filter { (_, ms) -> ms == null || ms > 0 }
            .sortedBy { (_, ms) -> if (ms != null && ms > 0) ms else Int.MAX_VALUE }
            .map { (node, _) -> node }
    }

    val groupCounts = remember(groups, uniqueNodes) {
        groups.associate { group ->
            group.id to NodeGroupEngine.evaluate(
                CompiledNodeGroupRule(group),
                uniqueNodes,
                enableFallback = false,
            ).matched.size
        }
    }

    // Automatically measure latency once for the currently active group when unmeasured
    LaunchedEffect(pinnedGroupId, groupNodes.size) {
        if (groupNodes.isNotEmpty() &&
            autoPingedNodeCount != groupNodes.size &&
            groupNodes.all { it.latencyMs == null } &&
            !isTestingLatency
        ) {
            autoPingedNodeCount = groupNodes.size
            onPingNodes(groupNodes)
        }
    }

    val autoBestNode = remember(visibleNodes, liveLatencies, selectionMode) {
        if (selectionMode == SelectionMode.AUTO_URLTEST) {
            val fastest = visibleNodes
                .mapNotNull { n ->
                    val ms = liveLatencies[n.nodeId] ?: n.latencyMs
                    if (ms != null && ms > 0) n to ms else null
                }
                .minByOrNull { it.second }
                ?.first
            fastest ?: visibleNodes.firstOrNull()
        } else {
            null
        }
    }

    val selectedNode = remember(uniqueNodes, visibleNodes, selectionMode, manualNodeId, autoBestNode) {
        if (selectionMode == SelectionMode.MANUAL && manualNodeId != null) {
            uniqueNodes.firstOrNull { it.nodeId == manualNodeId }
        } else {
            autoBestNode
        }
    }
    val selectedNodeId = selectedNode?.nodeId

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
                            ) { onPingNodes(groupNodes) },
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

        if (selectedNode != null) {
            val activeMs = liveLatencies[selectedNode.nodeId] ?: selectedNode.latencyMs
            val activeBadgeColor = latencyColor(activeMs, palette)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = SereneMotion.ResizeSpring)
                    .sereneRowSurface(
                        shape = SereneShapes.Inner,
                        fillColor = palette.accentSoft,
                        borderColor = palette.accent.copy(alpha = 0.42f),
                        borderWidth = 0.75.dp,
                    )
                    .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.Space12),
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = SereneIcons.Check,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(SereneTokens.IconInline),
                )
                Column(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = selectedNode.name.lowercase(),
                        transitionSpec = {
                            (fadeIn(tween(200, easing = SereneMotion.ButterEase)) +
                                slideInVertically(tween(200, easing = SereneMotion.ButterEase)) { it / 3 }) togetherWith
                                (fadeOut(tween(120)) + slideOutVertically(tween(120)) { -it / 3 })
                        },
                        label = "SelectedNodeNameAnim",
                    ) { name ->
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val meta = buildString {
                        append(stringResource(R.string.servers_active_label).lowercase())
                        append(" · ")
                        append(
                            stringResource(
                                if (selectionMode == SelectionMode.MANUAL) R.string.mode_manual else R.string.mode_auto,
                            ).lowercase(),
                        )
                        if (pingProgress != null && isTestingLatency) {
                            append(" · ")
                            append(
                                stringResource(
                                    R.string.servers_ping_progress,
                                    pingProgress.first,
                                    pingProgress.second,
                                ).lowercase(),
                            )
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                LatencyBadge(latencyMs = activeMs, color = activeBadgeColor)
            }
        }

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

        AnimatedVisibility(
            visible = evaluation?.usedFallback == true,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.96f),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.96f),
        ) {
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
                itemsIndexed(visibleNodes, key = { _, node -> node.nodeId }) { index, node ->
                    val isSelected = selectedNodeId == node.nodeId
                    val itemShape = SereneShapes.expressiveGroupShape(index, visibleNodes.size)
                    val nodeLatency = liveLatencies[node.nodeId] ?: node.latencyMs
                    val badgeColor = latencyColor(nodeLatency, palette)
                    val rowBg by animateColorAsState(
                        targetValue = if (isSelected) palette.accentSoft else palette.surfaceRow,
                        animationSpec = SereneMotion.ColorTween,
                        label = "ServerRowBg_${node.nodeId}",
                    )
                    val rowBorder by animateColorAsState(
                        targetValue = if (isSelected) palette.accent.copy(alpha = 0.48f) else Color.Transparent,
                        animationSpec = SereneMotion.ColorTween,
                        label = "ServerRowBorder_${node.nodeId}",
                    )

                    Row(
                        modifier = Modifier
                            .animateItem(
                                fadeInSpec = tween(220, easing = SereneMotion.ButterEase),
                                placementSpec = SereneMotion.PlacementSpring,
                                fadeOutSpec = tween(150),
                            )
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
                            .sereneRowSurface(
                                shape = itemShape,
                                fillColor = rowBg,
                                borderColor = rowBorder,
                                borderWidth = 0.8.dp,
                            )
                            .clickable(onClick = { onSelectNode(node.nodeId) })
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
                            LatencyBadge(latencyMs = nodeLatency, color = badgeColor)
                            AnimatedVisibility(
                                visible = isSelected,
                                enter = scaleIn(spring(dampingRatio = 0.7f, stiffness = 460f)) + fadeIn(tween(160)),
                                exit = scaleOut(tween(120)) + fadeOut(tween(120)),
                            ) {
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

private fun latencyColor(ms: Int?, palette: com.serenity.vpn.theme.SerenePalette): Color = when {
    ms == null -> palette.textSecondary
    ms == NodeLatencyTester.TIMEOUT_MS || ms <= 0 -> palette.danger
    ms < 130 -> palette.connected
    ms < 280 -> palette.warning
    else -> palette.danger
}

@Composable
private fun LatencyBadge(
    latencyMs: Int?,
    color: Color,
) {
    if (latencyMs == null) return
    val text = if (latencyMs == NodeLatencyTester.TIMEOUT_MS || latencyMs <= 0) {
        stringResource(R.string.servers_ms_timeout).lowercase()
    } else {
        stringResource(R.string.servers_ms, latencyMs).lowercase()
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), SereneShapes.Capsule)
            .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.BadgePaddingV),
    )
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
        animationSpec = SereneMotion.ColorTween,
        label = "SubgroupPillBg",
    )
    Box(
        modifier = Modifier
            .sereneTactileCapsule(
                shape = SereneShapes.Capsule,
                pressScale = 1.055f,
                maxDragDp = 4f,
                glowColor = palette.accent,
                glowAlpha = 0.16f,
            )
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
