package com.serenity.vpn.core.subgroup

import java.util.Locale

import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeDisplaySettings

data class FormattedNodeDisplay(
    val title: String,
    val subtitle: String,
)

/**
 * Flexible node title cleaner & subtitle badge engine.
 * Supports quick toggles, user-defined cleanup rules with template variables
 * (`{num}`, `{int}`, `{word}`, `{any}`, `{space}`, `{emoji}`), custom replacements,
 * and optional raw regex mode. Badge rules always inspect the **original raw name**
 * so removed markers (like `✨` or `№{num}`) can still produce subtitle labels.
 */
object NodeDisplayFormatter {
    val TEMPLATE_VARIABLES: List<String> = listOf(
        "{num}",
        "{int}",
        "{word}",
        "{any}",
        "{space}",
        "{emoji}",
    )

    private val NUMBER_PATTERN = Regex("""(?:№|#)\s*\d+""")
    private val MULTIPLIER_SUFFIX_PATTERN = Regex("""\b\d+(?:[.,]\d+)?\s*[xXхХ]\b""")
    private val MULTIPLIER_PREFIX_PATTERN = Regex("""(?:^|\s)[xXхХ]\d+(?:[.,]\d+)?\b""")
    private val EMPTY_BRACKETS_PATTERN = Regex("""\(\s*\)|\[\s*\]|\{\s*\}""")
    private val MULTI_SPACE_PATTERN = Regex("""\s{2,}""")
    private val EDGE_NOISE_CHARS = charArrayOf(' ', '\t', '-', '|', '·', '—', '–', '•', ':', ',', ';', '/')

    private val VAR_REPLACEMENTS: Map<String, String> = mapOf(
        "{num}" to """\d+(?:[.,]\d+)?""",
        "{int}" to """\d+""",
        "{word}" to """[\p{L}\p{N}_-]+""",
        "{any}" to """.*?""",
        "{space}" to """\s*""",
        "{emoji}" to """[\p{So}\p{Sk}\u200D\uFE0F\uFE0E]+""",
    )

    private val TOKEN_SPLIT_REGEX = Regex("""(\{num\}|\{int\}|\{word\}|\{any\}|\{space\}|\{emoji\})""")
    private const val MAX_REGEX_CACHE_SIZE = 128
    private val compiledPatternCache = java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<Regex>>()
    private val removeTokensCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    private fun parseRemoveTokens(raw: String): List<String> {
        removeTokensCache[raw]?.let { return it }
        val parsed = raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (removeTokensCache.size >= 64) removeTokensCache.clear()
        removeTokensCache[raw] = parsed
        return parsed
    }

    fun isValidPattern(pattern: String, isRegex: Boolean): Boolean {
        if (pattern.isBlank()) return false
        return compilePattern(pattern, isRegex) != null
    }

    fun compilePattern(pattern: String, isRegex: Boolean): Regex? {
        val trimmed = pattern.trim()
        if (trimmed.isEmpty()) return null
        val cacheKey = if (isRegex) "R:$trimmed" else "T:$trimmed"
        compiledPatternCache[cacheKey]?.let { return it.orElse(null) }
        val compiled = runCatching {
            if (isRegex) {
                Regex(trimmed, setOf(RegexOption.IGNORE_CASE))
            } else {
                val sb = StringBuilder()
                var lastEnd = 0
                for (m in TOKEN_SPLIT_REGEX.findAll(trimmed)) {
                    if (m.range.first > lastEnd) {
                        sb.append(Regex.escape(trimmed.substring(lastEnd, m.range.first)))
                    }
                    sb.append(VAR_REPLACEMENTS[m.value] ?: Regex.escape(m.value))
                    lastEnd = m.range.last + 1
                }
                if (lastEnd < trimmed.length) {
                    sb.append(Regex.escape(trimmed.substring(lastEnd)))
                }
                Regex(sb.toString(), setOf(RegexOption.IGNORE_CASE))
            }
        }.getOrNull()
        if (compiledPatternCache.size >= MAX_REGEX_CACHE_SIZE) {
            compiledPatternCache.clear()
        }
        compiledPatternCache[cacheKey] = java.util.Optional.ofNullable(compiled)
        return compiled
    }

    fun format(
        node: Node,
        settings: NodeDisplaySettings,
    ): FormattedNodeDisplay {
        val rawName = node.name
        val title = cleanTitle(rawName, settings)
        val subtitle = buildSubtitle(node, rawName, settings)
        return FormattedNodeDisplay(title = title, subtitle = subtitle)
    }

    fun cleanTitle(
        rawName: String,
        settings: NodeDisplaySettings,
    ): String {
        var value = stripFlags(rawName)

        // Apply custom user cleanup rules first so they can match exact markers/variables before emoji strip
        for (rule in settings.cleanupRules) {
            if (!rule.enabled || rule.pattern.isBlank()) continue
            val regex = compilePattern(rule.pattern, rule.isRegex) ?: continue
            val rep = rule.replacement
            value = runCatching {
                if (rule.isRegex) {
                    regex.replace(value, rep)
                } else {
                    regex.replace(value) { rep.ifEmpty { " " } }
                }
            }.getOrDefault(value)
        }

        if (settings.stripEmojis) {
            value = stripNonTextSymbols(value)
        }

        if (settings.stripNumbers) {
            value = NUMBER_PATTERN.replace(value, " ")
        }

        if (settings.stripMultipliers) {
            value = MULTIPLIER_SUFFIX_PATTERN.replace(value, " ")
            value = MULTIPLIER_PREFIX_PATTERN.replace(value, " ")
        }

        if (settings.removeTokens.isNotBlank()) {
            val customTokens = parseRemoveTokens(settings.removeTokens)
            for (token in customTokens) {
                value = value.replace(token, " ", ignoreCase = true)
            }
        }

        value = EMPTY_BRACKETS_PATTERN.replace(value, " ")
        value = MULTI_SPACE_PATTERN.replace(value, " ")
        value = trimEdgeNoise(value)

        return if (value.isNotEmpty()) {
            value.lowercase(Locale.ROOT)
        } else {
            stripFlags(rawName).trim().lowercase(Locale.ROOT).ifBlank { rawName.trim().lowercase(Locale.ROOT) }
        }
    }

    fun buildSubtitle(
        node: Node,
        rawName: String,
        settings: NodeDisplaySettings,
    ): String {
        val parts = ArrayList<String>(6)

        if (settings.showProtocol) {
            parts += node.protocol.name.lowercase(Locale.ROOT)
        }
        if (settings.showTransport) {
            val transport = node.transport.trim().lowercase(Locale.ROOT)
            if (transport.isNotEmpty() && transport !in parts) {
                parts += transport
            }
        }
        if (settings.showSecurity) {
            val security = node.rawParams["security"]?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (security.isNotEmpty() && security != "none" && security !in parts) {
                parts += security
            }
        }

        for (rule in settings.badgeRules) {
            if (!rule.enabled) continue
            val label = rule.label.trim().lowercase(Locale.ROOT)
            if (label.isEmpty() || rule.match.isBlank()) continue
            val matched = if (rule.isRegex || TOKEN_SPLIT_REGEX.containsMatchIn(rule.match)) {
                compilePattern(rule.match, rule.isRegex)?.containsMatchIn(rawName) == true
            } else {
                rawName.contains(rule.match.trim(), ignoreCase = true)
            }
            if (matched && label !in parts) {
                parts += label
            }
        }

        return parts.joinToString(" · ")
    }

    fun stripFlags(input: String): String {
        if (input.isEmpty()) return input
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isRegionalIndicator = cp in 0x1F1E6..0x1F1FF
            val isTagChar = cp in 0xE0020..0xE007F
            val isFlagEmoji = cp == 0x1F3F3 || cp == 0x1F3F4 || cp == 0x1F3C1 || cp == 0x1F6A9 || cp == 0x1F38C
            val isJoinerOrSelector = cp == 0x200D || cp == 0xFE0F || cp == 0xFE0E || cp == 0x2620
            if (!isRegionalIndicator && !isTagChar && !isFlagEmoji && !isJoinerOrSelector) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        return sb.toString()
    }

    private fun stripNonTextSymbols(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val charCount = Character.charCount(cp)
            val type = Character.getType(cp)
            val keep = when {
                Character.isLetterOrDigit(cp) -> true
                Character.isWhitespace(cp) -> true
                cp == '#'.code || cp == '№'.code -> true
                cp == '-'.code || cp == '_'.code || cp == '.'.code || cp == ','.code -> true
                cp == '('.code || cp == ')'.code || cp == '['.code || cp == ']'.code -> true
                cp == '/'.code || cp == ':'.code || cp == '·'.code -> true
                cp == '+'.code || cp == '&'.code -> true
                type == Character.OTHER_SYMBOL.toInt() -> false
                type == Character.MODIFIER_SYMBOL.toInt() -> false
                type == Character.FORMAT.toInt() -> false
                type == Character.NON_SPACING_MARK.toInt() -> false
                type == Character.ENCLOSING_MARK.toInt() -> false
                else -> type != Character.SURROGATE.toInt() && cp <= 0x24FF
            }
            if (keep) {
                sb.appendCodePoint(cp)
            } else {
                sb.append(' ')
            }
            i += charCount
        }
        return sb.toString()
    }

    private fun isEdgeNoise(c: Char): Boolean = when (c) {
        ' ', '\t', '-', '|', '·', '—', '–', '•', ':', ',', ';', '/' -> true
        else -> false
    }

    private fun trimEdgeNoise(input: String): String {
        var start = 0
        var end = input.length
        while (start < end && isEdgeNoise(input[start])) start++
        while (end > start && isEdgeNoise(input[end - 1])) end--
        return input.substring(start, end).trim()
    }
}
