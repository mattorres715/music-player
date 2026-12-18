package com.mattorres.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattorres.music.data.Song
import com.mattorres.music.ui.theme.YtRed

@Composable
fun HomeScreen(
    vm: PlayerViewModel,
    pane: Pane,
    onAdd: () -> Unit,
    onAllow: () -> Unit,
    onPick: () -> Unit,
    onMenu: (Song) -> Unit,
) {
    val library = vm.library
    val index = library.index
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(start = pane.pad, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(YtRed), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Text("Music", modifier = Modifier.weight(1f).padding(start = 10.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
            IconButton(onClick = onAdd) { Icon(Icons.Filled.Add, "Add music") }
        }
        if (library.songs.isEmpty()) {
            EmptyLibrary(library.audioPermission, onAllow, onPick, vm::refresh)
            return
        }
        val picks = vm.quickPicks().take(if (pane.wide) 12 else 8)
        val card = if (pane.wide) 168.dp else 148.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionHeader("Recently added", pane.pad)
            Shelf(pane.pad) {
                index.recent.take(16).forEach { song ->
                    val shown = index.show(song)
                    MediaCard(shown.title, shown.artist, shown.title, song, card) {
                        vm.play(index.recent.take(24), song.id, false)
                    }
                }
            }
            SectionHeader(
                "Quick picks",
                pane.pad,
                trailing = {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Color.White).clickable { vm.shuffleAll() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.PlayArrow, "Shuffle library", tint = Color.Black)
                    }
                },
            )
            picks.chunked(pane.pickCols).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    row.forEach { song ->
                        Box(Modifier.weight(1f)) {
                            SongRow(song, index.show(song), song.id == vm.now.songId, vm.now.playing, {
                                vm.play(picks, song.id, false)
                            }, { onMenu(song) })
                        }
                    }
                    repeat(pane.pickCols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            SectionHeader("Albums", pane.pad, action = "See all", onAction = { vm.seeAll("albums") })
            Shelf(pane.pad) {
                index.albumList.take(18).forEach { album ->
                    val art = album.artSongId?.let { index.byId[it] }
                    MediaCard(album.name, album.artist, album.name, art, card) { vm.open(Screen.Album(album.key)) }
                }
            }
            SectionHeader("Artists", pane.pad, action = "See all", onAction = { vm.seeAll("artists") })
            Shelf(pane.pad) {
                index.artistList.take(18).forEach { artist ->
                    val art = artist.artSongId?.let { index.byId[it] }
                    MediaCard(artist.name, "", artist.name, art, card, circle = true) { vm.open(Screen.Artist(artist.id)) }
                }
            }
            if (index.folders.isNotEmpty()) {
                SectionHeader("Folders", pane.pad, action = "See all", onAction = { vm.seeAll("folders") })
                Shelf(pane.pad) {
                    index.folders.take(16).forEach { folder ->
                        val art = folder.songIds.firstOrNull()?.let { index.byId[it] }
                        MediaCard(folder.name, "${folder.songIds.size} songs", folder.name, art, card) {
                            vm.open(Screen.Folder(folder.key))
                        }
                    }
                }
            }
            val playlists = library.playlists.filter { it.system || it.songIds.isNotEmpty() }
            if (playlists.isNotEmpty()) {
                SectionHeader("Playlists", pane.pad, action = "See all", onAction = { vm.seeAll("playlists") })
                Shelf(pane.pad) {
                    playlists.take(12).forEach { playlist ->
                        val count = playlist.songIds.count { index.byId.containsKey(it) }
                        val art = playlist.songIds.firstNotNullOfOrNull { index.byId[it] }
                        MediaCard(
                            playlist.name,
                            "$count songs",
                            playlist.name,
                            art,
                            card,
                            liked = playlist.system,
                        ) { vm.open(Screen.Playlist(playlist.id)) }
                    }
                }
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun Shelf(pad: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = pad),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}
