package com.serenity.vpn.core.subgroup

/**
 * Strict word-boundary country/flag/alias matcher.
 * Prevents false positives such as matching `RU` inside `forum`, `group`, or `route`.
 */
object CountryDictionary {
    private data class CountryEntry(
        val iso: String,
        val flag: String,
        val aliases: Set<String>,
        val isoRegex: Regex,
    )

    private fun entry(iso: String, flag: String, vararg aliases: String): CountryEntry {
        val code = iso.uppercase()
        return CountryEntry(
            iso = code,
            flag = flag,
            aliases = aliases.map { it.lowercase() }.toSet(),
            isoRegex = Regex("""(?<![A-Za-z])$code(?![A-Za-z])""", RegexOption.IGNORE_CASE),
        )
    }

    private val entries: List<CountryEntry> = listOf(
        entry("RU", "🇷🇺", "россия", "рф", "russia", "moscow", "москва", "spb", "питер", "санкт-петербург", "novosibirsk", "kazan"),
        entry("DE", "🇩🇪", "германия", "germany", "frankfurt", "франкфурт", "berlin", "берлин", "munich", "nuremberg"),
        entry("NL", "🇳🇱", "нидерланды", "голландия", "netherlands", "amsterdam", "амстердам"),
        entry("FI", "🇫🇮", "финляндия", "finland", "helsinki", "хельсинки"),
        entry("SE", "🇸🇪", "швеция", "sweden", "stockholm", "стокгольм"),
        entry("KZ", "🇰🇿", "казахстан", "kazakhstan", "almaty", "алматы", "astana", "астана"),
        entry("TR", "🇹🇷", "турция", "turkey", "istanbul", "стамбул"),
        entry("PL", "🇵🇱", "польша", "poland", "warsaw", "варшава"),
        entry("GB", "🇬🇧", "великобритания", "англия", "uk", "britain", "london", "лондон"),
        entry("US", "🇺🇸", "сша", "usa", "united states", "new york", "los angeles", "dallas", "miami", "seattle"),
        entry("FR", "🇫🇷", "франция", "france", "paris", "париж"),
        entry("CH", "🇨🇭", "швейцария", "switzerland", "zurich", "цюрих"),
        entry("EE", "🇪🇪", "эстония", "estonia", "tallinn", "таллин"),
        entry("LV", "🇱🇻", "латвия", "latvia", "riga", "рига"),
        entry("LT", "🇱🇹", "литва", "lithuania", "vilnius", "вильнюс"),
        entry("SG", "🇸🇬", "сингапур", "singapore"),
        entry("JP", "🇯🇵", "япония", "japan", "tokyo", "токио"),
        entry("HK", "🇭🇰", "гонконг", "hong kong"),
        entry("AE", "🇦🇪", "оаэ", "uae", "dubai", "дубай"),
        entry("AT", "🇦🇹", "австрия", "austria", "vienna", "вена"),
        entry("CZ", "🇨🇿", "чехия", "czech", "prague", "прага"),
        entry("IT", "🇮🇹", "италия", "italy", "milan", "милан"),
        entry("ES", "🇪🇸", "испания", "spain", "madrid", "мадрид"),
        entry("CA", "🇨🇦", "канада", "canada", "toronto", "торонто"),
    )

    private val byIso: Map<String, CountryEntry> = entries.associateBy { it.iso }

    fun detectCountryCode(text: String): String? {
        for (e in entries) {
            if (text.contains(e.flag)) return e.iso
        }
        // Decode any regional indicator emoji pair (covers all 249 ISO-3166 countries)
        detectEmojiFlagIso(text)?.let { return it }
        val lower = text.lowercase()
        for (e in entries) {
            if (e.aliases.any { aliasMatches(lower, it) }) return e.iso
        }
        for (e in entries) {
            if (e.isoRegex.containsMatchIn(text)) return e.iso
        }
        return null
    }

    private fun detectEmojiFlagIso(text: String): String? {
        var i = 0
        while (i < text.length) {
            val cp1 = Character.codePointAt(text, i)
            val len1 = Character.charCount(cp1)
            if (cp1 in 0x1F1E6..0x1F1FF && i + len1 < text.length) {
                val cp2 = Character.codePointAt(text, i + len1)
                if (cp2 in 0x1F1E6..0x1F1FF) {
                    val c1 = ('A'.code + (cp1 - 0x1F1E6)).toChar()
                    val c2 = ('A'.code + (cp2 - 0x1F1E6)).toChar()
                    return "$c1$c2"
                }
            }
            i += len1
        }
        return null
    }

    fun matchesCountry(nodeCountryCode: String?, nodeName: String, targetIso: String): Boolean {
        val code = targetIso.trim().uppercase()
        if (nodeCountryCode != null && nodeCountryCode.equals(code, ignoreCase = true)) {
            return true
        }
        val entry = byIso[code] ?: return Regex("""(?<![A-Za-z])$code(?![A-Za-z])""", RegexOption.IGNORE_CASE)
            .containsMatchIn(nodeName)
        if (nodeName.contains(entry.flag)) return true
        val lower = nodeName.lowercase()
        if (entry.aliases.any { aliasMatches(lower, it) }) return true
        return entry.isoRegex.containsMatchIn(nodeName)
    }

    private fun aliasMatches(lowerText: String, alias: String): Boolean {
        if (alias.length <= 2) {
            return Regex("""(?<![\p{L}\p{N}])${Regex.escape(alias)}(?![\p{L}\p{N}])""")
                .containsMatchIn(lowerText)
        }
        return lowerText.contains(alias)
    }
}
