package com.mattorres.music.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri

/**
 * Reads ID3 / Vorbis / MP4 tags and duration from a content URI.
 * Used for SAF folders, and as a fallback when MediaStore only stored the filename.
 * Each file is isolated: a hang, crash, or corrupt tag returns null instead of
 * aborting the rest of the library.
 */
object TagReader {
    const val TIMEOUT_MS = 2_500L

    fun read(context: Context, uri: Uri): AudioTags? =
        TimedCall.get(TIMEOUT_MS) { readBlocking(context, uri) }

    private fun readBlocking(context: Context, uri: Uri): AudioTags? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            AudioTags(
                title = text(retriever, MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = text(retriever, MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = text(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUM),
                albumArtist = text(retriever, MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(0L)
                    ?: 0L,
                year = digits(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)).take(4),
                track = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                disc = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)),
            )
        } catch (_: Throwable) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun text(retriever: MediaMetadataRetriever, key: Int): String? =
        retriever.extractMetadata(key)?.trim()?.ifBlank { null }

    private fun digits(raw: String?): String = raw.orEmpty().filter { it.isDigit() }

    private fun number(raw: String?): Int =
        raw.orEmpty().substringBefore('/').trim().toIntOrNull()?.coerceAtLeast(0) ?: 0
}
