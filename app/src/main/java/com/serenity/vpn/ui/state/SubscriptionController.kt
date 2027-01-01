package com.serenity.vpn.ui.state

import android.content.Context
import com.serenity.vpn.R
import com.serenity.vpn.core.model.GroupKind
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.core.parser.SubscriptionParser
import com.serenity.vpn.core.util.AtomicFiles
import com.serenity.vpn.data.SerenitySnapshot
import com.serenity.vpn.data.SerenityStore
import com.serenity.vpn.data.SubscriptionFetcher
import com.serenity.vpn.ui.i18n.localizedFor
import com.serenity.vpn.vpn.VpnLifecycleLog
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Subscription import, refresh, edit, and deletion operations extracted from [SerenityStateHolder]
 * to keep each Kotlin source file well under the 800-line limit.
 */
internal class SubscriptionController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val store: SerenityStore,
    private val lifecycleLog: VpnLifecycleLog,
    private val isBusy: () -> Boolean,
    private val beginBusy: () -> Unit,
    private val endBusy: () -> Unit,
    private val setStatusBanner: (String?) -> Unit,
    private val onNodesUpdated: () -> Unit,
    private val onAllNodesRemoved: () -> Unit,
    private val onRetainNodeIds: (Set<String>) -> Unit = {},
) {
    private fun loc() = context.localizedFor(store.snapshot.value.settings.language)

    private val hwidLock = Any()
    private val inflightImports = ConcurrentHashMap.newKeySet<String>()

    /** Returns a random per-install UUID persisted locally (never reads `Settings.Secure.ANDROID_ID`). */
    private fun getOrCreatePerInstallHwid(): String = synchronized(hwidLock) {
        val file = File(context.filesDir, "device_hwid.txt")
        val existing = runCatching {
            if (file.exists()) file.readText(Charsets.UTF_8).trim() else ""
        }.getOrDefault("")
        if (existing.isNotBlank()) return@synchronized existing
        val generated = UUID.randomUUID().toString()
        AtomicFiles.writeTextSafe(generated, file)
        generated
    }

    fun importSubscription(titleInput: String, urlOrPayload: String) {
        val trimmed = urlOrPayload.trim()
        if (trimmed.isEmpty()) return
        if (!inflightImports.add(trimmed)) return
        scope.launch {
            beginBusy()
            try {
                val subId = "sub_${UUID.randomUUID().toString().take(8)}"
                val isHttp = trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true)
                val (body, headers) = if (isHttp) {
                    val res = SubscriptionFetcher.fetchWithRetry(
                        url = trimmed,
                        onRetry = { attempt, reason -> lifecycleLog.record("sub_fetch_retry", "#$attempt: $reason") },
                    )
                    if (res.isFailure) {
                        val reason = res.exceptionOrNull()?.message ?: loc().getString(R.string.net_other)
                        setStatusBanner(loc().getString(R.string.banner_fetch_error, reason))
                        return@launch
                    }
                    val ok = res.getOrThrow()
                    ok.body to ok.headers
                } else {
                    trimmed to emptyMap()
                }
                val parsed = withContext(Dispatchers.Default) {
                    SubscriptionParser.parse(body, subId, headers)
                }
                if (parsed.nodes.isEmpty()) {
                    setStatusBanner(loc().getString(R.string.banner_no_valid_nodes))
                    return@launch
                }
                val sub = Subscription(
                    id = subId,
                    title = titleInput.trim().ifBlank {
                        parsed.metadata.title ?: loc().getString(R.string.tab_subscriptions)
                    },
                    url = if (isHttp) trimmed else "",
                    nodeCount = parsed.nodes.size,
                    usedBytes = parsed.metadata.usedBytes,
                    totalBytes = parsed.metadata.totalBytes,
                    expireTimestampSec = parsed.metadata.expireTimestampSec,
                    updateIntervalHours = parsed.metadata.updateIntervalHours ?: 12,
                    updatedAtMillis = System.currentTimeMillis(),
                    requestsHwid = parsed.metadata.requestsHwid,
                    sendHwidEnabled = false,
                    hasProviderRouting = parsed.metadata.hasProviderRouting,
                    useProviderRouting = false,
                )
                store.update { snap ->
                    val mergedNodes = NodeOwnershipHelper.mergeNodes(snap.nodes, parsed.nodes)
                    snap.copy(
                        subscriptions = snap.subscriptions + sub,
                        nodes = mergedNodes,
                    )
                }
                setStatusBanner(
                    if (parsed.skipped.isNotEmpty()) {
                        loc().getString(R.string.banner_nodes_added_skipped, parsed.nodes.size, parsed.skipped.size)
                    } else {
                        loc().resources.getQuantityString(
                            R.plurals.banner_nodes_added,
                            parsed.nodes.size,
                            parsed.nodes.size,
                        )
                    },
                )
                onNodesUpdated()
            } finally {
                inflightImports.remove(trimmed)
                endBusy()
            }
        }
    }

    fun refreshSubscription(sub: Subscription) {
        if (sub.url.isBlank() || isBusy()) return
        scope.launch {
            beginBusy()
            try {
                val hwid = if (sub.sendHwidEnabled) {
                    withContext(Dispatchers.IO) { getOrCreatePerInstallHwid() }
                } else {
                    null
                }
                val res = SubscriptionFetcher.fetchWithRetry(
                    url = sub.url,
                    sendHwid = sub.sendHwidEnabled,
                    deviceHwid = hwid,
                    onRetry = { attempt, reason -> lifecycleLog.record("sub_refresh_retry", "${sub.title} #$attempt: $reason") },
                )
                if (res.isFailure) {
                    setStatusBanner(
                        loc().getString(
                            R.string.banner_refresh_error,
                            res.exceptionOrNull()?.message.orEmpty(),
                        ),
                    )
                    return@launch
                }
                val ok = res.getOrThrow()
                val parsed = withContext(Dispatchers.Default) {
                    SubscriptionParser.parse(ok.body, sub.id, ok.headers)
                }
                if (parsed.nodes.isEmpty()) {
                    setStatusBanner(loc().getString(R.string.banner_refresh_empty))
                    return@launch
                }
                var retainedIds: Set<String> = emptySet()
                store.update { snap ->
                    val currentSub = snap.subscriptions.firstOrNull { it.id == sub.id }
                        ?: return@update snap
                    val updatedSub = currentSub.copy(
                        nodeCount = parsed.nodes.size,
                        usedBytes = parsed.metadata.usedBytes ?: currentSub.usedBytes,
                        totalBytes = parsed.metadata.totalBytes ?: currentSub.totalBytes,
                        expireTimestampSec = parsed.metadata.expireTimestampSec ?: currentSub.expireTimestampSec,
                        updatedAtMillis = System.currentTimeMillis(),
                        requestsHwid = parsed.metadata.requestsHwid || currentSub.requestsHwid,
                        hasProviderRouting = parsed.metadata.hasProviderRouting || currentSub.hasProviderRouting,
                    )
                    val retainedNodes = NodeOwnershipHelper.removeOwners(snap.nodes, setOf(sub.id))
                    val mergedNodes = NodeOwnershipHelper.mergeNodes(retainedNodes, parsed.nodes)
                    retainedIds = mergedNodes.mapTo(HashSet(mergedNodes.size)) { it.nodeId }
                    val prunedGroups = snap.groups.map { group ->
                        if (group.kind == GroupKind.DYNAMIC_TOP) {
                            group.copy(dynamicNodeIds = group.dynamicNodeIds.filter { it in retainedIds })
                        } else {
                            group
                        }
                    }
                    val keepManual = snap.manualNodeId != null && mergedNodes.any { it.nodeId == snap.manualNodeId }
                    snap.copy(
                        subscriptions = snap.subscriptions.map { if (it.id == sub.id) updatedSub else it },
                        nodes = mergedNodes,
                        groups = prunedGroups,
                        manualNodeId = if (keepManual) snap.manualNodeId else null,
                        globalSelectionMode = if (keepManual) snap.globalSelectionMode else SelectionMode.AUTO_URLTEST,
                    )
                }
                if (retainedIds.isNotEmpty()) onRetainNodeIds(retainedIds)
                setStatusBanner(loc().getString(R.string.banner_refresh_done, parsed.nodes.size))
                onNodesUpdated()
            } finally {
                endBusy()
            }
        }
    }

    fun refreshAllSubscriptions(snapshot: SerenitySnapshot) {
        val targets = snapshot.subscriptions.filter { it.url.isNotBlank() }
        if (targets.isEmpty() || isBusy()) return
        scope.launch {
            beginBusy()
            var updatedTotal = 0
            var failedCount = 0
            try {
                val results = coroutineScope {
                    targets.map { sub ->
                        async(Dispatchers.IO) {
                            val hwid = if (sub.sendHwidEnabled) getOrCreatePerInstallHwid() else null
                            val res = SubscriptionFetcher.fetchWithRetry(
                                url = sub.url,
                                sendHwid = sub.sendHwidEnabled,
                                deviceHwid = hwid,
                                onRetry = { attempt, reason -> lifecycleLog.record("sub_refresh_retry", "${sub.title} #$attempt: $reason") },
                            )
                            if (res.isFailure) {
                                lifecycleLog.record("sub_refresh_err", "${sub.title}: ${res.exceptionOrNull()?.message.orEmpty()}")
                                return@async null
                            }
                            val ok = res.getOrThrow()
                            val parsed = withContext(Dispatchers.Default) {
                                SubscriptionParser.parse(ok.body, sub.id, ok.headers)
                            }
                            if (parsed.nodes.isEmpty()) return@async null
                            sub to parsed
                        }
                    }.awaitAll()
                }
                val succeeded = results.filterNotNull()
                failedCount = results.size - succeeded.size
                updatedTotal = succeeded.sumOf { it.second.nodes.size }
                if (succeeded.isNotEmpty()) {
                    val nowMs = System.currentTimeMillis()
                    val parsedById = succeeded.associate { (sub, parsed) -> sub.id to parsed }
                    val refreshedIds = parsedById.keys
                    var retainedIds: Set<String> = emptySet()
                    store.update { snap ->
                        val existingIds = snap.subscriptions.mapTo(HashSet(snap.subscriptions.size)) { it.id }
                        val activeRefreshedIds = refreshedIds.intersect(existingIds)
                        if (activeRefreshedIds.isEmpty()) return@update snap
                        val updatedSubs = snap.subscriptions.map { currentSub ->
                            val parsed = parsedById[currentSub.id] ?: return@map currentSub
                            currentSub.copy(
                                nodeCount = parsed.nodes.size,
                                usedBytes = parsed.metadata.usedBytes ?: currentSub.usedBytes,
                                totalBytes = parsed.metadata.totalBytes ?: currentSub.totalBytes,
                                expireTimestampSec = parsed.metadata.expireTimestampSec ?: currentSub.expireTimestampSec,
                                updatedAtMillis = nowMs,
                                requestsHwid = parsed.metadata.requestsHwid || currentSub.requestsHwid,
                                hasProviderRouting = parsed.metadata.hasProviderRouting || currentSub.hasProviderRouting,
                            )
                        }
                        val retainedNodes = NodeOwnershipHelper.removeOwners(snap.nodes, activeRefreshedIds)
                        val incomingNodes = succeeded
                            .filter { (sub, _) -> sub.id in activeRefreshedIds }
                            .flatMap { it.second.nodes }
                        val mergedNodes = NodeOwnershipHelper.mergeNodes(retainedNodes, incomingNodes)
                        retainedIds = mergedNodes.mapTo(HashSet(mergedNodes.size)) { it.nodeId }
                        val prunedGroups = snap.groups.map { group ->
                            if (group.kind == GroupKind.DYNAMIC_TOP) {
                                group.copy(dynamicNodeIds = group.dynamicNodeIds.filter { it in retainedIds })
                            } else {
                                group
                            }
                        }
                        val keepManual = snap.manualNodeId != null && mergedNodes.any { it.nodeId == snap.manualNodeId }
                        snap.copy(
                            subscriptions = updatedSubs,
                            nodes = mergedNodes,
                            groups = prunedGroups,
                            manualNodeId = if (keepManual) snap.manualNodeId else null,
                            globalSelectionMode = if (keepManual) snap.globalSelectionMode else SelectionMode.AUTO_URLTEST,
                        )
                    }
                    if (retainedIds.isNotEmpty()) onRetainNodeIds(retainedIds)
                }
                setStatusBanner(
                    when {
                        succeeded.isEmpty() && failedCount > 0 ->
                            loc().getString(R.string.banner_refresh_error, "$failedCount")
                        failedCount > 0 ->
                            "${loc().getString(R.string.banner_refresh_done, updatedTotal)} · ${loc().getString(R.string.banner_refresh_error, "$failedCount")}"
                        else ->
                            loc().getString(R.string.banner_refresh_done, updatedTotal)
                    },
                )
                lifecycleLog.record("sub_refresh_all", "nodes=$updatedTotal failed=$failedCount")
                if (updatedTotal > 0) onNodesUpdated()
            } finally {
                endBusy()
            }
        }
    }

    fun deleteSubscription(subId: String) {
        scope.launch {
            var emptyAfterDelete = false
            var remainingIds: Set<String> = emptySet()
            store.update { snap ->
                val remainingNodes = NodeOwnershipHelper.removeOwners(snap.nodes, setOf(subId))
                emptyAfterDelete = remainingNodes.isEmpty()
                remainingIds = remainingNodes.mapTo(HashSet(remainingNodes.size)) { it.nodeId }
                val prunedGroups = snap.groups.map { group ->
                    if (group.kind == GroupKind.DYNAMIC_TOP) {
                        group.copy(dynamicNodeIds = group.dynamicNodeIds.filter { it in remainingIds })
                    } else {
                        group
                    }
                }
                val keepManual = snap.manualNodeId != null && remainingNodes.any { it.nodeId == snap.manualNodeId }
                snap.copy(
                    subscriptions = snap.subscriptions.filterNot { it.id == subId },
                    nodes = remainingNodes,
                    groups = prunedGroups,
                    manualNodeId = if (keepManual) snap.manualNodeId else null,
                    globalSelectionMode = if (keepManual) snap.globalSelectionMode else SelectionMode.AUTO_URLTEST,
                )
            }
            onRetainNodeIds(remainingIds)
            if (emptyAfterDelete) {
                onAllNodesRemoved()
                store.clearActiveConfig()
            }
        }
    }
}
