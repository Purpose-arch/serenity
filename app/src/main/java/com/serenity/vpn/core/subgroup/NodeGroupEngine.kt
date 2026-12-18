package com.serenity.vpn.core.subgroup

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
    private val includeCountries: Set<String> = rule.include.countries.map { it.uppercase() }.toSet()
    private val includeKeywords: List<String> = rule.include.keywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    private val includeProtocols: Set<NodeProtocol> = rule.include.protocols.toSet()
    private val includeRegex: Regex? = compileSafe(rule.include.regex)

    private val excludeCountries: Set<String> = rule.exclude.countries.map { it.uppercase() }.toSet()
    private val excludeKeywords: List<String> = rule.exclude.keywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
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
        val lowerName = node.name.lowercase()
        val lowerTransport = node.transport.lowercase()
        if (excludeKeywords.any { lowerName.contains(it) || lowerTransport.contains(it) }) {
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
        val enabled = rules.filter { it.enabled }.sortedBy { it.sortOrder }
        if (pinnedRuleId != null) {
            enabled.firstOrNull { it.id == pinnedRuleId }?.let { return it }
        }
        val desiredScope = when (networkKind) {
            NetworkKind.WIFI -> NetworkScope.WIFI_ONLY
            NetworkKind.CELLULAR -> NetworkScope.CELLULAR_ONLY
            NetworkKind.OTHER, NetworkKind.CAPTIVE_PORTAL -> null
        }
        if (desiredScope != null) {
            enabled.firstOrNull { it.networkScope == desiredScope }?.let { return it }
        }
        return enabled.firstOrNull { it.networkScope == NetworkScope.ALL }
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
        val matched = mutableListOf<Node>()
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
            return GroupEvaluationResult(compiled.rule.id, matched, excluded, usedFallback = false)
        }
        // Fallback: keep all nodes not explicitly excluded by country/protocol/keyword
        val safeFallback = nodes.filter { node ->
            val reason = compiled.checkExclusion(node)
            reason != ExclusionReason.COUNTRY_EXCLUDED &&
                reason != ExclusionReason.PROTOCOL_EXCLUDED &&
                reason != ExclusionReason.KEYWORD_EXCLUDED &&
                reason != ExclusionReason.REGEX_EXCLUDED
        }.ifEmpty { nodes }
        return GroupEvaluationResult(compiled.rule.id, safeFallback, excluded, usedFallback = true)
    }
}
