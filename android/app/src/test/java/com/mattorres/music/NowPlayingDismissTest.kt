package com.mattorres.music

import com.mattorres.music.ui.MusicLayout
import com.mattorres.music.ui.NowPlayingDismissSource
import com.mattorres.music.ui.NowPlayingMotion
import com.mattorres.music.ui.resolveNowPlayingDismiss
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NowPlayingDismissTest {
    @Test
    fun foldedCoverScreenDismissesTheNarrowOverlay() {
        listOf(360f, 411f, 599f).forEach { width ->
            assertFalse(width.toString(), MusicLayout.nowPlayingWide(width))
            assertFalse(MusicLayout.sidePlayer(width, hasMedia = true))
            assertTrue(MusicLayout.overlayWanted(npOpen = true, hasMedia = true, windowWidthDp = width))
            NowPlayingDismissSource.entries.forEach { source ->
                val result = resolveNowPlayingDismiss(
                    windowWidthDp = width,
                    hasMedia = true,
                    npOpen = true,
                    source = source,
                    sheetProgress = 0.4f,
                    velocityY = 1800f,
                )
                assertTrue("$width $source", result.overlay)
                assertFalse("$width $source", result.twoPane)
                assertTrue("$width $source", result.collapsed)
                assertFalse("$width $source", result.npOpen)
            }
        }
    }

    @Test
    fun unfoldedInnerDisplayDismissesTheWideTwoPaneOverlay() {
        // Galaxy Z Fold inner display sits between the two-pane overlay and the
        // 840dp side-player breakpoint used on a tablet.
        listOf(728f, 780f, 832f).forEach { width ->
            assertTrue(width.toString(), MusicLayout.rail(width))
            assertTrue(MusicLayout.nowPlayingWide(width))
            assertFalse(MusicLayout.sidePlayer(width, hasMedia = true))
            assertTrue(MusicLayout.nowPlayingTwoPane(width, hasMedia = true))
            NowPlayingDismissSource.entries.forEach { source ->
                val result = resolveNowPlayingDismiss(
                    windowWidthDp = width,
                    hasMedia = true,
                    npOpen = true,
                    source = source,
                    sheetProgress = 0.35f,
                    velocityY = 1600f,
                )
                assertTrue("$width $source", result.overlay)
                assertTrue("$width $source", result.twoPane)
                assertTrue("$width $source", result.collapsed)
                assertFalse("$width $source", result.npOpen)
            }
        }
    }

    @Test
    fun swipeThatDoesNotPassTheThresholdKeepsNowPlayingOpen() {
        val result = resolveNowPlayingDismiss(
            windowWidthDp = 780f,
            hasMedia = true,
            npOpen = true,
            source = NowPlayingDismissSource.Swipe,
            sheetProgress = 0.9f,
            velocityY = 200f,
        )
        assertTrue(result.overlay)
        assertTrue(result.twoPane)
        assertFalse(result.collapsed)
        assertTrue(result.npOpen)
    }

    @Test
    fun tabletSidePaneHasNoOverlayToCollapse() {
        val result = resolveNowPlayingDismiss(
            windowWidthDp = 900f,
            hasMedia = true,
            npOpen = true,
            source = NowPlayingDismissSource.Arrow,
        )
        assertFalse(result.overlay)
        assertFalse(result.collapsed)
        assertTrue(MusicLayout.sidePlayer(900f, hasMedia = true))
    }

    @Test
    fun springOvershootNeverProducesInvalidSheetGeometry() {
        val samples = listOf(-0.08f, -0.001f, 0f, 0.5f, 1f, 1.003f, 1.08f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)
        samples.forEach { progress ->
            val corner = NowPlayingMotion.sheetCornerDp(progress)
            val backdrop = NowPlayingMotion.backdropCornerDp(progress)
            val scale = NowPlayingMotion.backdropScale(progress)
            val alpha = NowPlayingMotion.scrimAlpha(progress)
            val offset = NowPlayingMotion.sheetOffsetY(progress, heightPx = 0f)
            val dragged = NowPlayingMotion.dragProgress(progress, dragAmount = Float.NaN, heightPx = -12f)
            assertTrue("corner $progress", corner.isFinite() && corner >= 0f)
            assertTrue("backdrop $progress", backdrop.isFinite() && backdrop >= 0f)
            assertTrue("scale $progress", scale.isFinite() && scale in 0.9f..1f)
            assertTrue("alpha $progress", alpha.isFinite() && alpha in 0f..1f)
            assertTrue("offset $progress", offset >= 0)
            assertTrue("drag $progress", dragged.isFinite() && dragged in 0f..1f)
        }
        assertEquals(0f, NowPlayingMotion.coverEdgeDp(maxWidthDp = -4f, artCapDp = 320f), 0.01f)
        assertTrue(NowPlayingMotion.coverEdgeDp(800f, 420f) > 0f)
        assertEquals(0, NowPlayingMotion.sheetOffsetY(1.05f, 1200f))
        assertTrue(NowPlayingMotion.sheetCornerDp(1.05f) == 0f)
        assertTrue(NowPlayingMotion.backdropCornerDp(-0.04f) == 0f)
    }
}
