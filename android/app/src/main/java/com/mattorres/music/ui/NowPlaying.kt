package com.mattorres.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.mattorres.music.data.ArtistNames
import com.mattorres.music.data.Song
import com.mattorres.music.ui.theme.Bg
import com.mattorres.music.ui.theme.Dim
import com.mattorres.music.ui.theme.Ink
import com.mattorres.music.ui.theme.Muted
import com.mattorres.music.ui.theme.OnPlay
import com.mattorres.music.ui.theme.Sheet
import com.mattorres.music.ui.theme.Track
import com.mattorres.music.ui.theme.YtRed

private enum class LowerTab(val label: String) { UpNext("UP NEXT"), Folder("FOLDER"), Playlists("PLAYLISTS") }

@Composable
fun NowPlaying(
    vm: PlayerViewModel,
    wide: Boolean,
    side: Boolean,
    onClose: () -> Unit,
    onMenu: () -> Unit,
    viewport: Dp = 800.dp,
    modifier: Modifier = Modifier,
    onSheetDrag: ((Float) -> Unit)? = null,
    onSheetDragEnd: ((Float) -> Unit)? = null,
) {
    val now = vm.now
    val song = now.songId?.let { vm.library.index.byId[it] }
    val accent = rememberTrackAccent(song, now.title.ifBlank { "Music" })
    var lower by remember { mutableStateOf(LowerTab.UpNext) }
    var info by remember { mutableStateOf(false) }
    Box(modifier.fillMaxSize().background(Bg)) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .background(
                    Brush.verticalGradient(
                        listOf(accent, accent.copy(alpha = 0.72f), accent.copy(alpha = 0.25f), Bg),
                    ),
                ),
        )
        if (side || !wide) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                TopBar(vm, song, side, onClose, onMenu, onSheetDrag, onSheetDragEnd)
                PlayerBody(vm, viewport, compact = true, onMenu = onMenu, onUpNext = { lower = LowerTab.UpNext }, onInfo = { info = true })
                LowerSection(vm, lower, onSelect = { lower = it }, onClose = onClose, side = side)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                TopBar(vm, song, side, onClose, onMenu, onSheetDrag, onSheetDragEnd)
                Row(
                    Modifier.fillMaxSize().padding(horizontal = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    Column(Modifier.weight(1.05f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        PlayerBody(vm, viewport, compact = false, onMenu = onMenu, onUpNext = { lower = LowerTab.UpNext }, onInfo = { info = true })
                    }
                    Column(
                        Modifier
                            .weight(0.95f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .verticalScroll(rememberScrollState()),
                    ) {
                        LowerSection(vm, lower, onSelect = { lower = it }, onClose = onClose, side = side)
                    }
                }
            }
        }
    }
    if (info) {
        SongInfoDialog(vm, song, onDismiss = { info = false })
    }
}

@Composable
private fun TopBar(
    vm: PlayerViewModel,
    song: Song?,
    side: Boolean,
    onClose: () -> Unit,
    onMenu: () -> Unit,
    onSheetDrag: ((Float) -> Unit)? = null,
    onSheetDragEnd: ((Float) -> Unit)? = null,
) {
    val now = vm.now
    val dragModifier = if (onSheetDrag != null && onSheetDragEnd != null) {
        Modifier.pointerInput(Unit) {
            val tracker = VelocityTracker()
            detectVerticalDragGestures(
                onDragStart = { tracker.resetTracking() },
                onVerticalDrag = { change, dragAmount ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    onSheetDrag(dragAmount)
                },
                onDragEnd = { onSheetDragEnd(tracker.calculateVelocity().y) },
                onDragCancel = { onSheetDragEnd(0f) },
            )
        }
    } else {
        Modifier
    }
    Row(Modifier.fillMaxWidth().height(56.dp).then(dragModifier), verticalAlignment = Alignment.CenterVertically) {
        if (!side) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.KeyboardArrowDown, "Close player", tint = Ink)
            }
        } else {
            Spacer(Modifier.size(12.dp))
        }
        Text(
            sourceLabel(song, now.album),
            modifier = Modifier.weight(1f).clickable {
                val credit = song?.let { vm.library.index.show(it).artist } ?: now.artist
                val id = ArtistNames.groupId(credit)
                if (vm.library.index.artists.containsKey(id)) vm.open(Screen.Artist(id))
                if (!side) onClose()
            },
            color = Ink,
            textAlign = TextAlign.Center,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconButton(onClick = onMenu, enabled = song != null) {
            Icon(Icons.Filled.MoreVert, "More", tint = Ink)
        }
    }
}

@Composable
private fun PlayerBody(
    vm: PlayerViewModel,
    viewport: Dp,
    compact: Boolean,
    onMenu: () -> Unit,
    onUpNext: () -> Unit,
    onInfo: () -> Unit,
) {
    val now = vm.now
    val song = now.songId?.let { vm.library.index.byId[it] }
    val liked = now.songId?.let(vm::isLiked) == true
    val artCap = when {
        viewport < 620.dp -> 200.dp
        viewport < 760.dp -> 248.dp
        viewport < 980.dp -> 320.dp
        else -> 420.dp
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = if (compact) 20.dp else 8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
            val edge = NowPlayingMotion.coverEdgeDp(maxWidth.value, artCap.value).dp
            Cover(
                song,
                now.title.ifBlank { "Music" },
                Modifier.size(edge.coerceAtLeast(0.dp)),
                corner = 12.dp,
                monogram = true,
                maxPx = 900,
            )
        }
        Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
            Text(
                now.title.ifBlank { "Nothing playing" },
                color = Ink,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                letterSpacing = (-0.4).sp,
            )
            Text(
                now.artist.ifBlank { "Unknown artist" },
                color = Muted,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp).clickable {
                    val credit = song?.let { vm.library.index.show(it).artist } ?: now.artist
                    val id = ArtistNames.groupId(credit)
                    if (vm.library.index.artists.containsKey(id)) vm.open(Screen.Artist(id))
                },
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActionPill(
                if (liked) "Liked" else "Like",
                if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                tint = if (liked) YtRed else Ink,
                enabled = now.songId != null,
            ) { now.songId?.let(vm::toggleLike) }
            ActionPill("Up next", Icons.AutoMirrored.Filled.QueueMusic) { onUpNext() }
            ActionPill("Playlist", Icons.AutoMirrored.Filled.PlaylistAdd, enabled = song != null) { onMenu() }
            ActionPill("Shuffle", Icons.Filled.Shuffle, tint = if (now.shuffle) YtRed else Ink) { vm.toggleShuffle() }
            ActionPill("Song info", Icons.Filled.Info, enabled = song != null) { onInfo() }
        }
        Seek(vm)
        Controls(vm)
    }
}

@Composable
private fun ActionPill(
    label: String,
    icon: ImageVector,
    tint: Color = Ink,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Ink.copy(alpha = if (enabled) 0.12f else 0.06f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = tint.copy(alpha = if (enabled) 1f else 0.45f), modifier = Modifier.size(18.dp))
        Text(label, color = Ink.copy(alpha = if (enabled) 1f else 0.45f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun Seek(vm: PlayerViewModel) {
    val duration = vm.durationMs
    var dragging by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    val position = if (dragging) drag else vm.positionMs.toFloat()
    val range = if (duration > 0) duration.toFloat() else 1f
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Slider(
            value = position.coerceIn(0f, range),
            onValueChange = {
                dragging = true
                drag = it
            },
            onValueChangeFinished = {
                vm.seek(drag.toLong())
                dragging = false
            },
            valueRange = 0f..range,
            enabled = duration > 0,
            colors = SliderDefaults.colors(
                thumbColor = Ink,
                activeTrackColor = Ink,
                inactiveTrackColor = Track,
                disabledThumbColor = Dim,
                disabledActiveTrackColor = Dim,
                disabledInactiveTrackColor = Track,
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(if (dragging) drag.toLong() else vm.positionMs), color = Muted, fontSize = 12.sp)
            Text(formatTime(duration), color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Controls(vm: PlayerViewModel) {
    val now = vm.now
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        ModeButton(Icons.Filled.Shuffle, "Shuffle", now.shuffle, vm::toggleShuffle)
        IconButton(onClick = vm::prev) {
            Icon(Icons.Filled.SkipPrevious, "Previous", tint = Ink, modifier = Modifier.size(36.dp))
        }
        Box(
            Modifier.size(68.dp).clip(CircleShape).background(Ink).clickable(onClick = vm::toggle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (now.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                if (now.playing) "Pause" else "Play",
                tint = OnPlay,
                modifier = Modifier.size(40.dp),
            )
        }
        IconButton(onClick = vm::next) {
            Icon(Icons.Filled.SkipNext, "Next", tint = Ink, modifier = Modifier.size(36.dp))
        }
        val repeatOn = now.repeat != Player.REPEAT_MODE_OFF
        ModeButton(
            if (now.repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
            "Repeat",
            repeatOn,
            vm::cycleRepeat,
        )
    }
}

@Composable
private fun ModeButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(48.dp).clickable(onClick = onClick)) {
        Icon(icon, label, tint = Ink, modifier = Modifier.size(24.dp))
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(if (on) YtRed else Color.Transparent),
        )
    }
}

@Composable
private fun LowerSection(
    vm: PlayerViewModel,
    selected: LowerTab,
    onSelect: (LowerTab) -> Unit,
    onClose: () -> Unit,
    side: Boolean,
) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 28.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.padding(bottom = 8.dp).size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Ink.copy(alpha = 0.45f)))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            LowerTab.entries.forEach { tab ->
                val on = tab == selected
                Column(
                    Modifier.weight(1f).clickable { onSelect(tab) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        tab.label,
                        color = if (on) Ink else Dim,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                    )
                    Box(
                        Modifier
                            .padding(top = 6.dp)
                            .height(2.dp)
                            .fillMaxWidth(0.46f)
                            .background(if (on) Ink else Color.Transparent),
                    )
                }
            }
        }
        when (selected) {
            LowerTab.UpNext -> QueueBlock(vm)
            LowerTab.Folder -> FolderBlock(vm)
            LowerTab.Playlists -> PlaylistBlock(vm, onClose, side)
        }
    }
}

@Composable
private fun QueueBlock(vm: PlayerViewModel) {
    val now = vm.now
    Text(
        if (now.queueLeft > 0) "Up next · ${now.queueLeft}" else "Up next",
        color = Ink,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp, start = 16.dp),
    )
    if (now.queue.isEmpty()) {
        Text("Nothing else queued.", color = Muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        return
    }
    now.queue.forEach { row ->
        val song = vm.library.index.byId[row.songId]
        Row(
            Modifier.fillMaxWidth().height(64.dp).clickable { vm.jump(row.index) }.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(song, row.title, Modifier.size(48.dp), corner = 4.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(row.title, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(row.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted, fontSize = 13.sp)
            }
            IconButton(onClick = { vm.removeQueued(row.index) }) {
                Icon(Icons.Filled.Close, "Remove from queue", tint = Ink)
            }
        }
    }
}

@Composable
private fun FolderBlock(vm: PlayerViewModel) {
    val song = vm.now.songId?.let { vm.library.index.byId[it] }
    val folder = song?.let { current -> vm.library.index.folders.firstOrNull { it.key == current.folderKey } }
    val songs = folder?.songIds?.mapNotNull { vm.library.index.byId[it] }.orEmpty()
    Text(
        folder?.name ?: "Folder",
        color = Ink,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp, start = 16.dp),
    )
    if (songs.isEmpty()) {
        Text("This song has no folder list yet.", color = Muted, modifier = Modifier.padding(horizontal = 16.dp))
        return
    }
    songs.forEach { item ->
        val shown = vm.library.index.show(item)
        SongRow(item, shown, item.id == vm.now.songId, vm.now.playing, {
            vm.play(songs, item.id, false)
        }, {}, showMenu = false, playCount = vm.playCount(item))
    }
}

@Composable
private fun PlaylistBlock(vm: PlayerViewModel, onClose: () -> Unit, side: Boolean) {
    Text(
        "Playlists",
        color = Ink,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp, start = 16.dp),
    )
    vm.library.playlists.forEach { playlist ->
        val count = playlist.songIds.count { vm.library.index.byId.containsKey(it) }
        val art = playlist.songIds.firstNotNullOfOrNull { vm.library.index.byId[it] }
        Row(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clickable {
                    vm.open(Screen.Playlist(playlist.id))
                    if (!side) onClose()
                }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(if (playlist.system) null else art, playlist.name, Modifier.size(48.dp), corner = 4.dp, liked = playlist.system)
            Column(Modifier.padding(start = 12.dp)) {
                Text(playlist.name, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$count songs", color = Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun SongInfoDialog(vm: PlayerViewModel, song: Song?, onDismiss: () -> Unit) {
    val now = vm.now
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Sheet,
        title = { Text(now.title.ifBlank { "Song info" }, color = Ink, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoLine("Artist", now.artist.ifBlank { "Unknown artist" })
                InfoLine("Album", now.album.ifBlank { "—" })
                InfoLine("Folder", song?.folderName?.ifBlank { null } ?: "—")
                InfoLine("File", song?.filename?.ifBlank { null } ?: "—")
                if (vm.durationMs > 0) InfoLine("Duration", formatTime(vm.durationMs))
                if (!song?.year.isNullOrBlank()) InfoLine("Year", song?.year ?: "")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = Ink) }
        },
    )
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(label, color = Dim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text(value, color = Ink, fontSize = 15.sp)
    }
}

private fun sourceLabel(song: Song?, album: String): String {
    val folder = song?.folderName?.trim().orEmpty()
    val generic = folder.isEmpty() || folder.equals("Music", ignoreCase = true)
    return when {
        !generic -> folder
        album.isNotBlank() -> album
        folder.isNotEmpty() -> folder
        else -> "Now playing"
    }
}
