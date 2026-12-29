package com.mattorres.music.data

/**
 * Walks upcoming player indices in playback order so Up Next matches Shuffle.
 */
object QueueOrder {
    fun upcomingIndices(
        currentIndex: Int,
        mediaItemCount: Int,
        shuffleModeEnabled: Boolean,
        limit: Int = 100,
        nextIndex: (from: Int) -> Int,
    ): List<Int> {
        if (mediaItemCount <= 0 || limit <= 0) return emptyList()
        val current = currentIndex.coerceIn(0, mediaItemCount - 1)
        if (!shuffleModeEnabled) {
            val range = SafeCollections.upcomingRange(current, mediaItemCount, limit)
            return if (range.isEmpty()) emptyList() else range.toList()
        }
        val upcoming = SafeCollections.arrayList<Int>(SafeCollections.upcomingCapacity(current, mediaItemCount, limit))
        val seen = HashSet<Int>(SafeCollections.hashMapCapacity(mediaItemCount))
        seen += current
        var from = current
        while (upcoming.size < limit) {
            val next = nextIndex(from)
            if (next < 0 || next >= mediaItemCount || next in seen) break
            seen += next
            upcoming += next
            from = next
        }
        return upcoming
    }
}
