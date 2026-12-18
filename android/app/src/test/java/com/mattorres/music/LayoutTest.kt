package com.mattorres.music

import com.mattorres.music.ui.quickPickPageWidth
import com.mattorres.music.ui.songColumnCount
import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutTest {
    @Test
    fun narrowSplitScreenKeepsOneWideQuickPickColumn() {
        listOf(320f, 360f, 411f, 599f, 679f).forEach { width ->
            assertEquals(width.toString(), 1, songColumnCount(width))
            assertEquals(width * 0.88f, quickPickPageWidth(width, 2), 0.01f)
        }
    }

    @Test
    fun widePanesOnlyAddColumnsThatStayReadable() {
        assertEquals(2, songColumnCount(680f))
        assertEquals(2, songColumnCount(900f))
        assertEquals(3, songColumnCount(1100f))
        assertEquals(800f, quickPickPageWidth(800f, 3), 0.01f)
    }

    @Test
    fun aSinglePageUsesTheFullWidth() {
        assertEquals(360f, quickPickPageWidth(360f, 1), 0.01f)
    }
}
