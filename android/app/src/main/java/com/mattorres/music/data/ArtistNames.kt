package com.mattorres.music.data

/**
 * Artist credit helpers. Song rows keep the full credit; grouping uses the
 * primary artist so "Trey Songz ft. Mila J" and "Trey Songz" share one tile.
 */
object ArtistNames {
    private val featuring = Regex(
        """(?:\s*[\(\[]\s*)?(?:ft\.?|feat\.?|featuring)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val featuringTail = Regex(
        """\s*(?:[\(\[]\s*)?(?:ft\.?|feat\.?|featuring)\b.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val guestAmp = Regex("""\s+[&＆]\s+.*$""")
    private val guestComma = Regex(""",\s+""")
    private val nameKeepComma = setOf("the")
    private val featuredSplit = Regex("""\s*(?:,|&|＆|/|\band\b|\bx\b)\s*""", RegexOption.IGNORE_CASE)

    fun hasFeaturing(value: String?): Boolean = featuring.containsMatchIn(value.orEmpty())

    fun isUnknown(value: String?): Boolean = TitleCleaner.isMissingName(value)

    /**
     * Primary artist used for grouping. Full credits stay on the song row.
     * "Tyler, The Creator" is kept intact; guest lists after a comma, `&`,
     * `ft.`, `feat.`, or `featuring` are dropped.
     */
    fun primaryArtist(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (isUnknown(trimmed)) return "Unknown artist"
        var name = featuringTail.replace(trimmed, "").trim()
        val commaSplit = stripGuestComma(name)
        if (commaSplit != name) {
            name = guestAmp.replace(commaSplit, "").trim()
        }
        name = name.trim(' ', '-', '–', '—', ',', '/', '|')
        return if (isUnknown(name)) "Unknown artist" else name
    }

    fun groupId(raw: String?): String = norm(primaryArtist(raw))

    /**
     * Guest names after `ft.`, `feat.`, or `featuring`. Used to treat
     * "Aaliyah feat. Drake" as related to other Drake tracks.
     */
    fun featuredArtists(raw: String?): List<String> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return emptyList()
        val match = featuring.find(trimmed) ?: return emptyList()
        val tail = trimmed.substring(match.range.last + 1)
            .trim()
            .trimStart('.')
            .trim()
            .trim(')', ']', '(', '[', ' ', '-', '–', '—')
        if (tail.isEmpty()) return emptyList()
        return tail.split(featuredSplit)
            .map { it.trim().trim(')', ']', '(', '[') }
            .filter { it.isNotEmpty() && !isUnknown(it) }
    }

    /** Normalized primary + featured names, skipping unknown credits. */
    fun creditedIds(raw: String?): Set<String> {
        val ids = linkedSetOf<String>()
        val primary = groupId(raw)
        if (primary.isNotEmpty() && primary != "unknown artist") ids += primary
        featuredArtists(raw).forEach { name ->
            val id = norm(name)
            if (id.isNotEmpty() && id != "unknown artist") ids += id
        }
        return ids
    }

    fun artistsOverlap(left: String?, right: String?): Boolean {
        val a = creditedIds(left)
        if (a.isEmpty()) return false
        val b = creditedIds(right)
        return a.any { it in b }
    }

    fun preferredDisplayName(candidates: Collection<String>): String {
        val usable = candidates.map { it.trim() }.filter { it.isNotEmpty() && !isUnknown(it) }
        if (usable.isEmpty()) return "Unknown artist"
        return usable
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { casingPenalty(it.key) }
                    .thenBy { it.key.length }
                    .thenBy { it.key },
            )
            .first()
            .key
    }

    private fun stripGuestComma(name: String): String {
        val parts = guestComma.split(name)
        if (parts.size < 2) return name
        val second = parts[1].trim()
        val firstWord = second.substringBefore(' ').lowercase()
        if (firstWord in nameKeepComma) return name
        return parts[0].trim()
    }

    private fun casingPenalty(value: String): Int {
        val letters = value.filter { it.isLetter() }
        if (letters.isEmpty()) return 1
        val upper = letters.all { it.isUpperCase() }
        val lower = letters.all { it.isLowerCase() }
        return if (upper || lower) 1 else 0
    }
}
