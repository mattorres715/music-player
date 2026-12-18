package com.mattorres.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.mattorres.music.data.norm
import com.mattorres.music.ui.theme.Bg
import com.mattorres.music.ui.theme.Dim
import com.mattorres.music.ui.theme.YtRed

@Composable
fun NowPlaying(
    vm: PlayerViewModel,
    wide: Boolean,
    side: Boolean,
    onClose: () -> Unit,
    onMenu: () -> Unit,
) {
    val now = vm.now
    val song = now.songId?.let { vm.library.index.byId[it] }
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!side) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.KeyboardArrowDown, "Close player") }
            } else {
                Spacer(Modifier.size(12.dp))
            }
            Text(
                now.album.ifBlank { "Now playing" },
                modifier = Modifier.weight(1f).clickable {
                    val key = now.songId?.let { vm.library.index.songAlbumKey[it] } ?: return@clickable
                    vm.open(Screen.Album(key))
                    if (!side) onClose()
                },
                textAlign = TextAlign.Center,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = Color(0xFFDDDDDD),
            )
            IconButton(onClick = onMenu, enabled = song != null) { Icon(Icons.Filled.MoreVert, "More") }
        }
        if (side || !wide) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp)) {
                PlayerBody(vm, compactArt = true)
                QueueBlock(vm)
            }
        } else {
            Row(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(Modifier.weight(1.05f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
                    PlayerBody(vm, compactArt = false)
                }
                Column(
                    Modifier.weight(0.95f).fillMaxHeight().clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.04f)).verticalScroll(rememberScrollState()).padding(8.dp),
                ) {
                    QueueBlock(vm)
                }
            }
        }
    }
}

@Composable
private fun PlayerBody(vm: PlayerViewModel, compactArt: Boolean) {
    val now = vm.now
    val song = now.songId?.let { vm.library.index.byId[it] }
    val liked = now.songId?.let(vm::isLiked) == true
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Cover(
            song,
            now.title.ifBlank { "Music" },
            Modifier.then(if (compactArt) Modifier.fillMaxWidth(0.92f).widthIn(max = 460.dp) else Modifier.fillMaxWidth().widthIn(max = 460.dp)).aspectRatio(1f),
            corner = 8.dp,
            maxPx = 900,
        )
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(now.title.ifBlank { "Nothing playing" }, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = (-0.4).sp)
                Text(
                    now.artist.ifBlank { " " },
                    color = Color(0xFFCFCFCF),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable {
                        val id = norm(now.artist)
                        if (vm.library.index.artists.containsKey(id)) vm.open(Screen.Artist(id))
                    },
                )
            }
            IconButton(onClick = { now.songId?.let(vm::toggleLike) }, enabled = now.songId != null) {
                Icon(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Like", tint = if (liked) YtRed else Color.White)
            }
        }
        Seek(vm)
        Controls(vm)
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
                thumbColor = Color.White,
                activeTrackColor = YtRed,
                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(if (dragging) drag.toLong() else vm.positionMs), color = Color(0xFFB5B5B5), fontSize = 12.sp)
            Text(formatTime(duration), color = Color(0xFFB5B5B5), fontSize = 12.sp)
        }
    }
}

@Composable
private fun Controls(vm: PlayerViewModel) {
    val now = vm.now
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        IconButton(onClick = vm::toggleShuffle) {
            Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (now.shuffle) YtRed else Color.White)
        }
        IconButton(onClick = vm::prev) { Icon(Icons.Filled.SkipPrevious, "Previous", modifier = Modifier.size(36.dp)) }
        Box(
            Modifier.size(68.dp).clip(CircleShape).background(Color.White).clickable(onClick = vm::toggle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (now.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (now.playing) "Pause" else "Play", tint = Color(0xFF111111), modifier = Modifier.size(40.dp))
        }
        IconButton(onClick = vm::next) { Icon(Icons.Filled.SkipNext, "Next", modifier = Modifier.size(36.dp)) }
        IconButton(onClick = vm::cycleRepeat) {
            val on = now.repeat != Player.REPEAT_MODE_OFF
            Icon(
                if (now.repeat == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                "Repeat",
                tint = if (on) YtRed else Color.White,
            )
        }
    }
}

@Composable
private fun QueueBlock(vm: PlayerViewModel) {
    val now = vm.now
    Text(
        "Up next  ${if (now.queueLeft > 0) now.queueLeft else ""}".trim(),
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp, start = 4.dp),
    )
    if (now.queue.isEmpty()) {
        Text("Nothing else queued.", color = Dim, modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        return
    }
    now.queue.forEach { row ->
        val song = vm.library.index.byId[row.songId]
        Row(
            Modifier.fillMaxWidth().height(64.dp).clickable { vm.jump(row.index) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(song, row.title, Modifier.padding(start = 4.dp).size(48.dp), corner = 4.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(row.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(row.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Dim, fontSize = 13.sp)
            }
            IconButton(onClick = { vm.removeQueued(row.index) }) { Icon(Icons.Filled.Close, "Remove from queue") }
        }
    }
}
