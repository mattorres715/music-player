package com.mattorres.music.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer

internal val TilePressDown = tween<Float>(durationMillis = 110, easing = FastOutSlowInEasing)
internal val TilePressUp = spring<Float>(dampingRatio = 0.72f, stiffness = 900f)
internal val SheetSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 360f)
internal val SheetTween = tween<Float>(durationMillis = 320, easing = FastOutSlowInEasing)

/**
 * YouTube Music-style tile press: snap down to 95% with a light scrim, then
 * spring back. Song rows should keep [songRowPress] instead of shrinking.
 */
@Composable
fun Modifier.pressableTile(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.95f else 1f,
        animationSpec = if (pressed) TilePressDown else TilePressUp,
        label = "tileScale",
    )
    val scrim by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.16f else 0f,
        animationSpec = if (pressed) TilePressDown else TilePressUp,
        label = "tileScrim",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
        )
        .drawWithContent {
            drawContent()
            if (scrim > 0f) drawRect(Color.Black.copy(alpha = scrim))
        }
}

/** Crisp Material ripple plus a light press darken for song list rows. */
@Composable
fun Modifier.songRowPress(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scrim by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.10f else 0f,
        animationSpec = tween(90, easing = FastOutSlowInEasing),
        label = "rowScrim",
    )
    return this
        .clickable(
            enabled = enabled,
            interactionSource = interaction,
            indication = ripple(),
            onClick = onClick,
        )
        .drawWithContent {
            drawContent()
            if (scrim > 0f) drawRect(Color.Black.copy(alpha = scrim))
        }
}

fun playCountLabel(count: Int): String? = when {
    count <= 0 -> null
    count == 1 -> "1 play"
    else -> "$count plays"
}
