package com.mattorres.music.data

/**
 * Durable song catalog. Kept free of Android APIs so unit tests can round-trip
 * a scanned library without a device.
 */
object LibraryCatalog {
    fun encode(songs: List<Song>): String {
        val out = StringBuilder(songs.size * 160 + 16)
        out.append("{\"v\":1,\"songs\":[")
        songs.forEachIndexed { index, song ->
            if (index > 0) out.append(',')
            out.append('{')
            field(out, "id", song.id); out.append(',')
            field(out, "uri", song.uri); out.append(',')
            field(out, "title", song.title); out.append(',')
            field(out, "artist", song.artist); out.append(',')
            field(out, "album", song.album); out.append(',')
            field(out, "albumArtist", song.albumArtist); out.append(',')
            field(out, "filename", song.filename); out.append(',')
            field(out, "folderKey", song.folderKey); out.append(',')
            field(out, "folderName", song.folderName); out.append(',')
            number(out, "durationMs", song.durationMs); out.append(',')
            number(out, "albumId", song.albumId); out.append(',')
            number(out, "track", song.track.toLong()); out.append(',')
            number(out, "disc", song.disc.toLong()); out.append(',')
            field(out, "year", song.year); out.append(',')
            number(out, "addedAt", song.addedAt); out.append(',')
            number(out, "sizeBytes", song.sizeBytes)
            out.append('}')
        }
        out.append("]}")
        return out.toString()
    }

    fun decode(raw: String?): List<Song> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val songsKey = raw.indexOf("\"songs\"")
            if (songsKey < 0) return emptyList()
            val arrayStart = raw.indexOf('[', songsKey)
            if (arrayStart < 0) return emptyList()
            val objects = splitObjects(raw, arrayStart + 1)
            objects.mapNotNull { parseSong(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseSong(obj: String): Song? {
        val id = stringField(obj, "id") ?: return null
        val uri = stringField(obj, "uri") ?: return null
        if (id.isBlank() || uri.isBlank()) return null
        return Song(
            id = id,
            uri = uri,
            title = stringField(obj, "title").orEmpty(),
            artist = stringField(obj, "artist").orEmpty().ifBlank { "Unknown artist" },
            album = stringField(obj, "album").orEmpty(),
            albumArtist = stringField(obj, "albumArtist").orEmpty(),
            filename = stringField(obj, "filename").orEmpty(),
            folderKey = stringField(obj, "folderKey").orEmpty().ifBlank { "Music" },
            folderName = stringField(obj, "folderName").orEmpty().ifBlank { "Music" },
            durationMs = longField(obj, "durationMs"),
            albumId = longField(obj, "albumId"),
            track = longField(obj, "track").toInt(),
            disc = longField(obj, "disc").toInt(),
            year = stringField(obj, "year").orEmpty(),
            addedAt = longField(obj, "addedAt"),
            sizeBytes = longField(obj, "sizeBytes"),
        )
    }

    private fun field(out: StringBuilder, key: String, value: String) {
        out.append('"').append(key).append("\":\"").append(escape(value)).append('"')
    }

    private fun number(out: StringBuilder, key: String, value: Long) {
        out.append('"').append(key).append("\":").append(value)
    }

    private fun escape(value: String): String {
        val out = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> out.append("\\\\")
                '"' -> out.append("\\\"")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) out.append("\\u%04x".format(ch.code)) else out.append(ch)
            }
        }
        return out.toString()
    }

    private fun splitObjects(raw: String, start: Int): List<String> {
        val out = ArrayList<String>()
        var i = start
        while (i < raw.length) {
            while (i < raw.length && raw[i] != '{' && raw[i] != ']') i += 1
            if (i >= raw.length || raw[i] == ']') break
            val begin = i
            var depth = 0
            var inString = false
            var escape = false
            while (i < raw.length) {
                val ch = raw[i]
                if (inString) {
                    if (escape) escape = false
                    else if (ch == '\\') escape = true
                    else if (ch == '"') inString = false
                } else {
                    when (ch) {
                        '"' -> inString = true
                        '{' -> depth += 1
                        '}' -> {
                            depth -= 1
                            if (depth == 0) {
                                out += raw.substring(begin, i + 1)
                                i += 1
                                break
                            }
                        }
                    }
                }
                i += 1
            }
        }
        return out
    }

    private fun stringField(obj: String, key: String): String? {
        val needle = "\"$key\""
        val keyAt = obj.indexOf(needle)
        if (keyAt < 0) return null
        var i = keyAt + needle.length
        while (i < obj.length && (obj[i] == ' ' || obj[i] == ':')) i += 1
        if (i >= obj.length || obj[i] != '"') return null
        i += 1
        val out = StringBuilder()
        var escape = false
        while (i < obj.length) {
            val ch = obj[i]
            if (escape) {
                when (ch) {
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> {
                        val hex = obj.substring(i + 1, (i + 5).coerceAtMost(obj.length))
                        out.append(hex.toIntOrNull(16)?.toChar() ?: '?')
                        i += 4
                    }
                    else -> out.append(ch)
                }
                escape = false
            } else if (ch == '\\') {
                escape = true
            } else if (ch == '"') {
                return out.toString()
            } else {
                out.append(ch)
            }
            i += 1
        }
        return null
    }

    private fun longField(obj: String, key: String): Long {
        val needle = "\"$key\""
        val keyAt = obj.indexOf(needle)
        if (keyAt < 0) return 0L
        var i = keyAt + needle.length
        while (i < obj.length && (obj[i] == ' ' || obj[i] == ':')) i += 1
        val start = i
        if (i < obj.length && obj[i] == '-') i += 1
        while (i < obj.length && obj[i].isDigit()) i += 1
        return obj.substring(start, i).toLongOrNull() ?: 0L
    }
}
