package com.mattorres.music.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg = Color(0xFF030303)
val Elev = Color(0xFF212121)
val Dim = Color(0xFFAAAAAA)
val Faint = Color(0xFF717171)
val YtRed = Color(0xFFFF0000)
val Sheet = Color(0xFF282828)

private val Scheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color(0xFF111111),
    secondary = YtRed,
    background = Bg,
    surface = Bg,
    surfaceContainer = Elev,
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Dim,
)

@Composable
fun MusicTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Typography(), content = content)
}
