package com.serenity.vpn.ui.screens

import java.util.Locale

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.serenity.vpn.ui.components.SereneEmptyStateCard
import com.serenity.vpn.ui.components.SereneFadingText
import com.serenity.vpn.ui.components.SereneGlassIconButton
import com.serenity.vpn.ui.components.SereneMorphMenu
import com.serenity.vpn.ui.components.SereneMorphMenuDivider
import com.serenity.vpn.ui.components.SereneMorphMenuItem
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SerenePullToRefreshIndicator
import com.serenity.vpn.ui.components.rememberSerenePullContentOffsetPx
import com.serenity.vpn.ui.components.SubgroupEditorDialog
import com.serenity.vpn.ui.components.SereneGlassPillChip
import com.serenity.vpn.ui.components.SereneGlassTokens
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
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
    liveLatenciesFlow: kotlinx.coroutines.flow.StateFlow<Map<String, Int>>? = null,
    cachedLatenciesFlow: kotlinx.coroutines.flow.StateFlow<Map<String, Int>>? = null,
    pingProgressFlow: kotlinx.coroutines.flow.StateFlow<Pair<Int, Int>?>? = null,
    displaySettings: NodeDisplaySettings = NodeDisplaySettings(),
    coreSelectedNodeId: String? = null,
    isActiveTab: Boolean = true,
    ui: com.serenity.vpn.core.model.UiCustomizationSettings = com.serenity.vpn.core.model.UiCustomizationSettings(),
) {
    val rawLiveLatencies = if (liveLatenciesFlow != null) {
        val collected by liveLatenciesFlow.collectAsState()
        collected
    } else {
        liveLatencies
    }
    val cachedLatencies = if (cachedLatenciesFlow != null) {
        val collected by cachedLatenciesFlow.collectAsState()
        collected
    } else {
        emptyMap()
    }
    val resolvedLiveLatencies = remember(rawLiveLatencies, cachedLatencies) {
        if (cachedLatencies.isEmpty()) {
            rawLiveLatencies
        } else if (rawLiveLatencies.isEmpty()) {
            cachedLatencies
        } else {
            cachedLatencies + rawLiveLatencies
        }
    }
    val resolvedPingProgress = if (pingProgressFlow != null) {
        val collected by pingProgressFlow.collectAsState()
        collected
    } else {
        pingProgress
    }
    val palette = LocalSerenePalette.current
    val haptics = LocalHapticFeedback.current
    val pullToRefreshState = rememberPullToRefreshState()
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

    var showGroupMenu by remember { mutableStateOf(false) }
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
    val compiledRulesById = remember(groups) {
        groups.associate { it.id to CompiledNodeGroupRule(it) }
    }
    val evaluation = remember(activeRule, compiledRulesById, uniqueNodes) {
        activeRule?.let { rule ->
            val compiled = compiledRulesById[rule.id] ?: CompiledNodeGroupRule(rule)
            NodeGroupEngine.evaluate(compiled, uniqueNodes, enableFallback = true)
        }
    }
    val groupNodes = remember(evaluation, uniqueNodes) {
        evaluation?.matched ?: uniqueNodes
    }
    // Freeze row order during latency sweeps so badges update live in place without
    // triggering a placement-spring storm across dozens of rows on every partial emit.
    // Once the sweep completes, the list sorts and glides smoothly in one clean wave.
    var frozenOrderIds by remember { mutableStateOf<List<String>?>(null) }
    val frozenRankMap = remember(frozenOrderIds) {
        frozenOrderIds?.let { order ->
            HashMap<String, Int>(order.size).apply {
                for (i in order.indices) put(order[i], i)
            }
        }
    }
    val trimmedQuery = searchQuery.trim()
    val sortedNodes = remember(
        groupNodes,
        if (isTestingLatency) Unit else resolvedLiveLatencies,
        isTestingLatency,
        manualNodeId,
        trimmedQuery,
        sortMode,
        if (trimmedQuery.isEmpty()) Unit else subTitleById,
        if (isTestingLatency) frozenRankMap else Unit,
    ) {
        val healthy = groupNodes.filter { node ->
            val ms = if (isTestingLatency) (cachedLatencies[node.nodeId] ?: node.latencyMs) else (resolvedLiveLatencies[node.nodeId] ?: node.latencyMs)
            isTestingLatency || ms == null || ms > 0 || node.nodeId == manualNodeId
        }
        val base = if (healthy.isNotEmpty() || groupNodes.isEmpty()) healthy else groupNodes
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
        if (isTestingLatency && frozenRankMap != null) {
            filtered.sortedBy { frozenRankMap[it.nodeId] ?: Int.MAX_VALUE }
        } else {
            when (sortMode) {
                ServerSortMode.PING -> filtered.sortedBy { node ->
                    val ms = resolvedLiveLatencies[node.nodeId] ?: node.latencyMs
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

    val autoBestNode = remember(groupNodes, if (isTestingLatency) Unit else resolvedLiveLatencies, selectionMode, isTestingLatency) {
        if (selectionMode == SelectionMode.AUTO_URLTEST) {
            val fastest = groupNodes
                .mapNotNull { n ->
                    val ms = if (isTestingLatency) (cachedLatencies[n.nodeId] ?: n.latencyMs) else (resolvedLiveLatencies[n.nodeId] ?: n.latencyMs)
                    if (ms != null && ms > 0) n to ms else null
                }
                .minByOrNull { it.second }
                ?.first
            fastest ?: groupNodes.firstOrNull()
        } else {
            null
        }
    }

    val selectedNode = remember(uniqueNodes, groupNodes, selectionMode, manualNodeId, coreSelectedNodeId, autoBestNode) {
        if (selectionMode == SelectionMode.MANUAL && manualNodeId != null) {
            uniqueNodes.firstOrNull { it.nodeId == manualNodeId }
        } else {
            val connected = coreSelectedNodeId?.let { id ->
                groupNodes.firstOrNull { it.nodeId == id }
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
    LaunchedEffect(isActiveTab, groups.isEmpty()) {
        if (!isActiveTab || groups.isEmpty()) {
            showGroupMenu = false
        }
    }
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

    val groupCounts = remember(groups, compiledRulesById, uniqueNodes) {
        groups.associate { group ->
            val compiled = compiledRulesById[group.id] ?: CompiledNodeGroupRule(group)
            group.id to NodeGroupEngine.evaluate(
                compiled,
                uniqueNodes,
                enableFallback = false,
            ).matched.size
        }
    }

    val activeGroupKey = pinnedGroupId ?: "__all__"
    LaunchedEffect(activeGroupKey, groupNodes.size) {
        if (groupNodes.isNotEmpty() &&
            activeGroupKey !in autoPingedGroups &&
            groupNodes.all { (cachedLatencies[it.nodeId] ?: it.latencyMs) == null } &&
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
        val activeGroupLabel = (activeRule?.name ?: stringResource(R.string.net_all)).lowercase(Locale.ROOT)
        val caretRotation by animateFloatAsState(
            targetValue = if (showGroupMenu) 270f else 90f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
            label = "ServersGroupCaret",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SereneTokens.HeaderHeight)
                .padding(horizontal = SereneTokens.ScreenPaddingH + SereneTokens.HeaderTitleInset),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                var groupTriggerBounds by remember { mutableStateOf<Rect?>(null) }
                Row(
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            groupTriggerBounds = coords.boundsInRoot()
                        }
                        .sereneClickable(enabled = groups.isNotEmpty()) {
                            showGroupMenu = !showGroupMenu
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AnimatedContent(
                        targetState = activeGroupLabel,
                        transitionSpec = {
                            (slideInVertically(tween(220, easing = SereneMotion.ButterEase)) { it / 2 } +
                                fadeIn(tween(200, easing = SereneMotion.ButterEase))) togetherWith
                                (slideOutVertically(tween(150, easing = SereneMotion.FluidSheetEase)) { -it / 2 } +
                                    fadeOut(tween(130))) using
                                SizeTransform(clip = false) { _, _ ->
                                    spring(dampingRatio = 0.86f, stiffness = 360f)
                                }
                        },
                        label = "ServersGroupTitleAnim",
                    ) { label ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.headlineSmall,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    if (groups.isNotEmpty()) {
                        Icon(
                            imageVector = SereneIcons.ChevronRight,
                            contentDescription = stringResource(R.string.servers_groups_label),
                            tint = palette.textSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = caretRotation },
                        )
                    }
                }
                if (showGroupMenu) {
                    SereneMorphMenu(
                        onDismiss = { showGroupMenu = false },
                        anchorBoundsInRoot = groupTriggerBounds,
                        width = 216.dp,
                    ) {
                        val allSelected = pinnedGroupId == null
                        SereneMorphMenuItem(
                            label = stringResource(R.string.net_all).lowercase(Locale.ROOT),
                            selected = allSelected,
                            countText = "${uniqueNodes.size}",
                            onClick = { dismissWithMorph { onPinGroup(null) } },
                        )
                        SereneMorphMenuDivider()
                        groups.forEach { group ->
                            val isGroupSelected = pinnedGroupId == group.id
                            val count = groupCounts[group.id] ?: 0
                            SereneMorphMenuItem(
                                label = group.name.lowercase(Locale.ROOT),
                                selected = isGroupSelected,
                                countText = "$count",
                                trailingActionIcon = SereneIcons.Edit,
                                trailingActionDesc = stringResource(R.string.action_edit),
                                onTrailingAction = {
                                    dismissWithMorph {
                                        editingGroup = group
                                        showEditor = true
                                    }
                                },
                                onClick = { dismissWithMorph { onPinGroup(group.id) } },
                            )
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (uniqueNodes.isNotEmpty()) {
                    val hasActiveFilter = searchQuery.isNotBlank() || sortMode != ServerSortMode.PING
                    SereneGlassIconButton(
                        icon = SereneIcons.Filter,
                        contentDescription = stringResource(R.string.servers_filter_desc),
                        iconSize = 18.dp,
                        active = showFilters || hasActiveFilter,
                        onClick = { showFilters = !showFilters },
                    )
                    SereneRefreshProgressButton(
                        isTestingLatency = isTestingLatency,
                        pingProgress = resolvedPingProgress,
                        pullProgress = pullToRefreshState.distanceFraction.coerceIn(0f, 1.35f),
                        contentDescription = stringResource(R.string.action_refresh),
                        onClick = { onPingNodes(groupNodes) },
                    )
                }
                SereneGlassIconButton(
                    icon = SereneIcons.Plus,
                    contentDescription = stringResource(R.string.action_new_subgroup),
                    iconRotationDeg = plusRotation,
                    modifier = Modifier.onGloballyPositioned { coords ->
                        plusButtonBounds = coords.boundsInRoot()
                    },
                    onClick = { editingGroup = null; showEditor = true },
                )
            }
        }

        // Group the segmented control with collapsible panels so each AnimatedVisibility
        // owns its top spacing; this prevents Arrangement.spacedBy from removing a full
        // 12dp slot in one frame after shrinkVertically finishes.
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.padding(horizontal = SereneTokens.ScreenPaddingH)) {
                val modeAutoLabel = stringResource(R.string.mode_auto).lowercase(Locale.ROOT)
                val modeManualLabel = stringResource(R.string.mode_manual).lowercase(Locale.ROOT)
                val modeItems = remember(modeAutoLabel, modeManualLabel) {
                    listOf(
                        SelectionMode.AUTO_URLTEST to modeAutoLabel,
                        SelectionMode.MANUAL to modeManualLabel,
                    )
                }
                SereneLiquidSegmentedControl(
                    items = modeItems,
                    selected = selectionMode,
                    onSelect = onSetSelectionMode,
                    height = SereneTokens.SegmentedHeight,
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
                    groupContent = null,
                )
            }

            val notice = com.serenity.vpn.ui.components.LocalSereneNotice.current
            val fallbackMsg = stringResource(R.string.servers_fallback_notice).lowercase(Locale.ROOT)
            LaunchedEffect(evaluation?.usedFallback, pinnedGroupId) {
                if (evaluation?.usedFallback == true) {
                    notice?.show(fallbackMsg, com.serenity.vpn.ui.components.SereneNoticeKind.WARNING)
                }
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
                SereneEmptyStateCard(
                    icon = SereneIcons.Servers,
                    message = stringResource(R.string.servers_empty),
                    actionLabel = when {
                        searchQuery.isNotBlank() -> stringResource(R.string.servers_search_clear)
                        pinnedGroupId != null -> stringResource(R.string.servers_all_count, uniqueNodes.size)
                        else -> null
                    },
                    onAction = when {
                        searchQuery.isNotBlank() -> ({ searchQuery = "" })
                        pinnedGroupId != null -> ({ onPinGroup(null) })
                        else -> null
                    },
                )
            } else {
                val listPullOffsetPx = rememberSerenePullContentOffsetPx(
                    state = pullToRefreshState,
                    isRefreshing = isTestingLatency,
                )
                PullToRefreshBox(
                    isRefreshing = isTestingLatency,
                    onRefresh = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPingNodes(groupNodes)
                    },
                    state = pullToRefreshState,
                    modifier = Modifier.fillMaxSize(),
                    indicator = {
                        SerenePullToRefreshIndicator(
                            state = pullToRefreshState,
                            isRefreshing = isTestingLatency,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    },
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { translationY = listPullOffsetPx },
                        contentPadding = PaddingValues(
                            start = SereneTokens.ScreenPaddingH,
                            end = SereneTokens.ScreenPaddingH,
                            top = 4.dp,
                            bottom = SereneTokens.BottomBarClearance,
                        ),
                        verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
                    ) {
                        val hasSeparatedHero = ui.highlightActiveServerCard && selectedNodeId != null &&
                            visibleNodes.firstOrNull()?.nodeId == selectedNodeId
                        itemsIndexed(visibleNodes, key = { _, node -> node.nodeId }) { index, node ->
                            val isHeroSelected = hasSeparatedHero && index == 0
                            val rowShape = if (isHeroSelected) {
                                SereneShapes.Outer
                            } else if (hasSeparatedHero) {
                                SereneShapes.expressiveGroupShape((index - 1).coerceAtLeast(0), (visibleNodes.size - 1).coerceAtLeast(1))
                            } else {
                                SereneShapes.expressiveGroupShape(index, visibleNodes.size)
                            }
                            ServerNodeRow(
                                node = node,
                                isSelected = selectedNodeId == node.nodeId,
                                itemShape = rowShape,
                                nodeLatency = resolvedLiveLatencies[node.nodeId] ?: node.latencyMs,
                                displaySettings = displaySettings,
                                isPending = isTestingLatency && node.nodeId !in resolvedLiveLatencies,
                                compactRows = ui.compactServerRows,
                                onSelect = { onSelectNode(node.nodeId) },
                                modifier = Modifier
                                    .then(if (isHeroSelected) Modifier.padding(bottom = SereneTokens.Space8) else Modifier)
                                    .animateItem(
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
                editingGroup = null
            },
            onSave = onSaveGroup,
            onDelete = onDeleteGroup,
        )
    }
}

