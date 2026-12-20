package com.mattorres.music

import com.mattorres.music.data.AudioTags
import com.mattorres.music.data.ScanSupport
import com.mattorres.music.data.Song
import com.mattorres.music.data.TimedCall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanSupportTest {
    @Test
    fun musicSubfoldersAndUntaggedDownloadsStayInTheLibrary() {
        assertTrue(ScanSupport.keepMediaStoreTrack(true, "Download/", "track.mp3", "audio/mpeg"))
        assertTrue(
            ScanSupport.keepMediaStoreTrack(
                false,
                "Music/Music Number two/",
                "Jaafar_Jackson_-_Got_Me_Singing.mp3",
                "audio/mpeg",
            ),
        )
        assertFalse(ScanSupport.keepMediaStoreTrack(false, "Ringtones/", "alert.mp3", "audio/mpeg"))
        assertFalse(ScanSupport.keepMediaStoreTrack(true, "Music/", "cover.jpg", "image/jpeg"))
    }

    @Test
    fun oneCorruptOrThrowingFileDoesNotAbortTheScan() {
        val songs = listOf(
            folderSong("good-1", "one.mp3"),
            folderSong("bad", "broken.mp3"),
            folderSong("throws", "explode.mp3"),
            folderSong("good-2", "two.mp3"),
        )
        val enriched = ScanSupport.enrichAll(
            songs,
            fromFolder = { true },
            readTags = { song ->
                when (song.id) {
                    "bad" -> null
                    "throws" -> error("MediaMetadataRetriever died")
                    else -> AudioTags(title = "Title ${song.id}", artist = "Artist ${song.id}")
                }
            },
        )
        assertEquals(4, enriched.size)
        assertEquals("Title good-1", enriched[0].title)
        assertEquals("broken", enriched[1].title)
        assertEquals("explode", enriched[2].title)
        assertEquals("Title good-2", enriched[3].title)
        assertEquals("Artist good-2", enriched[3].artist)
    }

    @Test
    fun failedListingKeepsTheSavedCatalog() {
        val cached = listOf(folderSong("keep", "keep.mp3"))
        assertEquals(cached, ScanSupport.publishListing(cached, emptyList(), listingOk = false))
        assertEquals(emptyList<Song>(), ScanSupport.publishListing(cached, emptyList(), listingOk = true))
        val fresh = listOf(folderSong("new", "new.mp3"))
        assertEquals(fresh, ScanSupport.publishListing(cached, fresh, listingOk = true))
    }

    @Test
    fun hungMetadataReadTimesOutInsteadOfBlockingTheLibrary() {
        val started = System.currentTimeMillis()
        val tags = TimedCall.get(80) {
            Thread.sleep(2_000)
            AudioTags(title = "late")
        }
        val elapsed = System.currentTimeMillis() - started
        assertNull(tags)
        assertTrue("timeout took ${elapsed}ms", elapsed < 1_000)
        val ok = TimedCall.get(500) { AudioTags(title = "fast") }
        assertEquals("fast", ok?.title)
    }

    private fun folderSong(id: String, filename: String) = Song(
        id = id,
        uri = "content://folder/$filename",
        title = filename.substringBeforeLast('.'),
        artist = "Unknown artist",
        album = "",
        albumArtist = "",
        filename = filename,
        folderKey = "Music Number two",
        folderName = "Music Number two",
    )
}
