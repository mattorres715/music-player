package com.mattorres.music.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Pure white. Primary titles, body text, and icons. */
val Ink = Color(0xFFFFFFFF)

/** Secondary artist and subtitle text. */
val Muted = Color(0xFFB3B3B3)

/** Slightly dimmer meta text (durations, hints, inactive tabs). */
val Dim = Color(0xFFAAAAAA)

val Faint = Color(0xFF8A8A8A)
val YtRed = Color(0xFFFF0000)

/** Page background. */
val Bg = Color(0xFF0F0F0F)

/** Raised cards, mini-player, chips. */
val Elev = Color(0xFF1A1A1A)

/** Sheets, high surface, selected chips. */
val Sheet = Color(0xFF262626)

val SurfaceLow = Color(0xFF0F0F0F)
val SurfaceHigh = Color(0xFF262626)
val Track = Color(0xFF3A3A3A)
val OnPlay = Color(0xFF111111)

private val Scheme = darkColorScheme(
    primary = Ink,
    onPrimary = OnPlay,
    primaryContainer = SurfaceHigh,
    onPrimaryContainer = Ink,
    inversePrimary = YtRed,
    secondary = YtRed,
    onSecondary = Ink,
    secondaryContainer = Color(0xFF3D0000),
    onSecondaryContainer = Ink,
    tertiary = Muted,
    onTertiary = OnPlay,
    tertiaryContainer = Elev,
    onTertiaryContainer = Ink,
    background = Bg,
    onBackground = Ink,
    surface = Bg,
    onSurface = Ink,
    surfaceVariant = SurfaceHigh,
    onSurfaceVariant = Muted,
    surfaceTint = Color.Transparent,
    inverseSurface = Ink,
    inverseOnSurface = OnPlay,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Track,
    outlineVariant = SurfaceHigh,
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3A3A3A),
    surfaceDim = Color(0xFF0A0A0A),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = SurfaceLow,
    surfaceContainer = Elev,
    surfaceContainerHigh = Color(0xFF222222),
    surfaceContainerHighest = SurfaceHigh,
)

private val Type = Typography(
    displayLarge = TextStyle(color = Ink, fontSize = 57.sp, fontWeight = FontWeight.Bold),
    displayMedium = TextStyle(color = Ink, fontSize = 45.sp, fontWeight = FontWeight.Bold),
    displaySmall = TextStyle(color = Ink, fontSize = 36.sp, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(color = Ink, fontSize = 32.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(color = Ink, fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun MusicTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type) {
        CompositionLocalProvider(LocalContentColor provides Ink) {
            content()
        }
    }
}
