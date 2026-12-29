package com.mattorres.music.data

/**
 * Scan helpers that stay usable when a single file is corrupt, slow, or throws.
 * The library listing never waits on these; enrichment runs after songs are shown.
 */
object ScanSupport {
    fun keepMediaStoreTrack(
        isMusic: Boolean,
        relativePath: String,
        displayName: String,
        mime: String,
    ): Boolean {
        if (!AudioFiles.isAudio(displayName, mime)) return false
        if (isMusic) return true
        val relative = relativePath.replace('\\', '/')
        return relative.startsWith("Music", ignoreCase = true) ||
            relative.contains("/Music/", ignoreCase = true)
    }

    fun enrichSong(
        song: Song,
        fromFolder: Boolean,
        readTags: (Song) -> AudioTags?,
    ): Song {
        return try {
            if (!shouldReadTags(song, fromFolder)) return song
            val tags = readTags(song) ?: return song
            applyTags(song, tags)
        } catch (_: Throwable) {
            song
        }
    }

    fun enrichAll(
        songs: List<Song>,
        fromFolder: (Song) -> Boolean,
        readTags: (Song) -> AudioTags?,
        onEach: ((Int, Song) -> Unit)? = null,
    ): List<Song> {
        val out = SafeCollections.arrayList<Song>(songs.size)
        songs.forEachIndexed { index, song ->
            val enriched = enrichSong(song, fromFolder(song), readTags)
            out += enriched
            onEach?.invoke(index, enriched)
        }
        return out
    }

    /**
     * A successful listing replaces the catalog, including a real empty folder.
     * A failed listing keeps whatever was already on screen or in the cache.
     */
    fun publishListing(previous: List<Song>, scanned: List<Song>, listingOk: Boolean): List<Song> {
        if (!listingOk && previous.isNotEmpty()) return previous
        return scanned
    }
}
