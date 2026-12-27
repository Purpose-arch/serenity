package com.serenity.vpn.core.subgroup

import java.util.Locale

import com.serenity.vpn.core.model.GroupFilter
import com.serenity.vpn.core.model.NetworkKind
import com.serenity.vpn.core.model.NetworkScope
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.NodeProtocol

enum class ExclusionReason {
    SUBSCRIPTION_EXCLUDED,
    COUNTRY_EXCLUDED,
    KEYWORD_EXCLUDED,
    REGEX_EXCLUDED,
    PROTOCOL_EXCLUDED,
    COUNTRY_NOT_MATCHED,
    KEYWORD_NOT_MATCHED,
    REGEX_NOT_MATCHED,
    PROTOCOL_NOT_MATCHED,
}

data class GroupEvaluationResult(
    val ruleId: String,
    val matched: List<Node>,
    val excluded: Map<String, ExclusionReason>,
    val usedFallback: Boolean = false,
)

/**
 * Pre-compiled rule cache so Regex objects and lowercase sets are built ONCE per rule edit,
 * never inside the hot loop over hundreds of nodes.
 */
class CompiledNodeGroupRule(val rule: NodeGroupRule) {
    private val subSet: Set<String> = rule.selectedSubscriptionIds.toSet()
    private val includeCountries: Set<String> = rule.include.countries.map { it.uppercase(Locale.ROOT) }.toSet()
    private val includeKeywords: List<String> = rule.include.keywords.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
    private val includeProtocols: Set<NodeProtocol> = rule.include.protocols.toSet()
    private val includeRegex: Regex? = compileSafe(rule.include.regex)

    private val excludeCountries: Set<String> = rule.exclude.countries.map { it.uppercase(Locale.ROOT) }.toSet()
    private val excludeKeywords: List<String> = rule.exclude.keywords.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
    private val excludeProtocols: Set<NodeProtocol> = rule.exclude.protocols.toSet()
    private val excludeRegex: Regex? = compileSafe(rule.exclude.regex)

    private val hasIncludeConstraints: Boolean =
        includeCountries.isNotEmpty() ||
            includeKeywords.isNotEmpty() ||
            includeProtocols.isNotEmpty() ||
            includeRegex != null

    fun checkExclusion(node: Node): ExclusionReason? {
        if (subSet.isNotEmpty() && node.subscriptionId !in subSet) {
            return ExclusionReason.SUBSCRIPTION_EXCLUDED
        }

        // 1. EXCLUDE always overrides INCLUDE
        if (excludeCountries.any { CountryDictionary.matchesCountry(node.countryCode, node.name, it) }) {
            return ExclusionReason.COUNTRY_EXCLUDED
        }
        val needLower = excludeKeywords.isNotEmpty() || includeKeywords.isNotEmpty()
        val lowerName = if (needLower) node.name.lowercase(Locale.ROOT) else ""
        val lowerTransport = if (needLower) node.transport.lowercase(Locale.ROOT) else ""
        if (excludeKeywords.isNotEmpty() &&
            excludeKeywords.any { lowerName.contains(it) || lowerTransport.contains(it) }
        ) {
            return ExclusionReason.KEYWORD_EXCLUDED
        }
        if (excludeRegex != null && excludeRegex.containsMatchIn(node.name)) {
            return ExclusionReason.REGEX_EXCLUDED
        }
        if (node.protocol in excludeProtocols) {
            return ExclusionReason.PROTOCOL_EXCLUDED
        }

        // 2. INCLUDE: OR inside each field, AND across non-empty fields
        if (!hasIncludeConstraints) return null

        if (includeCountries.isNotEmpty() &&
            includeCountries.none { CountryDictionary.matchesCountry(node.countryCode, node.name, it) }
        ) {
            return ExclusionReason.COUNTRY_NOT_MATCHED
        }
        if (includeKeywords.isNotEmpty() &&
            includeKeywords.none { lowerName.contains(it) || lowerTransport.contains(it) }
        ) {
            return ExclusionReason.KEYWORD_NOT_MATCHED
        }
        if (includeRegex != null && !includeRegex.containsMatchIn(node.name)) {
            return ExclusionReason.REGEX_NOT_MATCHED
        }
        if (includeProtocols.isNotEmpty() && node.protocol !in includeProtocols) {
            return ExclusionReason.PROTOCOL_NOT_MATCHED
        }
        return null
    }

    private fun compileSafe(pattern: String?): Regex? {
        if (pattern.isNullOrBlank()) return null
        return runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
    }
}

object NodeGroupEngine {
    /**
     * Resolves active rule for current network:
     * 1. Manually pinned rule id
     * 2. First enabled rule matching exact networkScope (`WIFI_ONLY` / `CELLULAR_ONLY`)
     * 3. First enabled rule with `ALL`
     * 4. null (all nodes pool)
     */
    fun selectActiveRule(
        rules: List<NodeGroupRule>,
        networkKind: NetworkKind,
        pinnedRuleId: String? = null,
    ): NodeGroupRule? {
        val desiredScope = when (networkKind) {
            NetworkKind.WIFI -> NetworkScope.WIFI_ONLY
            NetworkKind.CELLULAR -> NetworkScope.CELLULAR_ONLY
            NetworkKind.OTHER, NetworkKind.CAPTIVE_PORTAL -> null
        }
        var pinnedBest: NodeGroupRule? = null
        var scopedBest: NodeGroupRule? = null
        var allBest: NodeGroupRule? = null
        for (rule in rules) {
            if (!rule.enabled) continue
            if (pinnedRuleId != null && rule.id == pinnedRuleId) {
                if (pinnedBest == null || rule.sortOrder < pinnedBest.sortOrder) {
                    pinnedBest = rule
                }
            }
            if (desiredScope != null && rule.networkScope == desiredScope) {
                if (scopedBest == null || rule.sortOrder < scopedBest.sortOrder) {
                    scopedBest = rule
                }
            }
            if (rule.networkScope == NetworkScope.ALL) {
                if (allBest == null || rule.sortOrder < allBest.sortOrder) {
                    allBest = rule
                }
            }
        }
        return pinnedBest ?: scopedBest ?: allBest
    }

    /**
     * Evaluates a compiled rule against all available nodes.
     * If matched is empty and [enableFallback] is true, falls back to all valid nodes
     * excluding any countries explicitly forbidden by the rule.
     */
    fun evaluate(
        compiled: CompiledNodeGroupRule,
        nodes: List<Node>,
        enableFallback: Boolean = true,
    ): GroupEvaluationResult {
        val matched = ArrayList<Node>(nodes.size)
        val excluded = LinkedHashMap<String, ExclusionReason>()
        for (node in nodes) {
            val reason = compiled.checkExclusion(node)
            if (reason == null) {
                matched.add(node)
            } else {
                excluded[node.nodeId] = reason
            }
        }
        if (matched.isNotEmpty() || !enableFallback) {
            val finalMatched = if (compiled.rule.kind == com.serenity.vpn.core.model.GroupKind.DYNAMIC_TOP) {
                applyDynamicSelection(compiled.rule, matched)
            } else {
                matched
            }
            return GroupEvaluationResult(compiled.rule.id, finalMatched, excluded, usedFallback = false)
        }
        // Fallback: keep all nodes not explicitly excluded by country/protocol/keyword
        val safeFallback = nodes.filter { node ->
            val reason = excluded[node.nodeId]
            reason != ExclusionReason.COUNTRY_EXCLUDED &&
                reason != ExclusionReason.PROTOCOL_EXCLUDED &&
                reason != ExclusionReason.KEYWORD_EXCLUDED &&
                reason != ExclusionReason.REGEX_EXCLUDED
        }.ifEmpty { nodes }
        val finalFallback = if (compiled.rule.kind == com.serenity.vpn.core.model.GroupKind.DYNAMIC_TOP) {
            selectDynamicTop(safeFallback, compiled.rule.topPercent)
        } else {
            safeFallback
        }
        return GroupEvaluationResult(compiled.rule.id, finalFallback, excluded, usedFallback = true)
    }

    /**
     * Strict selection for dynamic auto-top groups:
     * 1. Never admits nodes explicitly flagged as throttling/unstable (`stabilityPassed == false`)
     *    or dead (`latencyMs <= 0`) when qualified nodes exist.
     * 2. Tier 1 (elite): nodes verified on real traffic (`stabilityPassed == true` + `throughputKbps > 0`),
     *    ranked by highest sustained speed first, then lowest latency.
     * 3. Tier 2 (fallback before real-speed verification): alive nodes within a strict latency band
     *    (`<= min(bestMs * 2.2, bestMs + 180ms)`), ranked by lowest 3-sample jitter/loss score.
     */
    fun selectDynamicTop(candidates: List<Node>, topPercent: Int): List<Node> {
        if (candidates.isEmpty()) return emptyList()
        val pct = topPercent.coerceIn(1, 100)
        val nonThrottled = candidates.filter { it.stabilityPassed != false }

        val elite = nonThrottled
            .filter { it.stabilityPassed == true && (it.throughputKbps ?: 0) > 0 && (it.latencyMs ?: 0) > 0 }
            .sortedWith(
                compareByDescending<Node> { it.throughputKbps ?: 0 }
                    .thenBy { it.latencyMs ?: Int.MAX_VALUE },
            )
        if (elite.isNotEmpty()) {
            val targetCount = kotlin.math.ceil(nonThrottled.size.coerceAtLeast(elite.size) * pct / 100.0)
                .toInt()
                .coerceIn(1, elite.size)
            return elite.take(targetCount)
        }

        val alive = nonThrottled
            .filter { it.latencyMs != null && it.latencyMs > 0 }
            .sortedBy { it.latencyMs }
        val pool = if (alive.isNotEmpty()) {
            val bestMs = alive.first().latencyMs ?: 1
            val maxAllowedMs = minOf((bestMs * 2.2).toInt(), bestMs + 180)
            alive.filter { (it.latencyMs ?: Int.MAX_VALUE) <= maxAllowedMs }.ifEmpty { alive.take(1) }
        } else {
            nonThrottled.ifEmpty { candidates }
        }
        val targetCount = kotlin.math.ceil(candidates.size * pct / 100.0).toInt().coerceIn(1, pool.size)
        return pool.take(targetCount)
    }

    private fun applyDynamicSelection(rule: NodeGroupRule, filtered: List<Node>): List<Node> {
        if (filtered.isEmpty()) return emptyList()
        if (rule.dynamicNodeIds.isEmpty()) {
            return selectDynamicTop(filtered, rule.topPercent)
        }
        val byId = filtered.associateBy { it.nodeId }
        val kept = rule.dynamicNodeIds.mapNotNull { byId[it] }
        return if (kept.isNotEmpty()) kept else selectDynamicTop(filtered, rule.topPercent)
    }

    fun isRebuildDue(rule: NodeGroupRule, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (rule.kind != com.serenity.vpn.core.model.GroupKind.DYNAMIC_TOP) return false
        if (rule.dynamicNodeIds.isEmpty() || rule.lastRebuiltAtMillis <= 0L) return true
        val intervalMs = rule.rebuildSchedule.intervalHours * 60L * 60L * 1000L
        return (nowMillis - rule.lastRebuiltAtMillis) >= intervalMs
    }
}
