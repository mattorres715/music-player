package com.mattorres.music.ui

import kotlin.math.roundToInt

/**
 * Layout breakpoints and collapse math for Now Playing. Folded cover screens
 * stay single-pane; the unfolded inner display uses the two-pane overlay until
 * the window is wide enough for a persistent side player.
 */
object MusicLayout {
    const val RAIL_MIN_DP = 600f
    const val WIDE_NOW_PLAYING_MIN_DP = 720f
    const val SIDE_PLAYER_MIN_DP = 840f

    fun rail(windowWidthDp: Float): Boolean = finite(windowWidthDp) >= RAIL_MIN_DP

    fun sidePlayer(windowWidthDp: Float, hasMedia: Boolean): Boolean =
        hasMedia && finite(windowWidthDp) >= SIDE_PLAYER_MIN_DP

    fun overlayWanted(npOpen: Boolean, hasMedia: Boolean, windowWidthDp: Float): Boolean =
        npOpen && hasMedia && !sidePlayer(windowWidthDp, hasMedia)

    /** Mini-player tap always requests Now Playing when a track is loaded. */
    fun miniPlayerOpensNowPlaying(hasMedia: Boolean): Boolean = hasMedia

    fun afterMiniPlayerTap(npOpen: Boolean, hasMedia: Boolean): Boolean =
        if (miniPlayerOpensNowPlaying(hasMedia)) true else npOpen

    fun overlayAfterMiniPlayerTap(
        hasMedia: Boolean,
        windowWidthDp: Float,
        npOpen: Boolean = false,
    ): Boolean = overlayWanted(afterMiniPlayerTap(npOpen, hasMedia), hasMedia, windowWidthDp)

    fun nowPlayingWide(windowWidthDp: Float): Boolean =
        finite(windowWidthDp) >= WIDE_NOW_PLAYING_MIN_DP

    fun nowPlayingTwoPane(windowWidthDp: Float, hasMedia: Boolean, npOpen: Boolean = true): Boolean =
        overlayWanted(npOpen, hasMedia, windowWidthDp) && nowPlayingWide(windowWidthDp)

    fun contentWidthDp(windowWidthDp: Float, hasMedia: Boolean): Float {
        val window = finite(windowWidthDp).coerceAtLeast(0f)
        val rail = if (rail(window)) 80f else 0f
        val side = if (sidePlayer(window, hasMedia)) 400f else 0f
        return (window - rail - side).coerceAtLeast(0f)
    }

    private fun finite(value: Float): Float = if (value.isFinite()) value else 0f
}

/**
 * Sheet progress can overshoot when [SheetSpring] is underdamped. Every
 * graphicsLayer scale, corner radius, offset, padding, and alpha derived from
 * that progress is clamped so Compose never sees a negative, NaN, or infinite
 * value during open, collapse, swipe, or a fold/unfold resize.
 */
object NowPlayingMotion {
    const val CORNER_DP = 18f
    const val BACKDROP_SHRINK = 0.05f
    const val COLLAPSE_PROGRESS = 0.72f
    const val COLLAPSE_VELOCITY = 1400f
    const val BACK_ENABLE_PROGRESS = 0.02f

    fun clampProgress(progress: Float): Float {
        if (!progress.isFinite()) return 0f
        return progress.coerceIn(0f, 1f)
    }

    fun sheetCornerDp(progress: Float): Float =
        ((1f - clampProgress(progress)) * CORNER_DP).coerceAtLeast(0f)

    fun backdropCornerDp(progress: Float): Float =
        (clampProgress(progress) * CORNER_DP).coerceAtLeast(0f)

    fun backdropScale(progress: Float): Float =
        (1f - BACKDROP_SHRINK * clampProgress(progress)).coerceIn(0.9f, 1f)

    fun scrimAlpha(progress: Float): Float =
        (0.45f * clampProgress(progress)).coerceIn(0f, 1f)

    fun safeHeightPx(heightPx: Float): Float {
        if (!heightPx.isFinite()) return 1f
        return heightPx.coerceAtLeast(1f)
    }

    fun sheetOffsetY(progress: Float, heightPx: Float): Int {
        val offset = (1f - clampProgress(progress)) * safeHeightPx(heightPx)
        if (!offset.isFinite()) return 0
        return offset.roundToInt().coerceAtLeast(0)
    }

    fun dragProgress(progress: Float, dragAmount: Float, heightPx: Float): Float {
        if (!dragAmount.isFinite()) return clampProgress(progress)
        return clampProgress(clampProgress(progress) - dragAmount / safeHeightPx(heightPx))
    }

    fun shouldCollapse(progress: Float, velocityY: Float): Boolean {
        val velocity = if (velocityY.isFinite()) velocityY else 0f
        return clampProgress(progress) <= COLLAPSE_PROGRESS || velocity > COLLAPSE_VELOCITY
    }

    fun backHandlerEnabled(visible: Boolean, progress: Float): Boolean =
        visible && clampProgress(progress) > BACK_ENABLE_PROGRESS

    fun dismissKeepsOverlayUntilSettled(visible: Boolean, progress: Float): Boolean =
        visible || clampProgress(progress) > 0.001f

    /** Closed sheets must not keep a full-screen hit target over the mini-player. */
    fun overlayInteractive(wanted: Boolean, visible: Boolean, progress: Float): Boolean =
        (wanted || visible) && clampProgress(progress) > BACK_ENABLE_PROGRESS

    /** Cover art edge in dp. Never negative, even if the pane measures 0. */
    fun coverEdgeDp(maxWidthDp: Float, artCapDp: Float): Float {
        val width = if (maxWidthDp.isFinite()) maxWidthDp.coerceAtLeast(0f) else 0f
        val cap = if (artCapDp.isFinite()) artCapDp.coerceAtLeast(0f) else 0f
        return minOf(width * 0.94f, cap, 460f).coerceAtLeast(0f)
    }
}

enum class NowPlayingDismissSource { Arrow, Swipe, SystemBack }

data class NowPlayingDismissResult(
    val npOpen: Boolean,
    val collapsed: Boolean,
    val twoPane: Boolean,
    val overlay: Boolean,
)

/**
 * Arrow, swipe-down, and system Back all close the overlay the same way on
 * folded (narrow) and unfolded (wide two-pane) layouts. The side-pane tablet
 * layout has no overlay to collapse.
 */
fun resolveNowPlayingDismiss(
    windowWidthDp: Float,
    hasMedia: Boolean,
    npOpen: Boolean,
    source: NowPlayingDismissSource,
    sheetProgress: Float = 1f,
    velocityY: Float = 0f,
): NowPlayingDismissResult {
    val overlay = MusicLayout.overlayWanted(npOpen, hasMedia, windowWidthDp)
    val twoPane = MusicLayout.nowPlayingTwoPane(windowWidthDp, hasMedia, npOpen)
    if (!overlay) {
        return NowPlayingDismissResult(npOpen = npOpen, collapsed = false, twoPane = twoPane, overlay = false)
    }
    val collapsed = when (source) {
        NowPlayingDismissSource.Arrow, NowPlayingDismissSource.SystemBack -> true
        NowPlayingDismissSource.Swipe -> NowPlayingMotion.shouldCollapse(sheetProgress, velocityY)
    }
    return NowPlayingDismissResult(
        npOpen = if (collapsed) false else npOpen,
        collapsed = collapsed,
        twoPane = twoPane,
        overlay = true,
    )
}
