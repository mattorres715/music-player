package com.mattorres.music.data

/**
 * Display-only cleanup. Stored tags and filenames stay as they were scanned.
 * Ported from the web player's js/titles.js so both apps name songs the same way.
 */
object TitleCleaner {
    private val noise = listOf(
        Regex("""\s*[\[(]\s*official\s+music\s+video\s*[\])]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\[(]\s*official\s+lyric\s+video\s*[\])]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\[(]\s*official\s+audio\s*[\])]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\[(]\s*official\s+video\s*[\])]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\[(]\s*lyric\s+video\s*[\])]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\[(]\s*lyrics?\s*[\])]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\[(]\s*audio\s*[\])]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\[(]\s*hd\s*[\])]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[\[(]\s*visualizer\s*[\])]""", RegexOption.IGNORE_CASE),
        Regex("""\s*[-–—|]\s*youtube\b""", RegexOption.IGNORE_CASE),
    )
    private val extension = Regex(
        """\.(mp3|m4a|mp4|m4b|flac|wav|aac|ogg|oga|opus|webm|aiff|aif)$""",
        RegexOption.IGNORE_CASE,
    )
    private val edges = Regex("""^(?:[-–—|]\s*)+|(?:\s*[-–—|])+$""")
    private val spaces = Regex("""\s{2,}""")
    private val wrapUnderscore = Regex("""^_+|_+$""")
    private val leadingNumber = Regex("""^\d{1,3}\s*[-._)]\s+""")
    private val artistTitle = Regex("""^(.+?)\s+[-–—]\s+(.+)$""")
    private val missingArtists = setOf(
        "",
        "unknown",
        "unknown artist",
        "<unknown>",
        "<unknown artist>",
        "null",
    )

    fun isMissingName(raw: String?): Boolean = raw?.trim()?.lowercase().orEmpty() in missingArtists

    fun canonicalArtist(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed.lowercase() in missingArtists) "Unknown artist" else trimmed
    }

    fun canonicalAlbum(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed.lowercase() in missingArtists) "" else trimmed
    }

    fun cleanTrackText(value: String?): String {
        var text = extension.replace(value.orEmpty(), "")
        var guard = 0
        var prev = ""
        while (text != prev && guard < 8) {
            prev = text
            for (pattern in noise) text = pattern.replace(text, " ")
            text = unwrapUnderscores(text)
            text = edges.replace(spaces.replace(text, " ").trim(), "").trim()
            guard += 1
        }
        return unwrapUnderscores(text).trim()
    }

    /**
     * `_Got Me Singing_` → `Got Me Singing`. Internal underscores stay, so a
     * timestamp like `20260929_152346` is left alone. If the whole name was
     * wrapped in underscores, separators inside it become spaces.
     */
    private fun unwrapUnderscores(value: String): String {
        val trimmed = value.trim()
        val wrapped = trimmed.startsWith('_') || trimmed.endsWith('_')
        val bare = wrapUnderscore.replace(trimmed, "").trim()
        if (!wrapped) return bare
        return spaces.replace(bare.replace('_', ' '), " ").trim()
    }

    fun splitArtistTitle(value: String?): Pair<String, String>? {
        val text = leadingNumber.replace(cleanTrackText(value), "")
        return splitCore(text) ?: splitCore(spaces.replace(text.replace('_', ' '), " ").trim())
    }

    private fun splitCore(text: String): Pair<String, String>? {
        val match = artistTitle.find(text) ?: return null
        val artist = match.groupValues[1].trim()
        val title = cleanTrackText(match.groupValues[2])
        if (artist.isEmpty() || title.isEmpty() || isMissingName(artist)) return null
        return artist to title
    }

    fun displayFields(
        title: String?,
        artist: String?,
        album: String?,
        filename: String?,
        clean: Boolean = true,
    ): DisplayFields {
        val rawTitle = title.orEmpty()
        val rawArtist = artist.orEmpty()
        val rawAlbum = album.orEmpty()
        val file = filename.orEmpty()
        if (!clean) return DisplayFields(rawTitle, rawArtist, rawAlbum)
        var shownTitle = cleanTrackText(rawTitle)
        var shownArtist = if (unknownArtist(rawArtist)) "" else cleanTrackText(rawArtist)
        if (shownArtist.isEmpty()) {
            val fromTitle = splitArtistTitle(rawTitle)
            val fromFile = splitArtistTitle(file)
            if (fromTitle != null) {
                shownArtist = fromTitle.first
                shownTitle = fromTitle.second
            } else if (fromFile != null) {
                shownArtist = fromFile.first
                if (shownTitle.isEmpty()) shownTitle = fromFile.second
            }
        }
        if (shownTitle.equals("youtube", ignoreCase = true)) {
            val fromFile = splitArtistTitle(file)
            val cleanedFile = cleanTrackText(file)
            shownTitle = when {
                fromFile != null && !fromFile.second.equals("youtube", ignoreCase = true) -> fromFile.second
                cleanedFile.isNotEmpty() && !cleanedFile.equals("youtube", ignoreCase = true) -> cleanedFile
                else -> shownTitle
            }
            if (shownArtist.isEmpty() && fromFile != null) shownArtist = fromFile.first
        }
        if (shownTitle.isEmpty()) shownTitle = cleanTrackText(file).ifEmpty { rawTitle }.ifEmpty { "Unknown" }
        if (shownArtist.isEmpty()) shownArtist = "Unknown artist"
        val shownAlbum = cleanTrackText(rawAlbum).ifEmpty { rawAlbum }
        return DisplayFields(shownTitle, shownArtist, shownAlbum)
    }

    private fun unknownArtist(artist: String): Boolean = isMissingName(artist)
}
