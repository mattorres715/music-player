package com.mattorres.music.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File

data class ScanResult(
    val songs: List<Song>,
    val warnings: List<String>,
    val listingOk: Boolean = true,
)

class LibraryRepository(private val context: Context) {
    fun scan(trees: List<String>): ScanResult = listLibrary(trees)

    fun listLibrary(trees: List<String>): ScanResult {
        val songs = LinkedHashMap<String, Song>()
        val dedupe = HashSet<String>()
        val warnings = ArrayList<String>()
        var listingOk = true
        var mediaStoreOk = !Permissions.hasAudio(context)
        if (Permissions.hasAudio(context)) {
            try {
                for (song in queryMediaStore()) add(songs, dedupe, song)
                mediaStoreOk = true
            } catch (error: Exception) {
                listingOk = false
                warnings += "The Music folder scan failed: ${error.message ?: error.javaClass.simpleName}"
            }
        }
        var treesOk = true
        for (tree in trees) {
            try {
                for (song in queryTree(Uri.parse(tree))) add(songs, dedupe, song)
            } catch (error: Exception) {
                treesOk = false
                warnings += "Couldn't read a picked folder. Pick it again from Settings."
                if (songs.isEmpty()) listingOk = false
            }
        }
        if (!mediaStoreOk && songs.isEmpty()) listingOk = false
        if (!treesOk && songs.isEmpty() && trees.isNotEmpty() && !Permissions.hasAudio(context)) listingOk = false
        return ScanResult(songs.values.toList(), warnings.distinct(), listingOk)
    }

    fun enrich(songs: List<Song>): List<Song> {
        if (songs.isEmpty()) return songs
        return songs.map { song ->
            val fromFolder = song.id.startsWith("saf:")
            ScanSupport.enrichSong(song, fromFolder) { current ->
                TagReader.read(context, Uri.parse(current.uri))
            }
        }
    }

    private fun add(songs: LinkedHashMap<String, Song>, dedupe: MutableSet<String>, song: Song) {
        if (song.sizeBytes > 0) {
            val key = song.filename.lowercase() + "|" + song.sizeBytes
            if (!dedupe.add(key)) return
        }
        songs.putIfAbsent(song.id, song)
    }

    private fun queryMediaStore(): List<Song> {
        val collections = mediaStoreCollections()
        var lastError: Exception? = null
        for (collection in collections) {
            try {
                val songs = queryMediaStore(collection)
                if (songs.isNotEmpty() || collection == collections.last()) return songs
            } catch (error: Exception) {
                lastError = error
            }
        }
        if (lastError != null) throw lastError
        return emptyList()
    }

    private fun mediaStoreCollections(): List<Uri> {
        val out = ArrayList<Uri>()
        if (Build.VERSION.SDK_INT >= 29) {
            out += MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            try {
                out += MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } catch (_: Exception) {
            }
        }
        out += MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        return out.distinct()
    }

    private fun queryMediaStore(collection: Uri): List<Song> {
        val columns = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.IS_MUSIC,
        )
        val modern = Build.VERSION.SDK_INT >= 29
        if (modern) {
            columns += MediaStore.Audio.Media.RELATIVE_PATH
            columns += MediaStore.Audio.Media.VOLUME_NAME
        } else {
            columns += MediaStore.Audio.Media.DATA
        }
        if (Build.VERSION.SDK_INT >= 30) columns += MediaStore.Audio.Media.ALBUM_ARTIST

        val out = ArrayList<Song>()
        context.contentResolver.query(collection, columns.toTypedArray(), null, null, null)?.use { cursor ->
            val iId = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media._ID))
            val iTitle = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.TITLE))
            val iArtist = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST))
            val iAlbum = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM))
            val iName = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME))
            val iDuration = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.DURATION))
            val iAlbumId = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID))
            val iTrack = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.TRACK))
            val iYear = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.YEAR))
            val iAdded = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED))
            val iSize = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.SIZE))
            val iMime = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE))
            val iMusic = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC))
            if (iId < 0 || iName < 0) return@use
            val iRelative = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH))
            val iData = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.DATA))
            val iVolume = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME))
            val iAlbumArtist = SafeCollections.columnOrMissing(cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST))
            while (cursor.moveToNext()) {
                try {
                    val name = if (iName >= 0) cursor.getString(iName) ?: "" else ""
                    val mime = if (iMime >= 0) cursor.getString(iMime) ?: "" else ""
                    val relative = when {
                        iRelative >= 0 -> cursor.getString(iRelative) ?: ""
                        iData >= 0 -> relativeFromData(cursor.getString(iData) ?: "")
                        else -> ""
                    }
                    val isMusic = iMusic >= 0 && cursor.getInt(iMusic) != 0
                    if (!ScanSupport.keepMediaStoreTrack(isMusic, relative, name, mime)) continue
                    val id = cursor.getLong(iId)
                    val volume = if (iVolume >= 0) cursor.getString(iVolume) else null
                    val base = if (Build.VERSION.SDK_INT >= 29 && !volume.isNullOrBlank()) {
                        MediaStore.Audio.Media.getContentUri(volume)
                    } else {
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    }
                    val trackRaw = if (iTrack >= 0) cursor.getInt(iTrack) else 0
                    val year = if (iYear >= 0) cursor.getInt(iYear) else 0
                    val added = if (iAdded >= 0) cursor.getLong(iAdded) else 0L
                    val (folderKey, folderName) = folderFromRelative(relative)
                    val title = (if (iTitle >= 0) cursor.getString(iTitle) else null)?.takeIf { it.isNotBlank() }
                        ?: name.substringBeforeLast('.', name)
                    out += Song(
                        id = "ms:$id",
                        uri = android.content.ContentUris.withAppendedId(base, id).toString(),
                        title = title,
                        artist = TitleCleaner.canonicalArtist(if (iArtist >= 0) cursor.getString(iArtist) else null),
                        album = TitleCleaner.canonicalAlbum(if (iAlbum >= 0) cursor.getString(iAlbum) else null),
                        albumArtist = if (iAlbumArtist >= 0) {
                            TitleCleaner.canonicalArtist(cursor.getString(iAlbumArtist)).let {
                                if (it == "Unknown artist") "" else it
                            }
                        } else {
                            ""
                        },
                        filename = name.ifBlank { title },
                        folderKey = folderKey,
                        folderName = folderName,
                        durationMs = if (iDuration >= 0) cursor.getLong(iDuration).coerceAtLeast(0) else 0L,
                        albumId = if (iAlbumId >= 0) cursor.getLong(iAlbumId) else 0L,
                        track = if (trackRaw > 0) trackRaw % 1000 else 0,
                        disc = if (trackRaw >= 1000) trackRaw / 1000 else 0,
                        year = if (year > 0) year.toString() else "",
                        addedAt = if (added in 1..9_999_999_999L) added * 1000 else added,
                        sizeBytes = if (iSize >= 0) cursor.getLong(iSize).coerceAtLeast(0) else 0L,
                    )
                } catch (_: Exception) {
                    // One bad MediaStore row must not drop the rest of the library.
                }
            }
        } ?: throw IllegalStateException("MediaStore returned no cursor")
        return out
    }

    private fun queryTree(treeUri: Uri): List<Song> {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val label = folderLabel(treeUri)
        val out = ArrayList<Song>()
        val stack = ArrayDeque<Pair<String, String>>()
        stack.add(rootId to "")
        while (stack.isNotEmpty()) {
            val (docId, path) = stack.removeLast()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            try {
                context.contentResolver.query(
                    children,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    ),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    val iId = SafeCollections.columnOrMissing(cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID))
                    val iName = SafeCollections.columnOrMissing(cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME))
                    val iMime = SafeCollections.columnOrMissing(cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE))
                    val iSize = SafeCollections.columnOrMissing(cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE))
                    val iModified = SafeCollections.columnOrMissing(cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED))
                    while (cursor.moveToNext()) {
                        try {
                            if (iId < 0) continue
                            val id = cursor.getString(iId) ?: continue
                            val name = if (iName >= 0) cursor.getString(iName).orEmpty() else ""
                            val mime = if (iMime >= 0) cursor.getString(iMime).orEmpty() else ""
                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                val next = when {
                                    path.isEmpty() && name.isEmpty() -> ""
                                    path.isEmpty() -> name
                                    name.isEmpty() -> path
                                    else -> "$path/$name"
                                }
                                stack.add(id to next)
                                continue
                            }
                            if (!AudioFiles.isAudio(name, mime)) continue
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                            val folderKey = path.ifBlank { label }
                            val folderName = path.substringAfterLast('/').ifBlank { label }
                            val size = if (iSize >= 0) cursor.getLong(iSize) else 0L
                            val modified = if (iModified >= 0) cursor.getLong(iModified) else 0L
                            out += Song(
                                id = "saf:$docUri",
                                uri = docUri.toString(),
                                title = name.substringBeforeLast('.', name),
                                artist = "Unknown artist",
                                album = "",
                                albumArtist = "",
                                filename = name,
                                folderKey = folderKey,
                                folderName = folderName,
                                addedAt = modified,
                                sizeBytes = size.coerceAtLeast(0),
                            )
                        } catch (_: Exception) {
                        }
                    }
                }
            } catch (_: Exception) {
                // Keep walking sibling folders even if one child query fails.
            }
        }
        return out
    }

    companion object {
        fun folderLabel(uri: Uri): String {
            val decoded = Uri.decode(uri.lastPathSegment ?: return "Folder").substringAfter(':').trim('/')
            return decoded.substringAfterLast('/').ifBlank { decoded.ifBlank { "Folder" } }
        }

        fun folderFromRelative(relative: String): Pair<String, String> {
            val trimmed = relative.trim().trim('/')
            if (trimmed.isEmpty()) return "Music" to "Music"
            val name = trimmed.substringAfterLast('/').ifBlank { "Music" }
            return trimmed to name
        }

        fun relativeFromData(data: String): String {
            val normalized = data.replace('\\', '/')
            val marker = "/Music/"
            val index = normalized.indexOf(marker, ignoreCase = true)
            if (index >= 0) {
                val rest = normalized.substring(index + 1)
                val parent = rest.substringBeforeLast('/', "")
                return if (parent.isEmpty()) "Music" else parent
            }
            val parent = File(normalized).parent?.replace('\\', '/') ?: return ""
            return parent.substringAfterLast('/')
        }
    }
}
