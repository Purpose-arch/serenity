package com.serenity.vpn.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeDisplaySettings
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.SereneFadingText
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SubgroupEditorDialog
import com.serenity.vpn.ui.components.SereneGlassPillChip
import com.serenity.vpn.ui.components.SereneGlassTokens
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
    coreSelectedNodeId: String? = null,
    isActiveTab: Boolean = true,
) {
    val palette = LocalSerenePalette.current
    var showEditor by remember { mutableStateOf(false) }
    var editorClosing by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<NodeGroupRule?>(null) }
    var plusButtonBounds by remember { mutableStateOf<Rect?>(null) }
    val groupPillBounds = remember { androidx.compose.runtime.mutableStateMapOf<String, Rect>() }
    LaunchedEffect(groups) {
        val validIds = groups.mapTo(HashSet(groups.size)) { it.id }
        groupPillBounds.keys.retainAll(validIds)
    }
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
        var xorAcc = 0
        var sumAcc = 0
        for (node in nodes) {
            val h = node.nodeId.hashCode()
            xorAcc = xorAcc xor h
            sumAcc += h
        }
        (nodes.size * 31 + xorAcc) * 31 + sumAcc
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

    var showFilters by rememberSaveable { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by rememberSaveable { mutableStateOf(ServerSortMode.PING) }

    val uniqueNodes = remember(nodes) { nodes.distinctBy { it.nodeId } }
    val subTitleById = remember(subscriptions) {
        subscriptions.associate { it.id to it.title }
    }

    val activeRule = remember(groups, pinnedGroupId) {
        groups.firstOrNull { it.id == pinnedGroupId }
    }
    val evaluation = remember(activeRule, uniqueNodes) {
        activeRule?.let {
            NodeGroupEngine.evaluate(CompiledNodeGroupRule(it), uniqueNodes, enableFallback = true)
        }
    }
    val groupNodes = evaluation?.matched ?: uniqueNodes
    // Freeze row order during latency sweeps so badges update live in place without
    // triggering a placement-spring storm across dozens of rows on every partial emit.
    // Once the sweep completes, the list sorts and glides smoothly in one clean wave.
    var frozenOrderIds by remember { mutableStateOf<List<String>?>(null) }
    val sortedNodes = remember(
        groupNodes,
        if (isTestingLatency) Unit else liveLatencies,
        isTestingLatency,
        manualNodeId,
        searchQuery,
        sortMode,
        subTitleById,
        frozenOrderIds,
    ) {
        val healthy = groupNodes.filter { node ->
            val ms = if (isTestingLatency) node.latencyMs else (liveLatencies[node.nodeId] ?: node.latencyMs)
            isTestingLatency || ms == null || ms > 0 || node.nodeId == manualNodeId
        }
        val base = if (healthy.isNotEmpty() || groupNodes.isEmpty()) healthy else groupNodes
        val trimmedQuery = searchQuery.trim()
        val filtered = if (trimmedQuery.isEmpty()) {
            base
        } else {
            base.filter { node ->
                node.name.contains(trimmedQuery, ignoreCase = true) ||
                    node.protocol.name.contains(trimmedQuery, ignoreCase = true) ||
                    (node.countryCode?.contains(trimmedQuery, ignoreCase = true) == true) ||
                    (subTitleById[node.subscriptionId]?.contains(trimmedQuery, ignoreCase = true) == true)
            }
        }
        val order = frozenOrderIds
        if (isTestingLatency && order != null) {
            val rank = order.withIndex().associate { (idx, id) -> id to idx }
            filtered.sortedBy { rank[it.nodeId] ?: Int.MAX_VALUE }
        } else {
            when (sortMode) {
                ServerSortMode.PING -> filtered.sortedBy { node ->
                    val ms = liveLatencies[node.nodeId] ?: node.latencyMs
                    if (ms != null && ms > 0) ms else Int.MAX_VALUE
                }
                ServerSortMode.COUNTRY -> filtered.sortedWith(
                    compareBy<Node, String>(String.CASE_INSENSITIVE_ORDER) { it.countryCode ?: "zz" }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                )
                ServerSortMode.PROTOCOL -> filtered.sortedWith(
                    compareBy<Node, String>(String.CASE_INSENSITIVE_ORDER) { it.protocol.name }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
                )
                ServerSortMode.ORDER -> filtered
            }
        }
    }

    LaunchedEffect(isTestingLatency) {
        frozenOrderIds = if (isTestingLatency) {
            sortedNodes.map { it.nodeId }
        } else {
            null
        }
    }

    val autoBestNode = remember(sortedNodes, if (isTestingLatency) Unit else liveLatencies, selectionMode, isTestingLatency) {
        if (selectionMode == SelectionMode.AUTO_URLTEST) {
            val fastest = sortedNodes
                .mapNotNull { n ->
                    val ms = if (isTestingLatency) n.latencyMs else (liveLatencies[n.nodeId] ?: n.latencyMs)
                    if (ms != null && ms > 0) n to ms else null
                }
                .minByOrNull { it.second }
                ?.first
            fastest ?: sortedNodes.firstOrNull()
        } else {
            null
        }
    }

    val selectedNode = remember(uniqueNodes, selectionMode, manualNodeId, coreSelectedNodeId, autoBestNode) {
        if (selectionMode == SelectionMode.MANUAL && manualNodeId != null) {
            uniqueNodes.firstOrNull { it.nodeId == manualNodeId }
        } else {
            val connected = coreSelectedNodeId?.let { id ->
                uniqueNodes.firstOrNull { it.nodeId == id }
            }
            connected ?: autoBestNode
        }
    }
    val selectedNodeId = selectedNode?.nodeId

    // Always keep the selected server at index 0 inside the list itself (never separate)
    // so animateItem glides it smoothly to the top whenever selection or ping order changes.
    val visibleNodes = remember(sortedNodes, selectedNodeId) {
        if (selectedNodeId != null) {
            val idx = sortedNodes.indexOfFirst { it.nodeId == selectedNodeId }
            if (idx > 0) {
                buildList(sortedNodes.size) {
                    add(sortedNodes[idx])
                    for (i in sortedNodes.indices) {
                        if (i != idx) add(sortedNodes[i])
                    }
                }
            } else {
                sortedNodes
            }
        } else {
            sortedNodes
        }
    }

    // Always return to the top when entering the Servers tab without fighting the
    // horizontal carousel spring: jump silently if far down, glide smoothly if nearby.
    LaunchedEffect(isActiveTab) {
        if (isActiveTab && visibleNodes.isNotEmpty()) {
            val idx = listState.firstVisibleItemIndex
            val off = listState.firstVisibleItemScrollOffset
            if (idx > 8) {
                listState.scrollToItem(0)
            } else if (idx > 0 || off > 0) {
                kotlinx.coroutines.delay(160L)
                listState.animateScrollToItem(0)
            }
        }
    }

    // Glide to the top after selecting a server manually so the pinned row stays in view
    LaunchedEffect(selectedNodeId, selectionMode) {
        if (isActiveTab && selectionMode == SelectionMode.MANUAL && selectedNodeId != null &&
            visibleNodes.isNotEmpty() &&
            (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
        ) {
            listState.animateScrollToItem(0)
        }
    }

    val topVisibleNodeId = visibleNodes.firstOrNull()?.nodeId
    LaunchedEffect(isTestingLatency, topVisibleNodeId, visibleNodes.size) {
        if (!isTestingLatency && scrollTopPendingAfterTest && visibleNodes.isNotEmpty()) {
            listState.animateScrollToItem(0)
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
                    val hasActiveFilter = searchQuery.isNotBlank() || sortMode != ServerSortMode.PING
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
                                fillColor = if (showFilters || hasActiveFilter) palette.accentSoft else palette.surfaceGlass,
                                rimTop = if (showFilters || hasActiveFilter) palette.accent.copy(alpha = 0.55f) else palette.rimTop,
                                rimBottom = palette.rimBottom,
                                specularTopAlpha = SereneGlassTokens.SPECULAR_TOP_BUTTON,
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { showFilters = !showFilters },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = SereneIcons.Filter,
                            contentDescription = stringResource(R.string.servers_filter_desc),
                            tint = if (showFilters || hasActiveFilter) palette.accent else palette.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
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
                                specularTopAlpha = SereneGlassTokens.SPECULAR_TOP_BUTTON,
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
                            specularTopAlpha = SereneGlassTokens.SPECULAR_TOP_BUTTON,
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

        // Group the segmented control with collapsible panels so each AnimatedVisibility
        // owns its top spacing; this prevents Arrangement.spacedBy from removing a full
        // 12dp slot in one frame after shrinkVertically finishes.
        Column(modifier = Modifier.fillMaxWidth()) {
            val pillProgressFraction = if (isTestingLatency && pingProgress != null && pingProgress.second > 0) {
                (pingProgress.first.toFloat() / pingProgress.second.toFloat()).coerceIn(0f, 1f)
            } else {
                null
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
                    progressFraction = pillProgressFraction,
                    progressColor = palette.accent,
                )
            }

            AnimatedVisibility(
                visible = showFilters && uniqueNodes.isNotEmpty(),
                enter = expandVertically(
                    animationSpec = SereneMotion.ResizeSpring,
                ) + fadeIn(tween(240, easing = SereneMotion.ButterEase)),
                exit = shrinkVertically(
                    animationSpec = SereneMotion.CollapseVerticalTween,
                ) + fadeOut(SereneMotion.ExitFadeTween),
            ) {
                ServersFilterDrawer(
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    selectedSort = sortMode,
                    onSelectSort = { sortMode = it },
                    modifier = Modifier.padding(top = SereneTokens.ItemGap),
                    groupContent = {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = SereneTokens.CardPadding),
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
                    },
                )
            }

            AnimatedVisibility(
                visible = evaluation?.usedFallback == true,
                enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(180)),
                exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
            ) {
                SereneFadingText(
                    text = stringResource(R.string.servers_fallback_notice).lowercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.warning,
                    maxLines = 1,
                    modifier = Modifier.padding(
                        top = SereneTokens.ItemGap,
                        start = SereneTokens.ScreenPaddingH + SereneTokens.HeaderTitleInset,
                        end = SereneTokens.ScreenPaddingH + SereneTokens.HeaderTitleInset,
                    ),
                )
            }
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SereneTokens.ScreenPaddingH)
                        .sereneRowSurface(
                            shape = SereneShapes.Outer,
                            fillColor = palette.surfaceRow,
                            borderColor = palette.rimTop,
                        )
                        .padding(SereneTokens.Space24),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                ) {
                    Icon(
                        imageVector = SereneIcons.Servers,
                        contentDescription = null,
                        tint = palette.textSecondary,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(R.string.servers_empty).lowercase(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.textSecondary,
                    )
                    if (searchQuery.isNotBlank()) {
                        SereneGlassPillChip(
                            label = stringResource(R.string.servers_search_clear).lowercase(),
                            selected = false,
                            onClick = { searchQuery = "" },
                        )
                    } else if (pinnedGroupId != null) {
                        SereneGlassPillChip(
                            label = stringResource(R.string.servers_all_count, uniqueNodes.size).lowercase(),
                            selected = false,
                            onClick = { onPinGroup(null) },
                        )
                    }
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
                        ServerNodeRow(
                            node = node,
                            isSelected = selectedNodeId == node.nodeId,
                            itemShape = SereneShapes.expressiveGroupShape(index, visibleNodes.size),
                            nodeLatency = liveLatencies[node.nodeId] ?: node.latencyMs,
                            displaySettings = displaySettings,
                            onSelect = { onSelectNode(node.nodeId) },
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(220, easing = SereneMotion.ButterEase),
                                placementSpec = SereneMotion.PlacementSpring,
                                fadeOutSpec = tween(150),
                            ),
                        )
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
            allGroups = groups,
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

