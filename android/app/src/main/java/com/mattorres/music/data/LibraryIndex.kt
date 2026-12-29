package com.mattorres.music.data

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

fun norm(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("[\\u0300-\\u036f]"), "")
        .lowercase()

class LibraryIndex(
    val byId: Map<String, Song>,
    val shown: Map<String, DisplayFields>,
    val albums: Map<String, Album>,
    val artists: Map<String, Artist>,
    val songList: List<Song>,
    val albumList: List<Album>,
    val artistList: List<Artist>,
    val recent: List<Song>,
    val folders: List<FolderGroup>,
    val songAlbumKey: Map<String, String>,
) {
    fun show(song: Song): DisplayFields =
        shown[song.id] ?: DisplayFields(song.title, song.artist.ifBlank { "Unknown artist" }, song.album)

    fun search(query: String): SearchResult {
        val normalized = norm(query).trim()
        if (normalized.isEmpty()) return SearchResult(emptyList(), emptyList(), emptyList())
        val tokens = normalized.split(Regex("\\s+"))
        fun has(vararg parts: String?): Boolean {
            val hay = norm(parts.filterNot { it.isNullOrBlank() }.joinToString(" "))
            return tokens.all { hay.contains(it) }
        }
        return SearchResult(
            songs = songList.filter { song ->
                val cleaned = TitleCleaner.displayFields(song.title, song.artist, song.album, song.filename, true)
                has(song.title, song.artist, song.album, song.filename, cleaned.title, cleaned.artist, cleaned.album)
            },
            albums = albumList.filter { has(it.name, it.artist) },
            artists = artistList.filter { artist ->
                has(artist.name) || artist.songIds.any { id ->
                    val song = byId[id] ?: return@any false
                    val cleaned = shown[id]
                    has(song.artist, song.albumArtist, cleaned?.artist)
                }
            },
        )
    }

    companion object {
        fun empty() = LibraryIndex(
            emptyMap(), emptyMap(), emptyMap(), emptyMap(),
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyMap(),
        )

        fun build(songs: List<Song>, clean: Boolean): LibraryIndex {
            val collator = Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY }
            val cap = SafeCollections.hashMapCapacity(songs.size)
            val byId = LinkedHashMap<String, Song>(cap)
            val shown = HashMap<String, DisplayFields>(cap)
            val albumAcc = LinkedHashMap<String, AlbumAcc>()
            val artistAcc = LinkedHashMap<String, ArtistAcc>()
            val songAlbumKey = HashMap<String, String>(cap)
            val folderAcc = LinkedHashMap<String, MutableList<Song>>()

            for (song in songs) {
                byId[song.id] = song
                val fields = TitleCleaner.displayFields(
                    song.title, song.artist, song.album, song.filename, clean, song.albumArtist,
                )
                shown[song.id] = fields
                val albumArtist = albumArtistOf(song, fields, clean)
                val albumName = fields.album.ifBlank { "Unknown album" }
                val key = norm(albumArtist) + "\u0000" + norm(albumName)
                songAlbumKey[song.id] = key
                val album = albumAcc.getOrPut(key) { AlbumAcc(albumName, albumArtist) }
                album.ids += song.id
                if (album.art == null) album.art = song.id
                if (album.year.isEmpty() && song.year.isNotEmpty()) album.year = song.year
                if (song.addedAt > album.added) album.added = song.addedAt

                val credit = fields.artist.ifBlank { "Unknown artist" }
                val primary = ArtistNames.primaryArtist(credit)
                val artistId = ArtistNames.groupId(credit)
                val artist = artistAcc.getOrPut(artistId) { ArtistAcc(primary) }
                artist.names += primary
                artist.ids += song.id
                if (key !in artist.albums) artist.albums += key
                if (artist.art == null) artist.art = song.id

                val folderKey = song.folderKey.ifBlank { "Music" }
                folderAcc.getOrPut(folderKey) { mutableListOf() }.add(song)
            }

            val albums = albumAcc.mapValues { (key, acc) ->
                acc.ids.sortWith { a, b -> compareTrack(byId.getValue(a), byId.getValue(b), shown, collator) }
                Album(key, acc.name, acc.artist, acc.ids.toList(), acc.art, acc.year, acc.added)
            }
            val artists = artistAcc.mapValues { (id, acc) ->
                acc.ids.sortWith { a, b -> compareTitle(shown.getValue(a), shown.getValue(b), collator) }
                Artist(id, ArtistNames.preferredDisplayName(acc.names), acc.ids.toList(), acc.albums.toList(), acc.art)
            }
            val songList = songs.sortedWith { a, b ->
                compareTitle(shown.getValue(a.id), shown.getValue(b.id), collator)
            }
            val albumList = albums.values.sortedWith { a, b -> collator.compare(a.name, b.name) }
            val artistList = artists.values.sortedWith { a, b ->
                val aUnknown = ArtistNames.isUnknown(a.name)
                val bUnknown = ArtistNames.isUnknown(b.name)
                when {
                    aUnknown != bUnknown -> if (aUnknown) 1 else -1
                    a.songIds.size != b.songIds.size -> b.songIds.size - a.songIds.size
                    else -> collator.compare(a.name, b.name)
                }
            }
            val recent = songs.sortedWith(
                compareByDescending<Song> { it.addedAt }.thenBy { shown.getValue(it.id).title },
            )
            val folders = folderAcc.map { (key, list) ->
                val name = list.first().folderName.ifBlank { key.substringAfterLast('/').ifBlank { "Music" } }
                val ids = list.sortedWith { a, b ->
                    compareTitle(shown.getValue(a.id), shown.getValue(b.id), collator)
                }.map { it.id }
                FolderGroup(key, name, ids)
            }.sortedWith { a, b -> collator.compare(a.name, b.name) }

            return LibraryIndex(
                byId, shown, albums, artists, songList, albumList, artistList, recent, folders, songAlbumKey,
            )
        }

        private fun albumArtistOf(song: Song, fields: DisplayFields, clean: Boolean): String {
            val raw = song.albumArtist.trim()
            if (TitleCleaner.isMissingName(raw)) return fields.artist.ifBlank { "Unknown artist" }
            return if (clean) TitleCleaner.cleanTrackText(raw).ifBlank { fields.artist } else raw
        }

        private fun compareTitle(a: DisplayFields, b: DisplayFields, collator: Collator): Int {
            val title = collator.compare(a.title, b.title)
            return if (title != 0) title else collator.compare(a.artist, b.artist)
        }

        private fun compareTrack(a: Song, b: Song, shown: Map<String, DisplayFields>, collator: Collator): Int {
            if (a.disc != b.disc) return a.disc - b.disc
            if (a.track != b.track) return a.track - b.track
            return compareTitle(shown.getValue(a.id), shown.getValue(b.id), collator)
        }
    }
}

private class AlbumAcc(val name: String, val artist: String) {
    val ids = mutableListOf<String>()
    var art: String? = null
    var year: String = ""
    var added: Long = 0
}

private class ArtistAcc(val name: String) {
    val ids = mutableListOf<String>()
    val albums = mutableListOf<String>()
    val names = mutableListOf<String>()
    var art: String? = null
}
