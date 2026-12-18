package com.mattorres.music.data

/**
 * Tags read from a file. [TagReader] fills this from MediaMetadataRetriever.
 * Merging stays pure so unit tests can cover folder scans without Android.
 */
data class AudioTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val durationMs: Long = 0,
    val year: String = "",
    val track: Int = 0,
    val disc: Int = 0,
)

fun shouldReadTags(song: Song, fromFolder: Boolean): Boolean {
    if (fromFolder) return true
    // MediaStore already carries tags. Open the file only when those tags are missing.
    return artistMissing(song.artist) || song.title.isBlank()
}

fun applyTags(song: Song, tags: AudioTags): Song {
    val stem = fileStem(song.filename)
    val tagArtist = TitleCleaner.canonicalArtist(tags.artist)
    val useArtist = artistMissing(song.artist) && tagArtist != "Unknown artist"
    val tagTitle = tags.title?.trim().orEmpty()
    val useTitle = titleMissing(song.title, song.filename) &&
        tagTitle.isNotEmpty() &&
        !tagTitle.equals(stem, ignoreCase = true) &&
        !tagTitle.equals(song.filename, ignoreCase = true)
    val tagAlbumArtist = TitleCleaner.canonicalArtist(tags.albumArtist).let {
        if (it == "Unknown artist") "" else it
    }
    return song.copy(
        title = if (useTitle) tagTitle else song.title.ifBlank { stem },
        artist = if (useArtist) tagArtist else song.artist.ifBlank { "Unknown artist" },
        album = if (song.album.isBlank()) TitleCleaner.canonicalAlbum(tags.album) else song.album,
        albumArtist = if (song.albumArtist.isBlank()) tagAlbumArtist else song.albumArtist,
        durationMs = if (song.durationMs > 0) song.durationMs else tags.durationMs.coerceAtLeast(0),
        track = if (song.track > 0) song.track else tags.track.coerceAtLeast(0),
        disc = if (song.disc > 0) song.disc else tags.disc.coerceAtLeast(0),
        year = song.year.ifBlank { tags.year },
    )
}

private fun artistMissing(artist: String): Boolean =
    TitleCleaner.canonicalArtist(artist) == "Unknown artist"

private fun titleMissing(title: String, filename: String): Boolean {
    val stem = fileStem(filename)
    return title.isBlank() || title.equals(stem, ignoreCase = true) || title.equals(filename, ignoreCase = true)
}

private fun fileStem(filename: String): String =
    filename.substringBeforeLast('.', filename)
