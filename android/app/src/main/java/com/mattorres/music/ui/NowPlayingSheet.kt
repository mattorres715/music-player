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
import kotlin.math.roundToInt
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
) {
    val scope = rememberCoroutineScope()
    var heightPx by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(wanted) {
        if (wanted) {
            sheet.visible = true
            sheet.progress.animateTo(1f, SheetSpring)
        } else if (sheet.visible) {
            sheet.progress.animateTo(0f, SheetSpring)
            sheet.visible = false
        }
    }

    PredictiveBackHandler(enabled = sheet.visible && sheet.progress.value > 0.02f) { events ->
        try {
            events.collect { event ->
                sheet.dragging = true
                sheet.progress.snapTo((1f - event.progress).coerceIn(0f, 1f))
            }
            sheet.dragging = false
            vm.npOpen = false
            sheet.progress.animateTo(0f, SheetSpring)
            sheet.visible = false
        } catch (cancelled: CancellationException) {
            sheet.dragging = false
            sheet.progress.animateTo(1f, SheetSpring)
            throw cancelled
        }
    }

    if (!sheet.visible && sheet.progress.value <= 0.001f) return

    val progress = sheet.progress.value
    val dismiss: () -> Unit = {
        vm.npOpen = false
    }

    fun settle(velocityY: Float) {
        scope.launch {
            sheet.dragging = false
            val collapse = sheet.progress.value <= 0.72f || velocityY > 1400f
            if (collapse) {
                vm.npOpen = false
                sheet.progress.animateTo(0f, SheetSpring)
                sheet.visible = false
            } else {
                sheet.progress.animateTo(1f, SheetSpring)
            }
        }
    }

    val nested = remember(heightPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!sheet.dragging && sheet.progress.value >= 0.999f) return Offset.Zero
                if (available.y < 0f && sheet.progress.value < 1f) {
                    sheet.dragging = true
                    val next = (sheet.progress.value - available.y / heightPx).coerceIn(0f, 1f)
                    scope.launch { sheet.progress.snapTo(next) }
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
                    val next = (sheet.progress.value - available.y / heightPx).coerceIn(0f, 1f)
                    scope.launch { sheet.progress.snapTo(next) }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (sheet.dragging || sheet.progress.value < 0.999f) {
                    settle(available.y)
                    return available
                }
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .nestedScroll(nested),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .offset {
                    IntOffset(0, ((1f - progress) * heightPx).roundToInt())
                }
                .graphicsLayer {
                    val radius = (1f - progress) * 18.dp.toPx()
                    shape = RoundedCornerShape(topStart = radius, topEnd = radius)
                    clip = progress < 0.999f
                }
                .clip(RoundedCornerShape(topStart = ((1f - progress) * 18f).dp, topEnd = ((1f - progress) * 18f).dp))
                .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) },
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
                    val next = (sheet.progress.value - dragAmount / heightPx).coerceIn(0f, 1f)
                    scope.launch { sheet.progress.snapTo(next) }
                },
                onSheetDragEnd = { velocity -> settle(velocity) },
            )
        }
    }
}

@Composable
fun Modifier.nowPlayingBackdrop(progress: Float): Modifier {
    val scale = 1f - 0.05f * progress
    val radius = (progress * 18f).dp
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
            shape = RoundedCornerShape(radius)
            clip = progress > 0.01f
        }
}

@Composable
fun NowPlayingScrim(progress: Float, modifier: Modifier = Modifier) {
    if (progress <= 0.001f) return
    Box(modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f * progress)))
}
