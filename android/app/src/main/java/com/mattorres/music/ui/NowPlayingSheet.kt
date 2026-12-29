package com.mattorres.music.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

class NowPlayingSheetState {
    val progress = Animatable(0f)
    var dragging by mutableStateOf(false)
        internal set
    var visible by mutableStateOf(false)
        internal set
}

@Composable
fun rememberNowPlayingSheetState(): NowPlayingSheetState = remember { NowPlayingSheetState() }

@Composable
fun NowPlayingOverlay(
    vm: PlayerViewModel,
    sheet: NowPlayingSheetState,
    wanted: Boolean,
    wide: Boolean,
    viewport: Dp,
    onMenu: () -> Unit,
    openRequest: Int = 0,
) {
    val scope = rememberCoroutineScope()
    var heightPx by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(wanted, openRequest) {
        try {
            if (wanted) {
                sheet.visible = true
                sheet.progress.animateTo(1f, SheetSpring)
            } else if (sheet.visible) {
                sheet.progress.animateTo(0f, SheetSpring)
                sheet.visible = false
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (!wanted) {
                runCatching { sheet.progress.snapTo(0f) }
                sheet.visible = false
            }
        }
    }

    PredictiveBackHandler(enabled = NowPlayingMotion.backHandlerEnabled(sheet.visible, sheet.progress.value)) { events ->
        try {
            events.collect { event ->
                sheet.dragging = true
                val back = if (event.progress.isFinite()) event.progress else 0f
                sheet.progress.snapTo(NowPlayingMotion.clampProgress(1f - back))
            }
            sheet.dragging = false
            vm.closeNowPlaying()
        } catch (cancelled: CancellationException) {
            sheet.dragging = false
            if (wanted && sheet.visible) {
                runCatching { sheet.progress.animateTo(1f, SheetSpring) }
            }
            throw cancelled
        }
    }

    if (!NowPlayingMotion.dismissKeepsOverlayUntilSettled(sheet.visible, sheet.progress.value)) return

    val progress = NowPlayingMotion.clampProgress(sheet.progress.value)
    val dismiss: () -> Unit = {
        vm.closeNowPlaying()
    }

    fun settle(velocityY: Float) {
        scope.launch {
            sheet.dragging = false
            if (NowPlayingMotion.shouldCollapse(sheet.progress.value, velocityY)) {
                vm.closeNowPlaying()
            } else if (wanted) {
                runCatching { sheet.progress.animateTo(1f, SheetSpring) }
            }
        }
    }

    val nested = remember(heightPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!sheet.dragging && NowPlayingMotion.clampProgress(sheet.progress.value) >= 0.999f) {
                    return Offset.Zero
                }
                if (available.y < 0f && NowPlayingMotion.clampProgress(sheet.progress.value) < 1f) {
                    sheet.dragging = true
                    val next = NowPlayingMotion.dragProgress(sheet.progress.value, available.y, heightPx)
                    scope.launch { runCatching { sheet.progress.snapTo(next) } }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y > 0f) {
                    sheet.dragging = true
                    val next = NowPlayingMotion.dragProgress(sheet.progress.value, available.y, heightPx)
                    scope.launch { runCatching { sheet.progress.snapTo(next) } }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (sheet.dragging || NowPlayingMotion.clampProgress(sheet.progress.value) < 0.999f) {
                    settle(available.y)
                    return available
                }
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }

    val corner = NowPlayingMotion.sheetCornerDp(progress).dp
    val interactive = NowPlayingMotion.overlayInteractive(wanted, sheet.visible, progress)
    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .then(if (interactive) Modifier.nestedScroll(nested) else Modifier),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .offset {
                    IntOffset(0, NowPlayingMotion.sheetOffsetY(progress, heightPx))
                }
                .graphicsLayer {
                    val radius = NowPlayingMotion.sheetCornerDp(progress) * this.density
                    val safeRadius = if (radius.isFinite()) radius.coerceAtLeast(0f) else 0f
                    shape = RoundedCornerShape(topStart = safeRadius, topEnd = safeRadius)
                    clip = progress < 0.999f
                }
                .clip(RoundedCornerShape(topStart = corner, topEnd = corner))
                .onSizeChanged { size ->
                    heightPx = NowPlayingMotion.safeHeightPx(size.height.toFloat())
                },
        ) {
            NowPlaying(
                vm = vm,
                wide = wide,
                side = false,
                viewport = viewport,
                onClose = dismiss,
                onMenu = onMenu,
                onSheetDrag = { dragAmount ->
                    sheet.dragging = true
                    val next = NowPlayingMotion.dragProgress(sheet.progress.value, dragAmount, heightPx)
                    scope.launch { runCatching { sheet.progress.snapTo(next) } }
                },
                onSheetDragEnd = { velocity -> settle(velocity) },
            )
        }
    }
}

@Composable
fun Modifier.nowPlayingBackdrop(progress: Float): Modifier {
    val clamped = NowPlayingMotion.clampProgress(progress)
    val scale = NowPlayingMotion.backdropScale(clamped)
    val radius = NowPlayingMotion.backdropCornerDp(clamped).dp
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            shape = RoundedCornerShape(radius)
            clip = clamped > 0.01f
        }
}

@Composable
fun NowPlayingScrim(progress: Float, modifier: Modifier = Modifier) {
    val alpha = NowPlayingMotion.scrimAlpha(progress)
    if (alpha <= 0.001f) return
    Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = alpha)))
}
