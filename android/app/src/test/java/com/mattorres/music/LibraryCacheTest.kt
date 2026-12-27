package com.mattorres.music

import com.mattorres.music.data.LibraryCacheFiles
import com.mattorres.music.data.LibraryCatalog
import com.mattorres.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCacheTest {
    @Test
    fun catalogSurvivesARestartWithQuotedTitlesAndSubfolders() {
        val songs = listOf(
            song(
                id = "saf:content://tree/Music%20Number%20two/a.mp3",
                title = "Got \"Me\" Singing",
                folderKey = "Music Number two",
                folderName = "Music Number two",
            ),
            song(
                id = "ms:42",
                title = "Collider",
                folderKey = "Music/Music Number two",
                folderName = "Music Number two",
            ),
        )
        val restored = LibraryCatalog.decode(LibraryCatalog.encode(songs))
        assertEquals(2, restored.size)
        assertEquals(songs[0].id, restored[0].id)
        assertEquals("Got \"Me\" Singing", restored[0].title)
        assertEquals("Music Number two", restored[0].folderName)
        assertEquals("ms:42", restored[1].id)
        assertEquals("Music/Music Number two", restored[1].folderKey)
        assertEquals(180_000L, restored[1].durationMs)
    }

    @Test
    fun corruptCatalogDoesNotWipeTheParser() {
        assertTrue(LibraryCatalog.decode(null).isEmpty())
        assertTrue(LibraryCatalog.decode("{not json").isEmpty())
        assertTrue(LibraryCatalog.decode("{\"v\":1,\"songs\":[]}").isEmpty())
    }

    @Test
    fun v10StillReadsTheV9LibraryCache() {
        assertEquals("library-v10.json", LibraryCacheFiles.CURRENT)
        assertEquals(listOf("library-v10.json", "library-v9.json"), LibraryCacheFiles.LOAD_ORDER)
    }

    private fun song(id: String, title: String, folderKey: String, folderName: String) = Song(
        id = id,
        uri = "content://song/$id",
        title = title,
        artist = "Jaafar Jackson",
        album = "Number two",
        albumArtist = "",
        filename = "$title.mp3",
        folderKey = folderKey,
        folderName = folderName,
        durationMs = 180_000,
        sizeBytes = 4_200_000,
        addedAt = 1_700_000_000_000,
    )
}
