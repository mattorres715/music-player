package com.mattorres.music.ui

import android.net.Uri
import kotlin.math.abs

/**
 * How many song-row columns fit. Each column needs at least 340dp so a title
 * never collapses to a letter. Narrow, phone, and split-screen panes stay at 1.
 */
fun songColumnCount(widthDp: Float): Int {
    if (widthDp <= 0f) return 1
    return (widthDp / 340f).toInt().coerceIn(1, 3)
}

/**
 * Width of one Quick picks page. A single narrow column is 88% of the pane so
 * the next page peeks in, matching YouTube Music. Wide panes that fit real
 * columns, and a lone page, use the full width.
 */
fun quickPickPageWidth(widthDp: Float, pageCount: Int): Float {
    if (pageCount <= 1 || songColumnCount(widthDp) > 1) return widthDp
    return widthDp * 0.88f
}

fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

fun formatBytes(n: Long): String {
    if (n <= 0L) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = n.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index += 1
    }
    val number = if (value >= 10 || index == 0) "%.0f".format(value) else "%.1f".format(value)
    return "$number ${units[index]}"
}

fun folderCaption(uri: String): String {
    val decoded = Uri.decode(uri.substringAfterLast('/')).substringAfter(':').trim('/')
    return decoded.substringAfterLast('/').ifBlank { decoded.ifBlank { "Folder" } }
}

fun hueOf(seed: String): Float {
    var hash = 2166136261u
    for (char in seed) {
        hash = hash xor char.code.toUInt()
        hash *= 16777619u
    }
    return (hash % 360u).toFloat()
}

/** Warm fallback when a track has no embedded art to sample. */
fun fallbackAccent(seed: String): androidx.compose.ui.graphics.Color {
    if (seed.isBlank()) return androidx.compose.ui.graphics.Color(0xFF4A1520)
    val hue = hueOf(seed)
    val mixed = (hue * 0.22f + 352f * 0.78f) % 360f
    return hsl(mixed, 0.55f, 0.16f)
}

fun hsl(h: Float, s: Float, l: Float): androidx.compose.ui.graphics.Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val hp = (h % 360f) / 60f
    val x = c * (1f - abs(hp % 2f - 1f))
    val (r, g, b) = when {
        hp < 1f -> Triple(c, x, 0f)
        hp < 2f -> Triple(x, c, 0f)
        hp < 3f -> Triple(0f, c, x)
        hp < 4f -> Triple(0f, x, c)
        hp < 5f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = l - c / 2f
    return androidx.compose.ui.graphics.Color(r + m, g + m, b + m)
}
