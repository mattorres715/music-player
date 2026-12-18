package com.mattorres.music.data

data class DisplayFields(
    val title: String,
    val artist: String,
    val album: String,
)

data class Song(
    val id: String,
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val filename: String,
    val folderKey: String,
    val folderName: String,
    val durationMs: Long = 0,
    val albumId: Long = 0,
    val track: Int = 0,
    val disc: Int = 0,
    val year: String = "",
    val addedAt: Long = 0,
    val sizeBytes: Long = 0,
)

data class Playlist(
    val id: String,
    val name: String,
    val songIds: List<String>,
    val system: Boolean = false,
)

data class Album(
    val key: String,
    val name: String,
    val artist: String,
    val songIds: List<String>,
    val artSongId: String?,
    val year: String,
    val addedAt: Long,
)

data class Artist(
    val id: String,
    val name: String,
    val songIds: List<String>,
    val albumKeys: List<String>,
    val artSongId: String?,
)

data class FolderGroup(
    val key: String,
    val name: String,
    val songIds: List<String>,
)

data class SearchResult(
    val songs: List<Song>,
    val albums: List<Album>,
    val artists: List<Artist>,
)
