package com.mattorres.music

import com.mattorres.music.data.ArtistNames
import com.mattorres.music.data.LibraryIndex
import com.mattorres.music.data.Song
import com.mattorres.music.data.TitleCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistGroupingTest {
    @Test
    fun groupsMixedCaseAndFeatCreditsUnderThePrimaryArtist() {
        assertEquals("Trey Songz", ArtistNames.primaryArtist("Trey Songz ft. Mila J"))
        assertEquals("TREY SONGZ", ArtistNames.primaryArtist("TREY SONGZ feat. Mila J"))
        assertEquals("trey songz", ArtistNames.primaryArtist("  trey songz featuring Mila J "))
        assertEquals("trey songz", ArtistNames.groupId("Trey Songz ft. Mila J"))
        assertEquals("trey songz", ArtistNames.groupId("TREY SONGZ"))
        assertEquals("Tyler, The Creator", ArtistNames.primaryArtist("Tyler, The Creator"))
        assertEquals("Hall & Oates", ArtistNames.primaryArtist("Hall & Oates"))
        assertEquals("X Ambassadors", ArtistNames.primaryArtist("X Ambassadors, Tom Morello"))
        assertEquals("Unknown artist", ArtistNames.primaryArtist("Unknown artist"))
        assertEquals("Unknown artist", ArtistNames.primaryArtist("<unknown>"))
    }

    @Test
    fun filenameFallbackReadsArtistTitleAndTitleFeatArtist() {
        val arctic = TitleCleaner.displayFields(
            "Stop The World",
            "Unknown artist",
            "",
            "Arctic Monkeys - Stop The World I Wanna Get Off With You.mp3",
        )
        assertEquals("Arctic Monkeys", arctic.artist)
        assertEquals("Stop The World", arctic.title)

        val sixlack = TitleCleaner.displayFields(
            "East Atlanta Love Letter",
            "",
            "",
            "6lack - East Atlanta Love Letter.mp3",
        )
        assertEquals("6lack", sixlack.artist)

        val numbered = TitleCleaner.displayFields(
            "Disrespectful",
            "Unknown artist",
            "",
            "05 Disrespectful - Trey Songz ft. Mila J.mp3",
        )
        assertEquals("Trey Songz ft. Mila J", numbered.artist)
        assertEquals("Disrespectful", numbered.title)

        val tagged = TitleCleaner.displayFields(
            "Disrespectful",
            "Trey Songz ft. Mila J",
            "",
            "05 Disrespectful - Trey Songz ft. Mila J.mp3",
        )
        assertEquals("Trey Songz ft. Mila J", tagged.artist)
    }

    @Test
    fun albumArtistFillsInWhenTrackArtistIsMissing() {
        val fields = TitleCleaner.displayFields(
            "East Atlanta Love Letter",
            "Unknown artist",
            "",
            "track.mp3",
            albumArtist = "6lack",
        )
        assertEquals("6lack", fields.artist)
    }

    @Test
    fun libraryIndexMergesArtistsAcrossFoldersAndKeepsUnknownLast() {
        val songs = listOf(
            song("1", "Trey Songz ft. Mila J", "Music/A", "a.mp3"),
            song("2", "TREY SONGZ", "Music/B", "b.mp3"),
            song("3", "Unknown artist", "Music/C", "Arctic Monkeys - Do I Wanna Know.mp3", title = "Do I Wanna Know"),
            song("4", "", "Music/C", "05 Disrespectful - Trey Songz ft. Mila J.mp3", title = "Disrespectful"),
            song("5", "Unknown artist", "Music/D", "mystery.mp3", title = "Mystery"),
        )
        val index = LibraryIndex.build(songs, true)
        val trey = index.artistList.first { it.name.equals("Trey Songz", ignoreCase = true) }
        assertEquals(3, trey.songIds.size)
        assertTrue(index.artistList.any { it.name == "Arctic Monkeys" })
        assertEquals("Unknown artist", index.artistList.last().name)
        assertEquals("Trey Songz ft. Mila J", index.show(songs[0]).artist)
        assertEquals(1, index.search("Mila").artists.size)
        assertTrue(index.artistList.first().songIds.size >= index.artistList[1].songIds.size)
    }

    private fun song(
        id: String,
        artist: String,
        folder: String,
        filename: String,
        title: String = "Track $id",
    ) = Song(
        id = id,
        uri = "content://$id",
        title = title,
        artist = artist,
        album = "",
        albumArtist = "",
        filename = filename,
        folderKey = folder,
        folderName = folder.substringAfterLast('/'),
    )
}
