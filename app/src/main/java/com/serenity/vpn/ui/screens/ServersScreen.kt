package com.serenity.vpn.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeDisplaySettings
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.CountryDictionary
import com.serenity.vpn.core.subgroup.NodeDisplayFormatter
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.CountryFlagBadge
import com.serenity.vpn.ui.components.SereneFadingText
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SmoothRollingText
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
    onPingNodes: (List<Node>) -> Unit,
    modifier: Modifier = Modifier,
    liveLatencies: Map<String, Int> = emptyMap(),
    pingProgress: Pair<Int, Int>? = null,
    displaySettings: NodeDisplaySettings = NodeDisplaySettings(),
) {
    val palette = LocalSerenePalette.current
    val haptics = LocalHapticFeedback.current
    var showEditor by remember { mutableStateOf(false) }
    var editorClosing by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<NodeGroupRule?>(null) }
    var plusButtonBounds by remember { mutableStateOf<Rect?>(null) }
    val groupPillBounds = remember { androidx.compose.runtime.mutableStateMapOf<String, Rect>() }
    var autoPingedGroups by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val listState = rememberLazyListState()

    var wasTestingLatency by remember { mutableStateOf(false) }
    var scrollTopPendingAfterTest by remember { mutableStateOf(false) }
    LaunchedEffect(isTestingLatency) {
        if (!isTestingLatency && wasTestingLatency) {
            scrollTopPendingAfterTest = true
        }
        wasTestingLatency = isTestingLatency
    }

    val nodeIdSignature = remember(nodes) {
        nodes.asSequence().map { it.nodeId }.sorted().joinToString("|").hashCode()
    }
    var previousNodeSignature by remember { androidx.compose.runtime.mutableIntStateOf(nodeIdSignature) }
    LaunchedEffect(nodeIdSignature) {
        if (nodeIdSignature != previousNodeSignature) {
            autoPingedGroups = emptySet()
            previousNodeSignature = nodeIdSignature
        }
    }

    val plusRotation by animateFloatAsState(
        targetValue = if (showEditor && !editorClosing && editingGroup == null) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "ServersPlusRotation",
    )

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
    val visibleNodes = remember(groupNodes, liveLatencies, isTestingLatency, manualNodeId) {
        val healthy = groupNodes.filter { node ->
            val ms = liveLatencies[node.nodeId] ?: node.latencyMs
            isTestingLatency || ms == null || ms > 0 || node.nodeId == manualNodeId
        }
        val source = if (healthy.isNotEmpty() || groupNodes.isEmpty()) healthy else groupNodes
        source.sortedBy { node ->
            val ms = liveLatencies[node.nodeId] ?: node.latencyMs
            if (ms != null && ms > 0) ms else Int.MAX_VALUE
        }
    }

    val topVisibleNodeId = visibleNodes.firstOrNull()?.nodeId
    LaunchedEffect(isTestingLatency, topVisibleNodeId, visibleNodes.size) {
        if (!isTestingLatency && scrollTopPendingAfterTest && visibleNodes.isNotEmpty()) {
            // Re-anchor to index 0 after Compose applies the post-test sort order
            // (with stable keys, LazyColumn otherwise stays glued to the old top item).
            listState.scrollToItem(0)
            scrollTopPendingAfterTest = false
        }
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

    val activeGroupKey = pinnedGroupId ?: "__all__"
    LaunchedEffect(activeGroupKey, groupNodes.size) {
        if (groupNodes.isNotEmpty() &&
            activeGroupKey !in autoPingedGroups &&
            groupNodes.all { it.latencyMs == null } &&
            !isTestingLatency
        ) {
            autoPingedGroups = autoPingedGroups + activeGroupKey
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

    // Soft tactile pulse on the active hero banner whenever the selected node switches
    val heroPulse = remember { Animatable(1f) }
    LaunchedEffect(selectedNodeId) {
        if (selectedNodeId != null) {
            heroPulse.snapTo(0.992f)
            heroPulse.animateTo(
                targetValue = 1f,
                animationSpec = SereneMotion.PanelSpring,
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(vertical = SereneTokens.ScreenPaddingTop),
        verticalArrangement = Arrangement.spacedBy(SereneTokens.ItemGap),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SereneTokens.HeaderHeight)
                .padding(horizontal = SereneTokens.ScreenPaddingH + SereneTokens.HeaderTitleInset),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SereneFadingText(
                text = stringResource(R.string.tab_servers).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
                maxLines = 1,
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
                            .semantics(mergeDescendants = true) { role = Role.Button }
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
                        .semantics(mergeDescendants = true) { role = Role.Button }
                        .onGloballyPositioned { coords ->
                            plusButtonBounds = coords.boundsInRoot()
                        }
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
                        modifier = Modifier
                            .size(SereneTokens.IconRow)
                            .graphicsLayer { rotationZ = plusRotation },
                    )
                }
            }
        }

        Box(modifier = Modifier.padding(horizontal = SereneTokens.ScreenPaddingH)) {
            SereneLiquidSegmentedControl(
                items = listOf(
                    SelectionMode.AUTO_URLTEST to stringResource(R.string.mode_auto).lowercase(),
                    SelectionMode.MANUAL to stringResource(R.string.mode_manual).lowercase(),
                ),
                selected = selectionMode,
                onSelect = onSetSelectionMode,
                height = SereneTokens.SegmentedHeight,
            )
        }

        AnimatedVisibility(
            visible = selectedNode != null,
            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(200)),
            exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
        ) {
            if (selectedNode != null) {
                val activeMs = liveLatencies[selectedNode.nodeId] ?: selectedNode.latencyMs
                val activeBadgeColor = latencyColor(activeMs, palette)
                val activeIso = remember(selectedNode.countryCode, selectedNode.name) {
                    selectedNode.countryCode?.uppercase()?.takeIf { it.isNotBlank() }
                        ?: CountryDictionary.detectCountryCode(selectedNode.name)
                }
                val progressTarget = if (pingProgress != null && pingProgress.second > 0) {
                    (pingProgress.first.toFloat() / pingProgress.second.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val animPingProgress by animateFloatAsState(
                    targetValue = progressTarget,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 240f),
                    label = "PingProgressBar",
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SereneTokens.ScreenPaddingH)
                        .graphicsLayer {
                            scaleX = heroPulse.value
                            scaleY = heroPulse.value
                        }
                        .animateContentSize(animationSpec = SereneMotion.ResizeSpring)
                        .sereneRowSurface(
                            shape = SereneShapes.Outer,
                            fillColor = palette.accentSoft,
                            borderColor = palette.accent.copy(alpha = 0.42f),
                            borderWidth = 0.75.dp,
                        )
                        .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.Space12),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AnimatedContent(
                            targetState = activeIso,
                            transitionSpec = {
                                (fadeIn(tween(220, easing = SereneMotion.ButterEase)) +
                                    scaleIn(
                                        spring(dampingRatio = 0.72f, stiffness = 440f),
                                        initialScale = 0.72f,
                                    )) togetherWith
                                    (fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.80f)) using
                                    SizeTransform(clip = false)
                            },
                            label = "HeroFlagAnim",
                        ) { code ->
                            CountryFlagBadge(
                                countryCode = code,
                                height = 18.dp,
                                cornerRadius = 4.dp,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            val heroDisplay = remember(
                                selectedNode.nodeId,
                                selectedNode.name,
                                selectedNode.protocol,
                                selectedNode.countryCode,
                                displaySettings,
                            ) {
                                NodeDisplayFormatter.format(selectedNode, displaySettings)
                            }
                            SmoothRollingText(
                                text = heroDisplay.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accent,
                                coalesceMs = if (selectionMode == SelectionMode.AUTO_URLTEST) 140L else 0L,
                            )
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
                            SmoothRollingText(
                                text = meta,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                                coalesceMs = 60L,
                            )
                        }
                        LatencyBadge(latencyMs = activeMs, color = activeBadgeColor, useOdometer = true)
                    }

                    AnimatedVisibility(
                        visible = isTestingLatency && pingProgress != null,
                        enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180)),
                        exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(SereneShapes.Capsule)
                                .background(palette.accent.copy(alpha = 0.16f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animPingProgress.coerceAtLeast(0.04f))
                                    .fillMaxHeight()
                                    .background(palette.accent, SereneShapes.Capsule),
                            )
                        }
                    }
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = SereneTokens.ScreenPaddingH, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
        ) {
            item(key = "__all__") {
                SubgroupPill(
                    label = stringResource(R.string.servers_all_count, uniqueNodes.size).lowercase(),
                    selected = pinnedGroupId == null,
                    onClick = { onPinGroup(null) },
                    onLongClick = {},
                )
            }
            items(groups, key = { it.id }) { group ->
                val count = groupCounts[group.id] ?: 0
                SubgroupPill(
                    label = "${group.name.lowercase()} ($count)",
                    selected = pinnedGroupId == group.id,
                    onClick = { onPinGroup(group.id) },
                    onLongClick = { editingGroup = group; showEditor = true },
                    modifier = Modifier.onGloballyPositioned { coords ->
                        groupPillBounds[group.id] = coords.boundsInRoot()
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = evaluation?.usedFallback == true,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.96f),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.96f),
        ) {
            SereneFadingText(
                text = stringResource(R.string.servers_fallback_notice).lowercase(),
                style = MaterialTheme.typography.labelMedium,
                color = palette.warning,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = SereneTokens.HeaderTitleInset),
            )
        }

        AnimatedContent(
            targetState = visibleNodes.isEmpty(),
            transitionSpec = {
                (fadeIn(tween(220, easing = SereneMotion.ButterEase)) +
                    scaleIn(spring(dampingRatio = 0.85f, stiffness = 360f), initialScale = 0.97f)) togetherWith
                    (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.98f))
            },
            modifier = Modifier.weight(1f),
            label = "ServersListOrEmpty",
        ) { isEmpty ->
            if (isEmpty) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SereneTokens.ScreenPaddingH)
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
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = SereneTokens.ScreenPaddingH,
                        end = SereneTokens.ScreenPaddingH,
                        top = 4.dp,
                        bottom = SereneTokens.BottomBarClearance,
                    ),
                    verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
                ) {
                    itemsIndexed(visibleNodes, key = { _, node -> node.nodeId }) { index, node ->
                        val isSelected = selectedNodeId == node.nodeId
                        val itemShape = SereneShapes.expressiveGroupShape(index, visibleNodes.size)
                        val nodeLatency = liveLatencies[node.nodeId] ?: node.latencyMs
                        val badgeColor = latencyColor(nodeLatency, palette)
                        val nodeIso = remember(node.countryCode, node.name) {
                            node.countryCode?.uppercase()?.takeIf { it.isNotBlank() }
                                ?: CountryDictionary.detectCountryCode(node.name)
                        }
                        val rowInteraction = remember { MutableInteractionSource() }
                        val flagScale by animateFloatAsState(
                            targetValue = if (isSelected) 1.02f else 1f,
                            animationSpec = spring(dampingRatio = 0.62f, stiffness = 440f),
                            label = "ServerFlagScale_${node.nodeId}",
                        )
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
                        val titleColor by animateColorAsState(
                            targetValue = if (isSelected) palette.accent else palette.textPrimary,
                            animationSpec = SereneMotion.ColorTween,
                            label = "ServerTitleColor_${node.nodeId}",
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
                                .sereneTactileCapsule(
                                    shape = itemShape,
                                    pressScale = 1.015f,
                                    maxDragDp = 3f,
                                    glowColor = if (isSelected) palette.accent else palette.glow,
                                    glowAlpha = 0.12f,
                                )
                                .sereneRowSurface(
                                    shape = itemShape,
                                    fillColor = rowBg,
                                    borderColor = rowBorder,
                                    borderWidth = 0.8.dp,
                                )
                                .clickable(
                                    interactionSource = rowInteraction,
                                    indication = null,
                                    onClick = {
                                        if (!isSelected) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        onSelectNode(node.nodeId)
                                    },
                                )
                                .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.RowPaddingV),
                            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CountryFlagBadge(
                                countryCode = nodeIso,
                                height = 17.dp,
                                cornerRadius = 4.dp,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = flagScale
                                    scaleY = flagScale
                                },
                            )
                            val rowDisplay = remember(node.nodeId, node.name, node.protocol, node.countryCode, displaySettings) {
                                NodeDisplayFormatter.format(node, displaySettings)
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                SereneFadingText(
                                    text = rowDisplay.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = titleColor,
                                    maxLines = 1,
                                )
                                if (rowDisplay.subtitle.isNotEmpty()) {
                                    SereneFadingText(
                                        text = rowDisplay.subtitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = palette.textSecondary,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                            ) {
                                LatencyBadge(latencyMs = nodeLatency, color = badgeColor)
                                AnimatedVisibility(
                                    visible = isSelected,
                                    enter = scaleIn(spring(dampingRatio = 0.68f, stiffness = 460f)) + fadeIn(tween(160)),
                                    exit = scaleOut(SereneMotion.ExitPopScaleTween, targetScale = 0.68f) + fadeOut(SereneMotion.ExitPopFadeTween),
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
    }

    if (showEditor) {
        SubgroupEditorDialog(
            initial = editingGroup,
            allNodes = uniqueNodes,
            subscriptions = subscriptions,
            anchorBoundsInRoot = if (editingGroup == null) {
                plusButtonBounds
            } else {
                groupPillBounds[editingGroup?.id]
            },
            onDismissStart = { editorClosing = true },
            onDismiss = {
                editorClosing = false
                showEditor = false
            },
            onSave = onSaveGroup,
            onDelete = onDeleteGroup,
        )
    }
}

