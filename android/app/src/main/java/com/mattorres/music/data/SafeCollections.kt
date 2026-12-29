package com.mattorres.music.data

/**
 * Java [ArrayList] rejects a negative initial capacity with
 * `IllegalArgumentException: Illegal Capacity: $capacity`. Empty players,
 * missing MediaStore columns (`getColumnIndex` → -1), and `size - 1` on an
 * empty list all produce that crash unless the capacity is clamped first.
 */
object SafeCollections {
    fun capacity(value: Int): Int = if (value < 0) 0 else value

    fun <T> arrayList(capacity: Int): ArrayList<T> = ArrayList(capacity(capacity))

    fun hashMapCapacity(value: Int): Int = if (value < 0) 0 else value

    /** Inclusive start, exclusive end. Empty when there is nothing upcoming. */
    fun upcomingRange(currentIndex: Int, mediaItemCount: Int, limit: Int = 100): IntRange {
        if (mediaItemCount <= 0 || limit <= 0) return IntRange.EMPTY
        val current = currentIndex.coerceIn(0, mediaItemCount - 1)
        val start = (current + 1).coerceAtMost(mediaItemCount)
        val end = minOf(mediaItemCount, start + limit)
        return if (start >= end) IntRange.EMPTY else start until end
    }

    fun upcomingCapacity(currentIndex: Int, mediaItemCount: Int, limit: Int = 100): Int {
        val range = upcomingRange(currentIndex, mediaItemCount, limit)
        if (range.isEmpty()) return 0
        return capacity(range.last - range.first + 1)
    }

    fun boundedIndex(index: Int, size: Int): Int {
        if (size <= 0) return 0
        return index.coerceIn(0, size - 1)
    }

    fun columnOrMissing(index: Int): Int = if (index < 0) -1 else index
}
