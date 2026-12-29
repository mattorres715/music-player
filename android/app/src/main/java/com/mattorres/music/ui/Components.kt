package com.mattorres.music.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattorres.music.data.DisplayFields
import com.mattorres.music.data.Song
import com.mattorres.music.playback.ArtworkLoader
import com.mattorres.music.ui.theme.Bg
import com.mattorres.music.ui.theme.Dim
import com.mattorres.music.ui.theme.Elev
import com.mattorres.music.ui.theme.Ink
import com.mattorres.music.ui.theme.Muted
import com.mattorres.music.ui.theme.YtRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Pane(
    val width: Dp,
    val pad: Dp,
    val albumCols: Int,
    val songCols: Int,
    val pickCols: Int,
    val wide: Boolean,
)

fun paneFor(contentWidth: Dp) = Pane(
    width = contentWidth,
    pad = if (contentWidth >= 700.dp) 24.dp else 16.dp,
    albumCols = when {
        contentWidth >= 1100.dp -> 6
        contentWidth >= 700.dp -> 4
        else -> 2
    },
    songCols = if (contentWidth >= 700.dp) 2 else 1,
    pickCols = when {
        contentWidth >= 1100.dp -> 2
        contentWidth >= 760.dp -> 2
        else -> 1
    },
    wide = contentWidth >= 700.dp,
)

@Composable
fun Cover(
    song: Song?,
    seed: String,
    modifier: Modifier = Modifier,
    corner: Dp = 6.dp,
    circle: Boolean = false,
    liked: Boolean = false,
    showEq: Boolean = false,
    monogram: Boolean = false,
    maxPx: Int = 256,
) {
    val shape = if (circle) CircleShape else RoundedCornerShape(corner)
    val context = LocalContext.current
    var image by remember(song?.id, maxPx) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(song?.id, song?.uri, song?.albumId, maxPx) {
        image = null
        val current = song ?: return@LaunchedEffect
        val bitmap = withContext(Dispatchers.IO) {
            ArtworkLoader.bitmap(context, current.id, current.uri, current.albumId, maxPx)
        }
        image = bitmap?.asImageBitmap()
    }
    val hue = hueOf(seed.ifBlank { "?" })
    Box(
        modifier.clip(shape).background(
            if (liked) Brush.linearGradient(listOf(Color(0xFFFF2D55), Color(0xFF6D0014)))
            else Brush.linearGradient(
                listOf(
                    hsl(hue, 0.62f, 0.46f),
                    hsl((hue + 32f) % 360f, 0.58f, 0.16f),
                ),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (liked) {
            Icon(Icons.Filled.Favorite, null, tint = Ink, modifier = Modifier.fillMaxSize(0.46f))
        } else if (image == null) {
            val letter = seed.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString()
            if (monogram && letter != null) {
                Text(letter, color = Ink, fontWeight = FontWeight.Bold, fontSize = 64.sp)
            } else {
                Icon(Icons.Filled.MusicNote, null, tint = Ink.copy(alpha = 0.92f), modifier = Modifier.fillMaxSize(0.42f))
            }
        } else {
            androidx.compose.foundation.Image(
                bitmap = image!!,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (showEq) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                EqBars()
            }
        }
    }
}

@Composable
private fun EqBars() {
    val transition = rememberInfiniteTransition(label = "eq")
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(14.dp)) {
        repeat(3) { index ->
            val scale by transition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(850, delayMillis = index * 150, easing = LinearEasing), RepeatMode.Reverse),
                label = "bar$index",
            )
            Box(Modifier.width(3.dp).fillMaxHeight(scale).background(YtRed))
        }
    }
}

@Composable
fun SongRow(
    song: Song,
    shown: DisplayFields,
    active: Boolean,
    playing: Boolean,
    onPlay: () -> Unit,
    onMenu: () -> Unit,
    showMenu: Boolean = true,
    playCount: Int = 0,
) {
    val plays = playCountLabel(playCount)
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            .songRowPress(onClick = onPlay)
            .padding(start = 12.dp, end = if (showMenu) 0.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(song, shown.title, Modifier.size(48.dp), corner = 4.dp, showEq = active && playing)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                shown.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) YtRed else Ink,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    shown.artist,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 13.sp,
                    color = Muted,
                )
                if (plays != null) {
                    Text(
                        plays,
                        color = Dim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                if (song.durationMs > 0) {
                    Text(
                        formatTime(song.durationMs),
                        color = Dim,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
        if (showMenu) {
            androidx.compose.material3.IconButton(onClick = onMenu, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.MoreVert, "More", tint = Ink)
            }
        }
    }
}

/**
 * Song rows that stay readable in a split Fold pane. Narrow panes page one
 * column at 88% of the measured width so the next page peeks. A second column
 * appears only once each one is at least 340dp.
 */
@Composable
fun SongColumns(
    songs: List<Song>,
    modifier: Modifier = Modifier,
    pageSize: Int = 4,
    row: @Composable (Song) -> Unit,
) {
    if (songs.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth.value
        val columns = songColumnCount(width)
        if (columns == 1) {
            val pages = songs.chunked(pageSize)
            val pageWidth = quickPickPageWidth(width, pages.size).dp
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                pages.forEachIndexed { index, page ->
                    if (index > 0) Spacer(Modifier.width(8.dp))
                    Column(Modifier.width(pageWidth)) {
                        page.forEach { song -> row(song) }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxWidth()) {
                songs.chunked(columns).forEach { group ->
                    Row(Modifier.fillMaxWidth()) {
                        group.forEach { song ->
                            Box(Modifier.weight(1f)) { row(song) }
                        }
                        repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
fun MediaCard(
    title: String,
    subtitle: String,
    seed: String,
    song: Song?,
    width: Dp,
    circle: Boolean = false,
    liked: Boolean = false,
    onClick: () -> Unit,
) {
    Column(Modifier.width(width).pressableTile(onClick = onClick)) {
        Cover(
            song = if (liked) null else song,
            seed = seed,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            corner = if (circle) 0.dp else 6.dp,
            circle = circle,
            liked = liked,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
            textAlign = if (circle) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.fillMaxWidth(),
        )
        if (subtitle.isNotEmpty()) {
            Text(
                subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp,
                color = Muted,
                textAlign = if (circle) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun SectionHeader(title: String, pad: Dp, action: String? = null, onAction: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = pad, end = pad, top = 22.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, color = Ink)
        if (trailing != null) trailing()
        if (action != null && onAction != null) {
            Text(action, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onAction).padding(6.dp))
        }
    }
}

@Composable
fun Pill(text: String, solid: Boolean, onClick: () -> Unit, icon: ImageVector? = null, enabled: Boolean = true) {
    val fg = if (solid) Color(0xFF111111) else Color.White
    Row(
        Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (solid) Color.White else Color.White.copy(alpha = if (enabled) 0.10f else 0.05f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Text(text, color = fg.copy(alpha = if (enabled) 1f else 0.5f), fontWeight = FontWeight.Bold)
    }
}

@Composable
fun EmptyLibrary(
    hasPermission: Boolean,
    onAllow: () -> Unit,
    onPick: () -> Unit,
    onRescan: () -> Unit,
    scanning: Boolean = false,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(20.dp)).background(YtRed), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size(40.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            when {
                !hasPermission -> "Play the music on this phone"
                scanning -> "Looking for songs"
                else -> "Nothing in the Music folder yet"
            },
            color = Ink,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (!hasPermission) {
                "Allow music access so Music can read the Music folder, including subfolders such as Music Number two. Songs stay where they are and are never copied into app storage."
            } else {
                "Songs stay in the Music folder, or in a folder you pick. Music reads them in place and never copies them into app storage, so Android will not wipe them."
            },
            color = Dim,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(18.dp))
        if (!hasPermission) {
            Pill("Allow music access", true, onAllow)
            Spacer(Modifier.height(8.dp))
        }
        Pill("Pick a folder", !hasPermission, onPick)
        Spacer(Modifier.height(8.dp))
        Pill("Rescan", false, onRescan)
    }
}

@Composable
fun BottomTabs(tab: Screen, onTab: (Screen) -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).background(Bg)) {
        TabHit("Home", Icons.Filled.Home, tab == Screen.Home, Modifier.weight(1f)) { onTab(Screen.Home) }
        TabHit("Explore", Icons.Filled.Search, tab == Screen.Explore, Modifier.weight(1f)) { onTab(Screen.Explore) }
        TabHit("Library", Icons.Filled.LibraryMusic, tab == Screen.Library, Modifier.weight(1f)) { onTab(Screen.Library) }
    }
}

@Composable
fun SideTabs(tab: Screen, onTab: (Screen) -> Unit) {
    Column(
        Modifier.fillMaxHeight().width(80.dp).background(Bg).padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TabHit("Home", Icons.Filled.Home, tab == Screen.Home, Modifier.height(64.dp)) { onTab(Screen.Home) }
        TabHit("Explore", Icons.Filled.Search, tab == Screen.Explore, Modifier.height(64.dp)) { onTab(Screen.Explore) }
        TabHit("Library", Icons.Filled.LibraryMusic, tab == Screen.Library, Modifier.height(64.dp)) { onTab(Screen.Library) }
    }
}

@Composable
private fun TabHit(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) Ink else Dim
    Column(
        modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, tint = color, modifier = Modifier.size(24.dp))
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun MiniPlayer(vm: PlayerViewModel, onOpen: () -> Unit) {
    val now = vm.now
    if (!now.hasMedia) return
    val song = now.songId?.let { vm.library.index.byId[it] }
    val liked = now.songId?.let(vm::isLiked) == true
    val fraction = if (vm.durationMs > 0) (vm.positionMs.toFloat() / vm.durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val accent = rememberTrackAccent(song, now.title.ifBlank { "Music" })
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .height(62.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.horizontalGradient(listOf(accent.copy(alpha = 0.95f), Elev)))
            .songRowPress(onClick = onOpen),
    ) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(Ink.copy(alpha = 0.28f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(YtRed))
        }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).fillMaxHeight().padding(start = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(song, now.title.ifBlank { "Music" }, Modifier.size(44.dp), corner = 6.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(
                        now.title.ifBlank { "Music" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                    )
                    Text(now.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = Muted)
                }
            }
            androidx.compose.material3.IconButton(onClick = { now.songId?.let(vm::toggleLike) }) {
                Icon(
                    if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    "Like",
                    tint = if (liked) YtRed else Ink,
                )
            }
            androidx.compose.material3.IconButton(onClick = vm::toggle) {
                Icon(
                    if (now.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    if (now.playing) "Pause" else "Play",
                    tint = Ink,
                )
            }
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    val bg = if (on) Ink else Color(0xFF272727)
    val fg = if (on) Color(0xFF111111) else Ink
    Row(
        Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Text(text, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun rememberTrackAccent(song: Song?, seed: String): Color {
    val context = LocalContext.current
    var accent by remember(song?.id, seed) { mutableStateOf(fallbackAccent(seed)) }
    LaunchedEffect(song?.id, song?.uri, song?.albumId, seed) {
        accent = fallbackAccent(song?.title?.ifBlank { seed } ?: seed)
        val current = song ?: return@LaunchedEffect
        val bitmap = withContext(Dispatchers.IO) {
            ArtworkLoader.bitmap(context, current.id, current.uri, current.albumId, 48)
        } ?: return@LaunchedEffect
        accent = Color(ArtworkLoader.accentArgb(bitmap))
    }
    return accent
}
