package com.serenity.vpn.core.subgroup

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Strict word-boundary country/flag/alias matcher.
 * Prevents false positives such as matching `RU` inside `forum`, `group`, or `route`,
 * or `usa` inside `usage` / `reusable` / `sausage`.
 */
object CountryDictionary {
    private data class CountryEntry(
        val iso: String,
        val flag: String,
        val aliases: Set<String>,
        val aliasRegexes: List<Regex>,
        val isoRegex: Regex,
    )

    private val VALID_ISO_COUNTRIES: Set<String> by lazy {
        Locale.getISOCountries().map { it.uppercase(Locale.ROOT) }.toSet()
    }

    private fun entry(iso: String, flag: String, vararg aliases: String): CountryEntry {
        val code = iso.uppercase(Locale.ROOT)
        val lowered = aliases.map { it.lowercase(Locale.ROOT) }
        val aliasRegexes = lowered.map { alias ->
            Regex("""(?<![\p{L}\p{N}])${Regex.escape(alias)}(?![\p{L}\p{N}])""")
        }
        return CountryEntry(
            iso = code,
            flag = flag,
            aliases = lowered.toSet(),
            aliasRegexes = aliasRegexes,
            isoRegex = Regex("""(?<![A-Za-z])$code(?![A-Za-z])""", RegexOption.IGNORE_CASE),
        )
    }

    private val entries: List<CountryEntry> = listOf(
        entry("RU", "🇷🇺", "россия", "рф", "russia", "moscow", "москва", "spb", "питер", "санкт-петербург", "novosibirsk", "kazan"),
        entry("DE", "🇩🇪", "германия", "germany", "frankfurt", "франкфурт", "berlin", "берлин", "munich", "nuremberg"),
        entry("NL", "🇳🇱", "нидерланды", "голландия", "netherlands", "amsterdam", "амстердам"),
        entry("FI", "🇫🇮", "финляндия", "finland", "helsinki", "хельсинки"),
        entry("SE", "🇸🇪", "швеция", "sweden", "stockholm", "стокгольм"),
        entry("NO", "🇳🇴", "норвегия", "norway", "oslo", "осло"),
        entry("DK", "🇩🇰", "дания", "denmark", "copenhagen", "копенгаген"),
        entry("KZ", "🇰🇿", "казахстан", "kazakhstan", "almaty", "алматы", "astana", "астана"),
        entry("TR", "🇹🇷", "турция", "turkey", "türkiye", "istanbul", "стамбул"),
        entry("PL", "🇵🇱", "польша", "poland", "warsaw", "варшава"),
        entry("GB", "🇬🇧", "великобритания", "англия", "uk", "britain", "london", "лондон"),
        entry("IE", "🇮🇪", "ирландия", "ireland", "dublin", "дублин"),
        entry("US", "🇺🇸", "сша", "usa", "united states", "new york", "los angeles", "dallas", "miami", "seattle", "chicago", "ashburn"),
        entry("FR", "🇫🇷", "франция", "france", "paris", "париж"),
        entry("CH", "🇨🇭", "швейцария", "switzerland", "zurich", "цюрих", "geneva", "женева"),
        entry("EE", "🇪🇪", "эстония", "estonia", "tallinn", "таллин"),
        entry("LV", "🇱🇻", "латвия", "latvia", "riga", "рига"),
        entry("LT", "🇱🇹", "литва", "lithuania", "vilnius", "вильнюс"),
        entry("SG", "🇸🇬", "сингапур", "singapore"),
        entry("JP", "🇯🇵", "япония", "japan", "tokyo", "токио", "osaka", "осака"),
        entry("KR", "🇰🇷", "корея", "korea", "seoul", "сеул"),
        entry("HK", "🇭🇰", "гонконг", "hong kong"),
        entry("TW", "🇹🇼", "тайвань", "taiwan", "taipei", "тайбэй"),
        entry("AE", "🇦🇪", "оаэ", "uae", "dubai", "дубай"),
        entry("AT", "🇦🇹", "австрия", "austria", "vienna", "вена"),
        entry("CZ", "🇨🇿", "чехия", "czech", "czechia", "prague", "прага"),
        entry("SK", "🇸🇰", "словакия", "slovakia", "bratislava"),
        entry("HU", "🇭🇺", "венгрия", "hungary", "budapest", "будапешт"),
        entry("RO", "🇷🇴", "румыния", "romania", "bucharest", "бухарест"),
        entry("BG", "🇧🇬", "болгария", "bulgaria", "sofia", "софия"),
        entry("RS", "🇷🇸", "сербия", "serbia", "belgrade", "белград"),
        entry("IT", "🇮🇹", "италия", "italy", "milan", "милан", "rome", "рим"),
        entry("ES", "🇪🇸", "испания", "spain", "madrid", "мадрид", "barcelona", "барселона"),
        entry("PT", "🇵🇹", "португалия", "portugal", "lisbon", "лиссабон"),
        entry("BE", "🇧🇪", "бельгия", "belgium", "brussels", "брюссель"),
        entry("CA", "🇨🇦", "канада", "canada", "toronto", "торонто", "montreal", "монреаль"),
        entry("AU", "🇦🇺", "австралия", "australia", "sydney", "сидней"),
        entry("BR", "🇧🇷", "бразилия", "brazil", "sao paulo"),
        entry("IL", "🇮🇱", "израиль", "israel", "tel aviv", "тель-авив"),
        entry("IN", "🇮🇳", "индия", "india", "mumbai", "мумбаи"),
        entry("AM", "🇦🇲", "армения", "armenia", "yerevan", "ереван"),
        entry("GE", "🇬🇪", "грузия", "georgia", "tbilisi", "тбилиси"),
        entry("BY", "🇧🇾", "беларусь", "belarus", "minsk", "минск"),
        entry("UA", "🇺🇦", "украина", "ukraine", "kyiv", "kiev", "киев"),
        entry("MD", "🇲🇩", "молдова", "moldova", "chisinau"),
        entry("UZ", "🇺🇿", "узбекистан", "uzbekistan", "tashkent", "ташкент"),
        entry("CY", "🇨🇾", "кипр", "cyprus", "limassol"),
        entry("GR", "🇬🇷", "греция", "greece", "athens", "афины"),
    )

    private val byIso: Map<String, CountryEntry> = entries.associateBy { it.iso }
    private val fallbackIsoRegexCache = ConcurrentHashMap<String, Regex>()
    private val detectCache = ConcurrentHashMap<String, String>(256)
    private const val NO_COUNTRY_SENTINEL = ""
    private const val MAX_DETECT_CACHE_SIZE = 1024

    fun detectCountryCode(text: String): String? {
        if (text.isBlank()) return null
        detectCache[text]?.let { cached ->
            return if (cached.isEmpty()) null else cached
        }
        val detected = detectCountryCodeUncached(text)
        if (detectCache.size >= MAX_DETECT_CACHE_SIZE) {
            detectCache.clear()
        }
        detectCache[text] = detected ?: NO_COUNTRY_SENTINEL
        return detected
    }

    private fun detectCountryCodeUncached(text: String): String? {
        for (e in entries) {
            if (text.contains(e.flag)) return e.iso
        }
        // Decode any valid ISO-3166 regional indicator emoji pair
        detectEmojiFlagIso(text)?.let { return it }
        val lower = text.lowercase(Locale.ROOT)
        for (e in entries) {
            if (e.matchesAnyAlias(lower)) return e.iso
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
                    val candidate = "$c1$c2"
                    if (candidate in VALID_ISO_COUNTRIES) return candidate
                }
            }
            i += len1
        }
        return null
    }

    fun matchesCountry(nodeCountryCode: String?, nodeName: String, targetIso: String): Boolean {
        val code = targetIso.trim().uppercase(Locale.ROOT)
        if (nodeCountryCode != null && nodeCountryCode.equals(code, ignoreCase = true)) {
            return true
        }
        val entry = byIso[code] ?: return fallbackIsoRegexCache.computeIfAbsent(code) { c ->
            Regex("""(?<![A-Za-z])${Regex.escape(c)}(?![A-Za-z])""", RegexOption.IGNORE_CASE)
        }.containsMatchIn(nodeName)
        if (nodeName.contains(entry.flag)) return true
        val lower = nodeName.lowercase(Locale.ROOT)
        if (entry.matchesAnyAlias(lower)) return true
        return entry.isoRegex.containsMatchIn(nodeName)
    }

    private fun CountryEntry.matchesAnyAlias(lowerText: String): Boolean =
        aliasRegexes.any { it.containsMatchIn(lowerText) }
}
