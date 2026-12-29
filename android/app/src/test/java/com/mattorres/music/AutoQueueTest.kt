package com.mattorres.music

import com.mattorres.music.data.ArtistNames
import com.mattorres.music.data.AutoQueue
import com.mattorres.music.data.QueueOrder
import com.mattorres.music.data.Song
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoQueueTest {
    @Test
    fun featuredCreditsOverlapTheGuestArtist() {
        assertEquals(listOf("Drake"), ArtistNames.featuredArtists("Aaliyah feat. Drake"))
        assertTrue(ArtistNames.artistsOverlap("Aaliyah feat. Drake", "Drake"))
        assertTrue(ArtistNames.artistsOverlap("Aaliyah feat. Drake", "Drake ft. Future"))
        assertTrue(ArtistNames.artistsOverlap("Aaliyah feat. Drake", "Aaliyah"))
        assertFalse(ArtistNames.artistsOverlap("Aaliyah feat. Drake", "Tank"))
    }

    @Test
    fun singleSongBuildsRelatedThenShuffledLibraryWithoutDuplicates() {
        val current = song("enough", "Enough Said", "Aaliyah feat. Drake", "Music/Hip-Hop & R&B")
        val sameArtist = song("rock", "Rock The Boat", "Aaliyah", "Music/Throwbacks")
        val featured = song("hotline", "Hotline Bling", "Drake", "Music/Dance & House")
        val sameFolder = song("folder", "Folder Cut", "Tank", "Music/Hip-Hop & R&B")
        val other = song("latin", "Danza", "Latin Artist", "Music/Latin")
        val library = listOf(current, sameArtist, featured, sameFolder, other)

        val plan = AutoQueue.build(
            context = listOf(current),
            startId = current.id,
            shuffle = false,
            library = library,
            random = Random(7),
        )

        assertEquals(current.id, plan.startSong?.id)
        assertTrue(plan.upcoming.isNotEmpty())
        assertFalse(plan.upcoming.any { it.id == current.id })
        assertEquals(plan.queue.map { it.id }.toSet().size, plan.queue.size)
        assertEquals(library.map { it.id }.toSet(), plan.queue.map { it.id }.toSet())

        val upcomingIds = plan.upcoming.map { it.id }
        val artistIds = setOf(sameArtist.id, featured.id)
        val artistEnd = upcomingIds.indexOfFirst { it !in artistIds }
        assertEquals(artistIds, upcomingIds.take(2).toSet())
        assertEquals(sameFolder.id, upcomingIds[2])
        assertEquals(other.id, upcomingIds[3])
        assertEquals(2, artistEnd)
    }

    @Test
    fun lastSongInAFolderStillQueuesRelatedTracks() {
        val first = song("a", "A", "Aaliyah", "Music/Hip-Hop & R&B")
        val last = song("b", "B", "Aaliyah feat. Drake", "Music/Hip-Hop & R&B")
        val related = song("c", "C", "Drake", "Music/Hip-Hop & R&B")
        val other = song("d", "D", "Tank", "Music/Latin")
        val folder = listOf(first, last)
        val library = folder + related + other

        val plan = AutoQueue.build(
            context = folder,
            startId = last.id,
            shuffle = false,
            library = library,
            random = Random(3),
        )

        assertEquals(last.id, plan.startSong?.id)
        assertTrue(plan.upcoming.isNotEmpty())
        assertFalse(plan.upcoming.any { it.id == last.id })
        assertEquals(plan.upcoming.map { it.id }.toSet().size, plan.upcoming.size)
        assertTrue(plan.upcoming.take(2).map { it.id }.toSet() == setOf(first.id, related.id))
        assertEquals(other.id, plan.upcoming.last().id)
    }

    @Test
    fun tappingTheMiddleOfAPlaylistKeepsTheRestInOrder() {
        val playlist = (1..5).map { song("p$it", "Track $it", "Artist $it", "Music/Party") }
        val extra = song("x", "Extra", "Other", "Music/Latin")
        val plan = AutoQueue.build(
            context = playlist,
            startId = "p2",
            shuffle = false,
            library = playlist + extra,
            random = Random(1),
        )
        assertEquals("p2", plan.startSong?.id)
        assertEquals(listOf("p3", "p4", "p5", "x"), plan.upcoming.map { it.id })
        assertEquals(1, plan.startIndex)
    }

    @Test
    fun libraryShuffleBuildsAFullShuffledUpcomingQueue() {
        val library = (1..8).map { song("s$it", "Song $it", "Artist $it", "Music/A") }
        val plan = AutoQueue.libraryShuffle(library, Random(11))
        assertEquals(library.size, plan.queue.size)
        assertEquals(0, plan.startIndex)
        assertEquals(library.map { it.id }.toSet(), plan.queue.map { it.id }.toSet())
        assertEquals(library.size - 1, plan.upcoming.size)
        assertFalse(plan.upcoming.any { it.id == plan.startSong?.id })
        assertEquals(plan.queue.map { it.id }.toSet().size, plan.queue.size)
        val ordered = AutoQueue.libraryShuffle(library, Random(11)).queue.map { it.id }
        val other = AutoQueue.libraryShuffle(library, Random(99)).queue.map { it.id }
        assertTrue(ordered != library.map { it.id } || other != library.map { it.id })
    }

    @Test
    fun shuffleAwareUpcomingFollowsPlaybackOrder() {
        val shuffleNext = mapOf(0 to 2, 2 to 3, 3 to 1, 1 to -1)
        val upcoming = QueueOrder.upcomingIndices(
            currentIndex = 0,
            mediaItemCount = 4,
            shuffleModeEnabled = true,
        ) { from -> shuffleNext[from] ?: -1 }
        assertEquals(listOf(2, 3, 1), upcoming)

        val sequential = QueueOrder.upcomingIndices(
            currentIndex = 1,
            mediaItemCount = 4,
            shuffleModeEnabled = false,
        ) { -1 }
        assertEquals(listOf(2, 3), sequential)
    }

    private fun song(id: String, title: String, artist: String, folder: String) = Song(
        id = id,
        uri = "content://$id",
        title = title,
        artist = artist,
        album = "",
        albumArtist = "",
        filename = "$id.mp3",
        folderKey = folder,
        folderName = folder.substringAfterLast('/'),
    )
}
