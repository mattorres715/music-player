package com.mattorres.music

import com.mattorres.music.data.PlayCountBook
import com.mattorres.music.data.PlayCountTracker
import com.mattorres.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayCountTest {
    @Test
    fun countsAStartAndALoopButNotPauseResume() {
        val tracker = PlayCountTracker()
        tracker.onMediaItem("a")
        assertTrue(tracker.onPlaying("a", true))
        assertFalse(tracker.onPlaying("a", false))
        assertFalse(tracker.onPlaying("a", true))

        tracker.onRepeatOrLoop("a")
        assertTrue(tracker.onPlaying("a", true))

        tracker.onMediaItem("b")
        assertTrue(tracker.onPlaying("b", true))
        assertFalse(tracker.onPlaying("b", true))
    }

    @Test
    fun persistenceKeepsCountsAcrossARescanWithANewMediaStoreId() {
        val original = song("ms:10", "content://media/10", "Music/A", "Hit.mp3", 1234)
        val book = PlayCountBook()
        book.record(original, 100)
        book.record(original, 200)
        val encoded = PlayCountBook.encode(book)
        val restored = PlayCountBook.decode(encoded)
        assertEquals(2, restored.countFor(original))

        val rescanned = song("ms:99", "content://media/99", "Music/A", "Hit.mp3", 1234)
        assertEquals(2, restored.countFor(rescanned))
        restored.record(rescanned, 300)
        assertEquals(3, restored.countFor(original))
        assertEquals(3, restored.countFor(rescanned))
    }

    @Test
    fun mostReplayedOrdersByCountThenRecencyAndFillsWithoutZeroLabels() {
        val songs = listOf(
            song("1", "u1", "Music", "one.mp3", 1),
            song("2", "u2", "Music", "two.mp3", 1),
            song("3", "u3", "Music", "three.mp3", 1),
            song("4", "u4", "Music", "four.mp3", 1),
        )
        val book = PlayCountBook()
        book.record(songs[1], 10)
        book.record(songs[1], 20)
        book.record(songs[2], 30)
        book.record(songs[0], 5)
        book.record(songs[0], 40)

        val ranked = book.mostReplayed(songs, limit = 4)
        assertEquals(listOf("1", "2", "3", "4"), ranked.map { it.id })
        assertEquals(2, book.countFor(songs[0]))
        assertEquals(2, book.countFor(songs[1]))
        assertEquals(1, book.countFor(songs[2]))
        assertEquals(0, book.countFor(songs[3]))

        val fresh = PlayCountBook().mostReplayed(songs, limit = 3)
        assertEquals(3, fresh.size)
        assertEquals(0, PlayCountBook().countFor(songs[0]))
    }

    @Test
    fun corruptPlayCountFileDoesNotCrash() {
        assertEquals(0, PlayCountBook.decode(null).countFor(song("1", "u", "Music", "a.mp3", 1)))
        assertEquals(0, PlayCountBook.decode("{nope").snapshot().size)
    }

    private fun song(id: String, uri: String, folder: String, filename: String, size: Long) = Song(
        id = id,
        uri = uri,
        title = filename,
        artist = "Artist",
        album = "",
        albumArtist = "",
        filename = filename,
        folderKey = folder,
        folderName = folder.substringAfterLast('/'),
        sizeBytes = size,
    )
}
