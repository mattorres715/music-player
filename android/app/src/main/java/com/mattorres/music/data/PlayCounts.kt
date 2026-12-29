package com.mattorres.music.data

/**
 * Per-song play counts that survive restarts and library rescans.
 * Keys include the scan id, content URI, and folder/filename/size so a
 * MediaStore id change after a rescan still finds the same track.
 */
data class PlayStat(
    val count: Int,
    val lastPlayedAt: Long,
)

class PlayCountBook(
    initial: Map<String, PlayStat> = emptyMap(),
) {
    private val stats = LinkedHashMap<String, PlayStat>(initial)

    fun snapshot(): Map<String, PlayStat> = LinkedHashMap(stats)

    fun statFor(song: Song): PlayStat? {
        var best: PlayStat? = null
        for (key in keysFor(song)) {
            val found = stats[key] ?: continue
            if (best == null || found.count > best.count ||
                (found.count == best.count && found.lastPlayedAt > best.lastPlayedAt)
            ) {
                best = found
            }
        }
        return best
    }

    fun countFor(song: Song): Int = statFor(song)?.count ?: 0

    fun record(song: Song, at: Long): PlayStat {
        val previous = statFor(song)
        val next = PlayStat(count = (previous?.count ?: 0) + 1, lastPlayedAt = at)
        for (key in keysFor(song)) stats[key] = next
        return next
    }

    fun mostReplayed(songs: List<Song>, limit: Int = 12): List<Song> {
        if (songs.isEmpty() || limit <= 0) return emptyList()
        val played = songs.mapNotNull { song ->
            val stat = statFor(song) ?: return@mapNotNull null
            if (stat.count <= 0) null else Triple(song, stat.count, stat.lastPlayedAt)
        }.sortedWith(
            compareByDescending<Triple<Song, Int, Long>> { it.second }
                .thenByDescending { it.third }
                .thenBy { it.first.id },
        ).map { it.first }

        if (played.size >= limit) return played.take(limit)
        val seen = played.map { it.id }.toHashSet()
        val fill = songs.filter { it.id !in seen }
        return (played + fill).take(limit)
    }

    companion object {
        fun keysFor(song: Song): List<String> {
            val keys = LinkedHashSet<String>()
            if (song.id.isNotBlank()) keys += "id:${song.id}"
            if (song.uri.isNotBlank()) keys += "uri:${song.uri}"
            val path = relativePath(song)
            if (path.isNotBlank()) {
                keys += "path:$path"
                if (song.sizeBytes > 0L) keys += "path:$path|${song.sizeBytes}"
            }
            return keys.toList()
        }

        fun relativePath(song: Song): String {
            val folder = song.folderKey.trim().trim('/')
            val name = song.filename.trim()
            return when {
                folder.isNotEmpty() && name.isNotEmpty() -> "$folder/$name"
                name.isNotEmpty() -> name
                else -> folder
            }
        }

        fun encode(book: PlayCountBook): String = encode(book.snapshot())

        fun encode(stats: Map<String, PlayStat>): String {
            val out = StringBuilder()
            out.append("{\"v\":1,\"plays\":{")
            var first = true
            for ((key, stat) in stats) {
                if (!first) out.append(',')
                first = false
                out.append('"').append(escape(key)).append("\":{\"c\":")
                    .append(stat.count)
                    .append(",\"t\":")
                    .append(stat.lastPlayedAt)
                    .append('}')
            }
            out.append("}}")
            return out.toString()
        }

        fun decode(raw: String?): PlayCountBook {
            if (raw.isNullOrBlank()) return PlayCountBook()
            return try {
                PlayCountBook(parse(raw))
            } catch (_: Exception) {
                PlayCountBook()
            }
        }

        private fun parse(raw: String): Map<String, PlayStat> {
            val playsAt = raw.indexOf("\"plays\"")
            if (playsAt < 0) return emptyMap()
            val start = raw.indexOf('{', playsAt)
            if (start < 0) return emptyMap()
            val out = LinkedHashMap<String, PlayStat>()
            var i = start + 1
            while (i < raw.length) {
                while (i < raw.length && raw[i] != '"' && raw[i] != '}') i += 1
                if (i >= raw.length || raw[i] == '}') break
                val keyEnd = findStringEnd(raw, i + 1)
                val key = unescape(raw.substring(i + 1, keyEnd))
                val count = numberAfter(raw, keyEnd, "\"c\"")
                val time = numberAfter(raw, keyEnd, "\"t\"")
                if (key.isNotEmpty() && count > 0) out[key] = PlayStat(count.toInt(), time)
                i = raw.indexOf('}', keyEnd).let { if (it < 0) raw.length else it + 1 }
            }
            return out
        }

        private fun findStringEnd(raw: String, from: Int): Int {
            var i = from
            while (i < raw.length) {
                if (raw[i] == '\\') {
                    i += 2
                    continue
                }
                if (raw[i] == '"') return i
                i += 1
            }
            return raw.length
        }

        private fun numberAfter(raw: String, from: Int, field: String): Long {
            val at = raw.indexOf(field, from)
            if (at < 0) return 0L
            val colon = raw.indexOf(':', at + field.length)
            if (colon < 0) return 0L
            var i = colon + 1
            while (i < raw.length && raw[i].isWhitespace()) i += 1
            val start = i
            if (i < raw.length && raw[i] == '-') i += 1
            while (i < raw.length && raw[i].isDigit()) i += 1
            return raw.substring(start, i).toLongOrNull() ?: 0L
        }

        private fun escape(value: String): String = buildString(value.length) {
            for (char in value) {
                when (char) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    else -> append(char)
                }
            }
        }

        private fun unescape(value: String): String = buildString(value.length) {
            var i = 0
            while (i < value.length) {
                val char = value[i]
                if (char == '\\' && i + 1 < value.length) {
                    when (value[i + 1]) {
                        '\\' -> append('\\')
                        '"' -> append('"')
                        'n' -> append('\n')
                        else -> append(value[i + 1])
                    }
                    i += 2
                } else {
                    append(char)
                    i += 1
                }
            }
        }
    }
}

/**
 * Counts a play when a track starts or is replayed/looped.
 * Pause and resume of the same start do not increment again.
 */
class PlayCountTracker {
    private var currentId: String? = null
    private var countedThisStart = false

    fun onMediaItem(songId: String?) {
        if (songId != currentId) {
            currentId = songId
            countedThisStart = false
        }
    }

    fun onRepeatOrLoop(songId: String?) {
        if (songId != null && songId == currentId) countedThisStart = false
    }

    fun onPlaying(songId: String?, playing: Boolean): Boolean {
        if (!playing || songId.isNullOrBlank()) return false
        if (songId != currentId) {
            currentId = songId
            countedThisStart = false
        }
        if (countedThisStart) return false
        countedThisStart = true
        return true
    }
}
