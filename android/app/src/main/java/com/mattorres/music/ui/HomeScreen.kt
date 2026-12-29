package com.mattorres.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattorres.music.data.FolderGroup
import com.mattorres.music.data.Playlist
import com.mattorres.music.data.Song
import com.mattorres.music.ui.theme.Ink
import com.mattorres.music.ui.theme.Muted
import com.mattorres.music.ui.theme.YtRed

private sealed interface Dial {
    val key: String
    val label: String

    data object Liked : Dial {
        override val key = "liked"
        override val label = "Liked Music"
    }

    data class FolderDial(val folder: FolderGroup, val songs: List<Song>) : Dial {
        override val key = "folder:${folder.key}"
        override val label = folder.name
    }

    data class PlaylistDial(val playlist: Playlist, val songs: List<Song>) : Dial {
        override val key = "pl:${playlist.id}"
        override val label = playlist.name
    }
}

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
    val current = vm.now.songId?.let { index.byId[it] }
    val accent = rememberTrackAccent(current, current?.title ?: "Music")
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(300.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(accent, accent.copy(alpha = 0.45f), Color.Transparent),
                    ),
                ),
        )
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(start = pane.pad, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(YtRed),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.MusicNote, null, tint = Ink, modifier = Modifier.size(16.dp))
                }
                Text(
                    "Music",
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    color = Ink,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                )
                IconButton(onClick = { vm.selectTab(Screen.Explore) }) {
                    Icon(Icons.Filled.Search, "Search", tint = Ink)
                }
                IconButton(onClick = onAdd) {
                    Icon(Icons.Filled.Folder, "Rescan or pick a folder", tint = Ink)
                }
            }
            if (library.songs.isEmpty()) {
                EmptyLibrary(library.audioPermission, onAllow, onPick, vm::refresh, library.scanning)
                return@Column
            }
            Row(
                Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = pane.pad, end = pane.pad, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Chip("All", vm.homeChip == "all") { vm.homeChip = "all" }
                Chip("Favorites", vm.homeChip == "favorites") { vm.homeChip = "favorites" }
                Chip("Folders", vm.homeChip == "folders") { vm.homeChip = "folders" }
                Chip("Recent", vm.homeChip == "recent") { vm.homeChip = "recent" }
                Chip("Shuffle all", false, Icons.Filled.Shuffle, vm::shuffleAll)
            }
            when (vm.homeChip) {
                "favorites" -> FavoriteHome(vm, onMenu)
                "folders" -> FolderHome(vm, pane)
                "recent" -> RecentHome(vm, onMenu)
                else -> RichHome(vm, pane, onMenu)
            }
        }
    }
}

@Composable
private fun RichHome(vm: PlayerViewModel, pane: Pane, onMenu: (Song) -> Unit) {
    val index = vm.library.index
    val replayed = vm.mostReplayed(if (pane.wide) 12 else 8)
    val card = if (pane.width < 420.dp) 132.dp else if (pane.wide) 168.dp else 148.dp
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        DialGrid(vm, pane.pad)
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
            "Most replayed",
            pane.pad,
            trailing = {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Ink).pressableTile {
                        if (replayed.isNotEmpty()) vm.play(replayed, replayed.first().id, false)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.PlayArrow, "Play all", tint = Color(0xFF111111))
                }
            },
        )
        MostReplayed(vm, replayed, onMenu)
        if (index.artistList.isNotEmpty()) {
            SectionHeader("Artists", pane.pad, action = "See all", onAction = { vm.seeAll("artists") })
            Shelf(pane.pad) {
                index.artistList.take(18).forEach { artist ->
                    val art = artist.artSongId?.let { index.byId[it] }
                    val count = artist.songIds.size
                    MediaCard(
                        artist.name,
                        if (count == 1) "1 song" else "$count songs",
                        artist.name,
                        art,
                        card,
                        circle = true,
                    ) { vm.open(Screen.Artist(artist.id)) }
                }
            }
        }
        Spacer(Modifier.size(24.dp))
    }
}

@Composable
private fun MostReplayed(vm: PlayerViewModel, songs: List<Song>, onMenu: (Song) -> Unit) {
    SongColumns(songs) { song -> MostReplayedRow(vm, songs, song, onMenu) }
}

@Composable
private fun MostReplayedRow(vm: PlayerViewModel, songs: List<Song>, song: Song, onMenu: (Song) -> Unit) {
    SongRow(
        song,
        vm.library.index.show(song),
        song.id == vm.now.songId,
        vm.now.playing,
        { vm.play(songs, song.id, false) },
        { onMenu(song) },
        playCount = vm.playCount(song),
    )
}

@Composable
private fun FavoriteHome(vm: PlayerViewModel, onMenu: (Song) -> Unit) {
    val liked = vm.library.playlists.firstOrNull { it.id == "liked" }
    val songs = liked?.songIds?.mapNotNull { vm.library.index.byId[it] }.orEmpty()
    if (songs.isEmpty()) {
        Text(
            "Like a song and it shows up here, with the title on top and the artist underneath.",
            color = Muted,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
        )
        return
    }
    SongList(songs, vm, onMenu)
}

@Composable
private fun RecentHome(vm: PlayerViewModel, onMenu: (Song) -> Unit) {
    SongList(vm.library.index.recent, vm, onMenu)
}

@Composable
private fun FolderHome(vm: PlayerViewModel, pane: Pane) {
    val folders = vm.library.index.folders
    if (folders.isEmpty()) {
        Text("No folders yet.", color = Muted, modifier = Modifier.padding(pane.pad))
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        items(folders, key = { it.key }) { folder ->
            val songs = folder.songIds.mapNotNull { vm.library.index.byId[it] }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .songRowPress { vm.open(Screen.Folder(folder.key)) }
                    .padding(horizontal = pane.pad),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Collage(songs, folder.name, Modifier.size(52.dp))
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(folder.name, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${songs.size} songs", color = Muted, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun SongList(songs: List<Song>, vm: PlayerViewModel, onMenu: (Song) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 18.dp)) {
        items(songs, key = { it.id }) { song ->
            SongRow(
                song,
                vm.library.index.show(song),
                song.id == vm.now.songId,
                vm.now.playing,
                { vm.play(songs, song.id, false) },
                { onMenu(song) },
                playCount = vm.playCount(song),
            )
        }
    }
}

@Composable
private fun DialGrid(vm: PlayerViewModel, pad: Dp) {
    val index = vm.library.index
    val tiles = buildList {
        add(Dial.Liked)
        index.folders.take(8).forEach { folder ->
            add(Dial.FolderDial(folder, folder.songIds.mapNotNull { index.byId[it] }))
        }
        val room = (12 - size).coerceAtLeast(0)
        vm.library.playlists.filter { !it.system && it.songIds.isNotEmpty() }.take(room).forEach { playlist ->
            add(Dial.PlaylistDial(playlist, playlist.songIds.mapNotNull { index.byId[it] }))
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = pad),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        tiles.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { dial ->
                    Box(Modifier.weight(1f)) {
                        DialTile(dial) {
                            when (dial) {
                                Dial.Liked -> vm.open(Screen.Playlist("liked"))
                                is Dial.FolderDial -> vm.open(Screen.Folder(dial.folder.key))
                                is Dial.PlaylistDial -> vm.open(Screen.Playlist(dial.playlist.id))
                            }
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DialTile(dial: Dial, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .pressableTile(onClick = onClick)
            .clip(RoundedCornerShape(12.dp)),
    ) {
        when (dial) {
            Dial.Liked -> {
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.linearGradient(listOf(Color(0xFFC084FC), Color(0xFF7C3AED), Color(0xFF4C1D95))),
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.ThumbUp, null, tint = Ink, modifier = Modifier.fillMaxSize(0.42f))
                }
            }
            is Dial.FolderDial -> Collage(dial.songs, dial.label, Modifier.fillMaxSize())
            is Dial.PlaylistDial -> Collage(dial.songs, dial.label, Modifier.fillMaxSize())
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(52.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))),
        )
        Text(
            dial.label,
            color = Ink,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun Collage(songs: List<Song>, seed: String, modifier: Modifier) {
    if (songs.size <= 1) {
        Cover(songs.firstOrNull(), seed, modifier, corner = 0.dp)
        return
    }
    val cells = List(4) { index -> songs.getOrNull(index) }
    Column(modifier) {
        Row(Modifier.weight(1f).fillMaxWidth()) {
            cells.take(2).forEach { song ->
                Cover(song, song?.title ?: seed, Modifier.weight(1f).fillMaxHeight(), corner = 0.dp)
            }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            cells.drop(2).forEach { song ->
                Cover(song, song?.title ?: "$seed$song", Modifier.weight(1f).fillMaxHeight(), corner = 0.dp)
            }
        }
    }
}

@Composable
private fun Shelf(pad: Dp, content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = pad, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}
