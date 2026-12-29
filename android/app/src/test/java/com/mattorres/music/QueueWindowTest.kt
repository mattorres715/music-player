package com.mattorres.music

import com.mattorres.music.data.SafeCollections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class QueueWindowTest {
    @Test
    fun v11EmptyPlayerFormulaThrowsIllegalCapacityMinusOne() {
        // ExoPlayer reports currentMediaItemIndex 0 when the timeline is empty.
        val start = 0 + 1
        val end = minOf(0, start + 100)
        try {
            ArrayList<Any>(end - start)
            fail("v11 ArrayList(end - start) must throw on an empty player")
        } catch (error: IllegalArgumentException) {
            assertEquals("Illegal Capacity: -1", error.message)
        }
    }

    @Test
    fun emptyPlayerNeverBuildsANegativeQueueCapacity() {
        val capacity = SafeCollections.upcomingCapacity(currentIndex = 0, mediaItemCount = 0)
        assertEquals(0, capacity)
        val queue = SafeCollections.arrayList<String>(capacity)
        assertTrue(queue.isEmpty())
        assertTrue(SafeCollections.upcomingRange(0, 0).isEmpty())
        assertTrue(SafeCollections.upcomingRange(-1, 0).isEmpty())
        assertTrue(SafeCollections.arrayList<String>(-1).isEmpty())
        ArrayList<String>(SafeCollections.capacity(-1))
    }

    @Test
    fun missingColumnIndexAndEmptySizesStayNonNegative() {
        assertEquals(-1, SafeCollections.columnOrMissing(-1))
        assertEquals(0, SafeCollections.capacity(-1))
        assertEquals(0, SafeCollections.hashMapCapacity(-1))
        assertEquals(0, SafeCollections.boundedIndex(-1, 0))
        assertEquals(2, SafeCollections.boundedIndex(4, 3))
        HashMap<String, String>(SafeCollections.hashMapCapacity(-1))
        ArrayList<String>(SafeCollections.capacity(0 - 1))
    }

    @Test
    fun upcomingQueueStartsAfterTheCurrentTrack() {
        assertEquals(1 until 4, SafeCollections.upcomingRange(currentIndex = 0, mediaItemCount = 4))
        assertEquals(3, SafeCollections.upcomingCapacity(0, 4))
        assertTrue(SafeCollections.upcomingRange(currentIndex = 3, mediaItemCount = 4).isEmpty())
        assertEquals(0, SafeCollections.upcomingCapacity(3, 4))
        assertEquals(2 until 5, SafeCollections.upcomingRange(currentIndex = 1, mediaItemCount = 5, limit = 3))
    }
}
