package com.mattorres.music

import com.mattorres.music.data.AudioTags
import com.mattorres.music.data.Song
import com.mattorres.music.data.applyTags
import com.mattorres.music.data.shouldReadTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataTest {
    @Test
    fun folderFilesReadTagsAndKeepARealMediaStoreRow() {
        val folder = song(
            title = "Jaafar_Jackson_-_Got_Me_Singing",
            artist = "Unknown artist",
            filename = "Jaafar_Jackson_-_Got_Me_Singing.mp3",
        )
        assertTrue(shouldReadTags(folder, fromFolder = true))
        val merged = applyTags(
            folder,
            AudioTags(
                title = "Got Me Singing",
                artist = "Jaafar Jackson",
                album = "Music Number two",
                durationMs = 180_000,
            ),
        )
        assertEquals("Got Me Singing", merged.title)
        assertEquals("Jaafar Jackson", merged.artist)
        assertEquals("Music Number two", merged.album)
        assertEquals(180_000L, merged.durationMs)

        val tagged = song(title = "Collider", artist = "X Ambassadors", filename = "Collider.mp3")
        assertFalse(shouldReadTags(tagged, fromFolder = false))
        assertTrue(shouldReadTags(tagged.copy(artist = "<unknown>"), fromFolder = false))
    }

    @Test
    fun missingArtistFallsBackToTheTagAndDoesNotReplaceARealTitle() {
        val row = song(title = "Collider", artist = "<unknown>", filename = "collider.m4a")
        val merged = applyTags(row, AudioTags(title = "collider", artist = "X Ambassadors, Tom Morello", album = "VHS"))
        assertEquals("Collider", merged.title)
        assertEquals("X Ambassadors, Tom Morello", merged.artist)
        assertEquals("VHS", merged.album)
    }

    private fun song(title: String, artist: String, filename: String) = Song(
        id = "1",
        uri = "content://1",
        title = title,
        artist = artist,
        album = "",
        albumArtist = "",
        filename = filename,
        folderKey = "Music Number two",
        folderName = "Music Number two",
    )
}
