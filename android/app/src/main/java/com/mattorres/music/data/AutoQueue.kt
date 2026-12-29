package com.mattorres.music.data

import kotlin.random.Random

/**
 * Builds the playback queue for a tap or Shuffle. Explicit multi-track context
 * stays in order. When nothing is queued after the chosen song, Up Next is
 * filled with related library tracks, then the rest of the library shuffled.
 */
object AutoQueue {
    const val MAX_UPCOMING = 150

    data class Plan(
        val queue: List<Song>,
        val startIndex: Int,
    ) {
        val startSong: Song? get() = queue.getOrNull(startIndex)
        val upcoming: List<Song>
            get() = if (startIndex + 1 >= queue.size) emptyList() else queue.drop(startIndex + 1)
    }

    fun build(
        context: List<Song>,
        startId: String?,
        shuffle: Boolean,
        library: List<Song>,
        random: Random = Random.Default,
        maxUpcoming: Int = MAX_UPCOMING,
    ): Plan {
        val source = context.ifEmpty { library }
        if (source.isEmpty()) return Plan(emptyList(), 0)

        val startSong = pickStart(source, startId, shuffle, random)
        val pool = library.ifEmpty { source }

        if (shuffle) {
            val rest = source.filter { it.id != startSong.id }.shuffled(random)
            val explicit = listOf(startSong) + rest
            val queuedIds = explicit.map { it.id }.toMutableSet()
            val room = (maxUpcoming - rest.size).coerceAtLeast(0)
            val extra = if (room > 0) {
                relatedThenLibrary(startSong, pool, queuedIds, random, room)
            } else {
                emptyList()
            }
            return Plan(explicit + extra, 0)
        }

        val startIndex = source.indexOfFirst { it.id == startSong.id }.let { if (it < 0) 0 else it }
        val remaining = source.drop(startIndex + 1)
        if (remaining.isEmpty()) {
            val extra = relatedThenLibrary(
                current = startSong,
                library = pool,
                excludeIds = setOf(startSong.id),
                random = random,
                limit = maxUpcoming,
            )
            return Plan(listOf(startSong) + extra, 0)
        }

        val queuedIds = source.map { it.id }.toMutableSet()
        val room = (maxUpcoming - remaining.size).coerceAtLeast(0)
        val extra = if (room > 0) {
            relatedThenLibrary(startSong, pool, queuedIds, random, room)
        } else {
            emptyList()
        }
        return Plan(source + extra, startIndex)
    }

    fun libraryShuffle(
        library: List<Song>,
        random: Random = Random.Default,
    ): Plan = build(
        context = library,
        startId = null,
        shuffle = true,
        library = library,
        random = random,
        maxUpcoming = library.size.coerceAtLeast(MAX_UPCOMING),
    )

    internal fun relatedThenLibrary(
        current: Song,
        library: List<Song>,
        excludeIds: Set<String>,
        random: Random,
        limit: Int,
    ): List<Song> {
        if (limit <= 0) return emptyList()
        val seen = excludeIds.toMutableSet()
        seen += current.id
        val pool = library.filter { it.id !in seen }
        if (pool.isEmpty()) return emptyList()

        val artist = mutableListOf<Song>()
        val folder = mutableListOf<Song>()
        val rest = mutableListOf<Song>()
        val folderKey = current.folderKey.trim()
        for (song in pool) {
            when {
                ArtistNames.artistsOverlap(current.artist, song.artist) -> artist += song
                folderKey.isNotEmpty() && song.folderKey == folderKey -> folder += song
                else -> rest += song
            }
        }
        artist.shuffle(random)
        folder.shuffle(random)
        rest.shuffle(random)
        return (artist + folder + rest).take(limit)
    }

    private fun pickStart(
        source: List<Song>,
        startId: String?,
        shuffle: Boolean,
        random: Random,
    ): Song {
        if (shuffle && startId.isNullOrBlank()) {
            return source[random.nextInt(source.size)]
        }
        return source.firstOrNull { it.id == startId } ?: source.first()
    }
}
