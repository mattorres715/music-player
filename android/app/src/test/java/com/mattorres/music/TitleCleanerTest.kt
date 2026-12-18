package com.mattorres.music

import com.mattorres.music.data.LibraryIndex
import com.mattorres.music.data.Song
import com.mattorres.music.data.TitleCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleCleanerTest {
    @Test
    fun stripsYoutubeAndBracketNoiseButKeepsFeatRemixAndLive() {
        assertEquals("Drake feat. James Fauntleroy", TitleCleaner.cleanTrackText("Drake feat. James Fauntleroy - YouTube"))
        assertEquals("If I Was Your Man", TitleCleaner.cleanTrackText("If I Was Your Man - YouTube"))
        assertEquals("Siempre Me Quedara", TitleCleaner.cleanTrackText("Siempre Me Quedara - YouTube - YouTube"))
        assertEquals("Ne-Yo So Sick", TitleCleaner.cleanTrackText("Ne-Yo So Sick [lyrics]"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song (Official Audio)"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song (official audio)"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song (Audio)"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song (Official Video)"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song (Official Music Video)"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song (Lyrics)"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song (Lyric Video)"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song [Official Audio]"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song (HD)"))
        assertEquals("Song", TitleCleaner.cleanTrackText("Song (Visualizer)"))
        assertEquals("Song (feat. X)", TitleCleaner.cleanTrackText("Song (feat. X)"))
        assertEquals("Song (Remix)", TitleCleaner.cleanTrackText("Song (Remix)"))
        assertEquals("Song (Live)", TitleCleaner.cleanTrackText("Song (Live)"))
        assertEquals("Got Me Singing", TitleCleaner.cleanTrackText("_Got Me Singing_"))
        assertEquals("Got Me Singing", TitleCleaner.cleanTrackText("_Got_Me_Singing_"))
        assertEquals("Got Me Singing", TitleCleaner.cleanTrackText("_Got Me Singing_ - YouTube"))
        assertEquals("20260929_152346", TitleCleaner.cleanTrackText("20260929_152346"))
    }

    @Test
    fun usesArtistTitleOnlyWhenArtistIsMissing() {
        val fromName = TitleCleaner.displayFields(
            "Jon Bellion - Overwhelming - YouTube",
            "Unknown artist",
            "",
            "Jon Bellion - Overwhelming - YouTube.mp3",
        )
        assertEquals("Jon Bellion", fromName.artist)
        assertEquals("Overwhelming", fromName.title)

        val fromFile = TitleCleaner.displayFields(
            "Overwhelming (Live)",
            "",
            "",
            "Jon Bellion - Overwhelming - YouTube.mp3",
        )
        assertEquals("Jon Bellion", fromFile.artist)
        assertEquals("Overwhelming (Live)", fromFile.title)

        val noSplit = TitleCleaner.displayFields(
            "Ne-Yo So Sick [lyrics]",
            "Unknown artist",
            "",
            "Ne-Yo So Sick [lyrics].mp3",
        )
        assertEquals("Unknown artist", noSplit.artist)
        assertEquals("Ne-Yo So Sick", noSplit.title)

        val feat = TitleCleaner.displayFields(
            "Drake feat. James Fauntleroy - YouTube",
            "Unknown artist",
            "",
            "Drake feat. James Fauntleroy - YouTube.mp3",
        )
        assertEquals("Drake feat. James Fauntleroy", feat.title)
        assertEquals("Unknown artist", feat.artist)

        val known = TitleCleaner.displayFields(
            "Overwhelming - YouTube",
            "Jon Bellion",
            "",
            "something.mp3",
        )
        assertEquals("Jon Bellion", known.artist)
        assertEquals("Overwhelming", known.title)

        val junkTitle = TitleCleaner.displayFields(
            "YouTube",
            "Drake feat. James Fauntleroy",
            "",
            "Drake feat. James Fauntleroy - YouTube.mp3",
        )
        assertEquals("Drake feat. James Fauntleroy", junkTitle.title)
        assertEquals("Drake feat. James Fauntleroy", junkTitle.artist)

        val repeated = TitleCleaner.displayFields(
            "YouTube - YouTube",
            "Siempre Me Quedara",
            "",
            "Siempre Me Quedara - YouTube - YouTube.mp3",
        )
        assertEquals("Siempre Me Quedara", repeated.title)

        val off = TitleCleaner.displayFields(
            "If I Was Your Man - YouTube",
            "Unknown artist",
            "",
            "If I Was Your Man - YouTube.mp3",
            clean = false,
        )
        assertEquals("If I Was Your Man - YouTube", off.title)
        assertEquals("Unknown artist", off.artist)

        val wrapped = TitleCleaner.displayFields(
            "_Got Me Singing_",
            "Jaafar Jackson",
            "",
            "_Got Me Singing_.mp3",
        )
        assertEquals("Got Me Singing", wrapped.title)
        assertEquals("Jaafar Jackson", wrapped.artist)

        val unknownTag = TitleCleaner.displayFields(
            "Jaafar Jackson - Got Me Singing",
            "<unknown>",
            "",
            "Jaafar Jackson - Got Me Singing.mp3",
        )
        assertEquals("Jaafar Jackson", unknownTag.artist)
        assertEquals("Got Me Singing", unknownTag.title)

        val underscoredFile = TitleCleaner.displayFields(
            "Jaafar_Jackson_-_Got_Me_Singing",
            "<unknown>",
            "",
            "Jaafar_Jackson_-_Got_Me_Singing.mp3",
        )
        assertEquals("Jaafar Jackson", underscoredFile.artist)
        assertEquals("Got Me Singing", underscoredFile.title)
    }

    @Test
    fun searchMatchesCleanedTitleAndOriginalText() {
        val songs = listOf(
            Song(
                id = "1",
                uri = "content://song/1",
                title = "Jon Bellion - Overwhelming - YouTube",
                artist = "Unknown artist",
                album = "Music Number two",
                albumArtist = "",
                filename = "Jon Bellion - Overwhelming - YouTube.mp3",
                folderKey = "Music",
                folderName = "Music",
                addedAt = 1,
            ),
        )
        val index = LibraryIndex.build(songs, true)
        assertTrue(index.artistList.any { it.name == "Jon Bellion" })
        assertEquals("Jon Bellion - Overwhelming - YouTube", index.byId.getValue("1").title)
        assertEquals(1, index.search("Overwhelming").songs.size)
        assertEquals(1, index.search("YouTube").songs.size)
        assertEquals(1, index.search("Bellion").songs.size)
    }

    @Test
    fun mediaStorePlaceholdersCountAsMissingArtists() {
        assertEquals("Unknown artist", TitleCleaner.canonicalArtist("<unknown>"))
        assertEquals("Unknown artist", TitleCleaner.canonicalArtist(" unknown artist "))
        assertEquals("Adele", TitleCleaner.canonicalArtist("Adele"))
        assertEquals("", TitleCleaner.canonicalAlbum("<unknown>"))
        assertNull(TitleCleaner.splitArtistTitle("Just A Title"))
    }

    @Test
    fun foldersGroupSubfolders() {
        val songs = listOf(
            song("a", "Music/Rock", "Rock"),
            song("b", "Music/Rock", "Rock"),
            song("c", "Music", "Music"),
        )
        val index = LibraryIndex.build(songs, true)
        val rock = index.folders.first { it.name == "Rock" }
        assertEquals(listOf("a", "b").sorted(), rock.songIds.sorted())
        assertEquals(1, index.folders.first { it.key == "Music" }.songIds.size)
    }

    private fun song(id: String, folderKey: String, folderName: String) = Song(
        id = id,
        uri = "content://$id",
        title = "Track $id",
        artist = "Artist",
        album = "Album",
        albumArtist = "",
        filename = "Track $id.mp3",
        folderKey = folderKey,
        folderName = folderName,
    )
}
