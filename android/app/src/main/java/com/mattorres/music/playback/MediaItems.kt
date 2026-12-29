package com.mattorres.music.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mattorres.music.data.Song
import com.mattorres.music.data.TitleCleaner

fun Song.toMediaItem(clean: Boolean): MediaItem {
    val fields = TitleCleaner.displayFields(title, artist, album, filename, clean, albumArtist)
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(Uri.parse(uri))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(fields.title)
                .setArtist(fields.artist)
                .setAlbumTitle(fields.album.ifBlank { null })
                .setArtworkUri(ArtworkLoader.contentUri(id, uri, albumId))
                .build(),
        )
        .build()
}
