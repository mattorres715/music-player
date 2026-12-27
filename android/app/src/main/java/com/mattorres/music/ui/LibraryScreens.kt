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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattorres.music.data.Playlist
import com.mattorres.music.data.Song
import com.mattorres.music.ui.theme.Dim
import com.mattorres.music.ui.theme.Elev
import com.mattorres.music.ui.theme.Faint
import com.mattorres.music.ui.theme.Ink
import com.mattorres.music.ui.theme.YtRed

@Composable
fun ExploreScreen(vm: PlayerViewModel, pane: Pane, onMenu: (Song) -> Unit) {
    val index = vm.library.index
    Column(Modifier.fillMaxSize()) {
        TextField(
            value = vm.query,
            onValueChange = { vm.query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = pane.pad, vertical = 8.dp),
            placeholder = { Text("Search songs, albums, artists") },
            leadingIcon = { Icon(Icons.Filled.Search, null, tint = Color(0xFFB3B3B3)) },
            singleLine = true,
            shape = RoundedCornerShape(22.dp),
            colors = fieldColors(),
        )
        val query = vm.query.trim()
        if (query.isEmpty()) {
            Column(Modifier.padding(pane.pad)) {
                Text("Search your library", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Find songs, albums, and artists stored on this device.", color = Dim)
                val liked = vm.library.playlists.firstOrNull { it.id == "liked" }
                val count = liked?.songIds?.count { index.byId.containsKey(it) } ?: 0
                if (liked != null && count > 0) {
                    Spacer(Modifier.height(18.dp))
                    PlaylistLine(vm, liked)
                }
            }
            return
        }
        val result = index.search(query)
        if (result.songs.isEmpty() && result.albums.isEmpty() && result.artists.isEmpty()) {
            Column(Modifier.padding(pane.pad)) {
                Text("No matches", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Nothing in your library matches “$query”.", color = Dim)
            }
            return
        }
        val card = if (pane.wide) 148.dp else 132.dp
        LazyVerticalGrid(columns = GridCells.Fixed(1), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (result.artists.isNotEmpty()) {
                item { GroupLabel("Artists") }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = pane.pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        result.artists.take(12).forEach { artist ->
                            MediaCard(artist.name, "", artist.name, artist.artSongId?.let(index.byId::get), card, circle = true) {
                                vm.open(Screen.Artist(artist.id))
                            }
                        }
                    }
                }
            }
            if (result.albums.isNotEmpty()) {
                item { GroupLabel("Albums") }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = pane.pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        result.albums.take(12).forEach { album ->
                            MediaCard(album.name, album.artist, album.name, album.artSongId?.let(index.byId::get), card) {
                                vm.open(Screen.Album(album.key))
                            }
                        }
                    }
                }
            }
            if (result.songs.isNotEmpty()) {
                item { GroupLabel("Songs") }
                items(result.songs, key = { it.id }) { song ->
                    SongRow(song, index.show(song), song.id == vm.now.songId, vm.now.playing, {
                        vm.play(result.songs, song.id, false)
                    }, { onMenu(song) })
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(
    vm: PlayerViewModel,
    pane: Pane,
    onMenu: (Song) -> Unit,
    onAllow: () -> Unit,
    onPick: () -> Unit,
    onAdd: () -> Unit,
    onCreate: () -> Unit,
) {
    val chips = listOf("songs" to "Songs", "albums" to "Albums", "artists" to "Artists", "folders" to "Folders", "playlists" to "Playlists")
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = pane.pad, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Library", color = Ink, modifier = Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Pill("Add music", true, onAdd)
            IconButton(onClick = { vm.open(Screen.Settings) }) { Icon(Icons.Filled.Settings, "Settings", tint = Ink) }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(start = pane.pad, end = pane.pad, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chips.forEach { (id, label) -> Chip(label, vm.chip == id) { vm.chip = id } }
        }
        if (vm.library.scanning) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = YtRed, trackColor = Color.Transparent)
        }
        when (vm.chip) {
            "albums" -> AlbumGrid(vm, pane)
            "artists" -> ArtistGrid(vm, pane)
            "folders" -> FolderGrid(vm, pane)
            "playlists" -> PlaylistIndex(vm, onCreate)
            else -> SongIndex(vm, pane, onMenu, onAllow, onPick)
        }
    }
}

@Composable
private fun SongIndex(vm: PlayerViewModel, pane: Pane, onMenu: (Song) -> Unit, onAllow: () -> Unit, onPick: () -> Unit) {
    val songs = vm.sortedSongs()
    if (songs.isEmpty()) {
        EmptyLibrary(vm.library.audioPermission, onAllow, onPick, vm::refresh, vm.library.scanning)
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = pane.pad, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SortText("A–Z", vm.sort == "title") { vm.setSortMode("title") }
            SortText("Artist", vm.sort == "artist") { vm.setSortMode("artist") }
            SortText("Recent", vm.sort == "recent") { vm.setSortMode("recent") }
            Spacer(Modifier.weight(1f))
            Text("Shuffle", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.clickable { vm.shuffleAll() }.padding(8.dp))
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(340.dp), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 18.dp)) {
            items(songs, key = { it.id }) { song ->
                SongRow(song, vm.library.index.show(song), song.id == vm.now.songId, vm.now.playing, {
                    vm.play(songs, song.id, false)
                }, { onMenu(song) })
            }
        }
    }
}

@Composable
private fun AlbumGrid(vm: PlayerViewModel, pane: Pane) {
    val albums = vm.library.index.albumList
    if (albums.isEmpty()) {
        Text("No albums yet.", color = Dim, modifier = Modifier.padding(pane.pad))
        return
    }
    val card = if (pane.wide) 168.dp else 148.dp
    LazyVerticalGrid(
        columns = GridCells.Adaptive(card),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(pane.pad),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(albums, key = { it.key }) { album ->
            MediaCard(album.name, album.artist, album.name, album.artSongId?.let { vm.library.index.byId[it] }, card) {
                vm.open(Screen.Album(album.key))
            }
        }
    }
}

@Composable
private fun ArtistGrid(vm: PlayerViewModel, pane: Pane) {
    val artists = vm.library.index.artistList
    if (artists.isEmpty()) {
        Text("No artists yet.", color = Dim, modifier = Modifier.padding(pane.pad))
        return
    }
    val card = if (pane.wide) 148.dp else 132.dp
    LazyVerticalGrid(
        columns = GridCells.Adaptive(card),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(pane.pad),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(artists, key = { it.id }) { artist ->
            MediaCard(artist.name, "", artist.name, artist.artSongId?.let { vm.library.index.byId[it] }, card, circle = true) {
                vm.open(Screen.Artist(artist.id))
            }
        }
    }
}

@Composable
private fun FolderGrid(vm: PlayerViewModel, pane: Pane) {
    val folders = vm.library.index.folders
    if (folders.isEmpty()) {
        Text("No folders yet.", color = Dim, modifier = Modifier.padding(pane.pad))
        return
    }
    LazyVerticalGrid(columns = GridCells.Fixed(1), modifier = Modifier.fillMaxSize()) {
        items(folders, key = { it.key }) { folder ->
            val art = folder.songIds.firstOrNull()?.let { vm.library.index.byId[it] }
            Row(
                Modifier.fillMaxWidth().height(72.dp).clickable { vm.open(Screen.Folder(folder.key)) }.padding(horizontal = pane.pad),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(art, folder.name, Modifier.size(48.dp), corner = 4.dp)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(folder.name, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${folder.songIds.size} songs", color = Dim, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun PlaylistIndex(vm: PlayerViewModel, onCreate: () -> Unit) {
    val lists = vm.library.playlists.sortedWith(compareByDescending<Playlist> { it.system }.thenBy { it.name.lowercase() })
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).clickable(onClick = onCreate).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, null, tint = Ink)
            Text("New playlist", color = Ink, modifier = Modifier.padding(start = 12.dp), fontWeight = FontWeight.Bold)
        }
        lists.forEach { playlist -> PlaylistLine(vm, playlist) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun AlbumScreen(vm: PlayerViewModel, key: String, pane: Pane, onMenu: (Song) -> Unit) {
    val album = vm.library.index.albums[key]
    if (album == null) {
        Missing("Album unavailable", vm::back)
        return
    }
    val songs = album.songIds.mapNotNull { vm.library.index.byId[it] }
    DetailSongs(
        vm = vm,
        pane = pane,
        title = album.name,
        subtitle = album.artist + if (album.year.isNotBlank()) " · ${album.year}" else "",
        meta = songMeta(songs),
        songs = songs,
        artSong = album.artSongId?.let { vm.library.index.byId[it] },
        seed = album.name,
        onMenu = onMenu,
    )
}

@Composable
fun ArtistScreen(vm: PlayerViewModel, id: String, pane: Pane, onMenu: (Song) -> Unit) {
    val artist = vm.library.index.artists[id]
    if (artist == null) {
        Missing("Artist unavailable", vm::back)
        return
    }
    val songs = artist.songIds.mapNotNull { vm.library.index.byId[it] }
    val albums = artist.albumKeys.mapNotNull { vm.library.index.albums[it] }
    Column(Modifier.fillMaxSize()) {
        BackTitle("", vm::back)
        LazyVerticalGrid(columns = GridCells.Fixed(1), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                HeroBlock(pane, artist.name, "${songs.size} songs · ${albums.size} albums", "", artist.artSongId?.let { vm.library.index.byId[it] }, artist.name, circle = true, {
                    vm.play(songs, songs.firstOrNull()?.id, false)
                }, { vm.play(songs, null, true) }, songs.isNotEmpty())
            }
            if (albums.isNotEmpty()) {
                item { GroupLabel("Albums") }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = pane.pad), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        albums.forEach { album ->
                            MediaCard(album.name, album.artist, album.name, album.artSongId?.let { vm.library.index.byId[it] }, if (pane.wide) 148.dp else 132.dp) {
                                vm.open(Screen.Album(album.key))
                            }
                        }
                    }
                }
            }
            item { GroupLabel("Songs") }
            items(songs, key = { it.id }) { song ->
                SongRow(song, vm.library.index.show(song), song.id == vm.now.songId, vm.now.playing, {
                    vm.play(songs, song.id, false)
                }, { onMenu(song) })
            }
        }
    }
}

@Composable
fun FolderScreen(vm: PlayerViewModel, key: String, pane: Pane, onMenu: (Song) -> Unit) {
    val folder = vm.library.index.folders.firstOrNull { it.key == key }
    if (folder == null) {
        Missing("Folder unavailable", vm::back)
        return
    }
    val songs = folder.songIds.mapNotNull { vm.library.index.byId[it] }
    DetailSongs(vm, pane, folder.name, folder.key, songMeta(songs), songs, songs.firstOrNull(), folder.name, onMenu)
}

@Composable
fun PlaylistScreen(vm: PlayerViewModel, id: String, pane: Pane, onMenu: (Song) -> Unit, onDelete: (Playlist) -> Unit) {
    val playlist = vm.library.playlists.firstOrNull { it.id == id }
    if (playlist == null) {
        Missing("Playlist unavailable", vm::back)
        return
    }
    val songs = playlist.songIds.mapNotNull { vm.library.index.byId[it] }
    Column(Modifier.fillMaxSize()) {
        BackTitle("", vm::back)
        LazyVerticalGrid(columns = GridCells.Fixed(1), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                HeroBlock(
                    pane, playlist.name, songMeta(songs), "",
                    if (playlist.system) null else songs.firstOrNull(),
                    playlist.name,
                    liked = playlist.system,
                    onPlay = { vm.play(songs, songs.firstOrNull()?.id, false) },
                    onShuffle = { vm.play(songs, null, true) },
                    enabled = songs.isNotEmpty(),
                    extra = if (!playlist.system) {
                        { IconButton(onClick = { onDelete(playlist) }) { Icon(Icons.Filled.Delete, "Delete playlist", tint = Ink) } }
                    } else null,
                )
            }
            if (songs.isEmpty()) {
                item {
                    Text(
                        if (playlist.system) "Like a song and it stays here." else "Use the menu on any song to add it here.",
                        color = Dim,
                        modifier = Modifier.padding(pane.pad),
                    )
                }
            }
            items(songs, key = { it.id }) { song ->
                SongRow(song, vm.library.index.show(song), song.id == vm.now.songId, vm.now.playing, {
                    vm.play(songs, song.id, false)
                }, { onMenu(song) })
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: PlayerViewModel, onAllow: () -> Unit, onPick: () -> Unit, onBattery: () -> Unit) {
    val songs = vm.library.songs
    val bytes = songs.sumOf { it.sizeBytes }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackTitle("Settings", vm::back)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Section("Storage")
            Text("${songs.size} songs · ${formatBytes(bytes)} on this device", color = Ink, lineHeight = 20.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                "Audio stays in the Music folder and any folder you pick. Music does not copy it into private app storage, so Android will not evict it when the phone is low on space.",
                color = Dim,
                lineHeight = 20.sp,
            )
            if (!vm.library.audioPermission) {
                Spacer(Modifier.height(12.dp))
                Text("Music-folder access is off. Allow it to scan the Music folder, or pick a folder instead.", color = Color(0xFFFFB4B4))
                Spacer(Modifier.height(8.dp))
                Pill("Allow music access", true, onAllow)
            }
            vm.library.warning?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Color(0xFFFFB4B4))
            }
            vm.library.scanError?.let {
                Spacer(Modifier.height(8.dp))
                Text("Last library error: $it", color = Color(0xFFFFB4B4))
            }
            Spacer(Modifier.height(18.dp))
            Section("Library")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Clean up titles", color = Ink, fontWeight = FontWeight.Bold)
                    Text("Hides “- YouTube”, “(Official Audio)”, and similar junk. Tags on the files stay as they are.", color = Dim, fontSize = 13.sp)
                }
                Switch(
                    checked = vm.library.cleanTitles,
                    onCheckedChange = vm::setClean,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Ink,
                        checkedTrackColor = YtRed,
                        uncheckedThumbColor = Ink,
                        uncheckedTrackColor = Color(0xFF3A3A3A),
                        uncheckedBorderColor = Dim,
                    ),
                )
            }
            Spacer(Modifier.height(12.dp))
            Pill(
                when {
                    vm.library.scanning -> "Scanning…"
                    vm.library.enriching -> "Reading tags…"
                    else -> "Rescan"
                },
                false,
                vm::refresh,
                enabled = !vm.library.scanning,
            )
            Spacer(Modifier.height(8.dp))
            Pill("Pick a folder", true, onPick)
            vm.library.folders.forEach { uri ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(folderCaption(uri), color = Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { vm.removeFolder(uri) }) { Icon(Icons.Filled.Close, "Remove folder", tint = Ink) }
                }
            }
            Spacer(Modifier.height(18.dp))
            Section("Player")
            Text(
                if (vm.library.playerReady) "Player is ready."
                else "Player is not ready.",
                color = Ink,
                lineHeight = 20.sp,
            )
            vm.library.playerError?.let {
                Spacer(Modifier.height(8.dp))
                Text("Last playback error: $it", color = Color(0xFFFFB4B4), lineHeight = 20.sp)
            }
            vm.library.sessionError?.let {
                Spacer(Modifier.height(8.dp))
                Text("Lock-screen controls: $it", color = Color(0xFFFFB4B4), lineHeight = 20.sp)
            }
            Spacer(Modifier.height(8.dp))
            Pill("Retry player", false, vm::ensurePlayer)
            Spacer(Modifier.height(18.dp))
            Section("On the road")
            Text(
                "Playback keeps going with the screen locked, and the notification answers Bluetooth buttons in the car. On a Samsung phone, also set Battery to Unrestricted so a long delivery route does not freeze the player.",
                color = Dim,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(8.dp))
            Pill("Allow background playback", false, onBattery)
            Text("Music v10", color = Faint, fontSize = 13.sp, modifier = Modifier.padding(top = 28.dp, bottom = 24.dp))
        }
    }
}

@Composable
private fun DetailSongs(
    vm: PlayerViewModel,
    pane: Pane,
    title: String,
    subtitle: String,
    meta: String,
    songs: List<Song>,
    artSong: Song?,
    seed: String,
    onMenu: (Song) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        BackTitle("", vm::back)
        LazyVerticalGrid(columns = GridCells.Fixed(1), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                HeroBlock(pane, title, subtitle, meta, artSong, seed, false, {
                    vm.play(songs, songs.firstOrNull()?.id, false)
                }, { vm.play(songs, null, true) }, songs.isNotEmpty())
            }
            items(songs, key = { it.id }) { song ->
                SongRow(song, vm.library.index.show(song), song.id == vm.now.songId, vm.now.playing, {
                    vm.play(songs, song.id, false)
                }, { onMenu(song) })
            }
        }
    }
}

@Composable
private fun HeroBlock(
    pane: Pane,
    title: String,
    subtitle: String,
    meta: String,
    artSong: Song?,
    seed: String,
    circle: Boolean = false,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    enabled: Boolean,
    liked: Boolean = false,
    extra: (@Composable () -> Unit)? = null,
) {
    val art: @Composable () -> Unit = {
        Cover(artSong, seed, Modifier.fillMaxWidth().aspectRatio(1f), corner = 8.dp, circle = circle, liked = liked, maxPx = 720)
    }
    if (pane.wide) {
        Row(Modifier.padding(horizontal = pane.pad, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.widthIn(max = 300.dp).weight(0.42f)) { art() }
            Column(Modifier.weight(1f).padding(start = 28.dp)) {
                HeroCopy(title, subtitle, meta, onPlay, onShuffle, enabled, extra, start = true)
            }
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(horizontal = pane.pad), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth(0.72f).widthIn(max = 280.dp)) { art() }
            Spacer(Modifier.height(14.dp))
            HeroCopy(title, subtitle, meta, onPlay, onShuffle, enabled, extra, start = false)
        }
    }
}

@Composable
private fun HeroCopy(
    title: String,
    subtitle: String,
    meta: String,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    enabled: Boolean,
    extra: (@Composable () -> Unit)?,
    start: Boolean,
) {
    Column(horizontalAlignment = if (start) Alignment.Start else Alignment.CenterHorizontally) {
        Text(title, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotBlank()) Text(subtitle, color = Color(0xFFCCCCCC), modifier = Modifier.padding(top = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (meta.isNotBlank()) Text(meta, color = Dim, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Pill("Play", true, onPlay, Icons.Filled.PlayArrow, enabled)
            Pill("Shuffle", false, onShuffle, Icons.Filled.Shuffle, enabled)
            if (extra != null) extra()
        }
    }
}

@Composable
private fun PlaylistLine(vm: PlayerViewModel, playlist: Playlist) {
    val count = playlist.songIds.count { vm.library.index.byId.containsKey(it) }
    val art = playlist.songIds.firstNotNullOfOrNull { vm.library.index.byId[it] }
    Row(
        Modifier.fillMaxWidth().height(64.dp).clickable { vm.open(Screen.Playlist(playlist.id)) }.padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(if (playlist.system) null else art, playlist.name, Modifier.size(48.dp), corner = 4.dp, liked = playlist.system)
        Column(Modifier.padding(start = 12.dp)) {
            Text(playlist.name, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$count songs", color = Dim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun BackTitle(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Ink) }
        Text(title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(text, color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp))
}

@Composable
private fun Section(text: String) {
    Text(text, color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 8.dp, top = 4.dp))
}

@Composable
private fun SortText(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (on) Color.White else Color(0xFF9A9A9A),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .padding(end = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (on) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    )
}

@Composable
private fun Missing(title: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        BackTitle("", onBack)
        Text(title, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
    }
}

private fun songMeta(songs: List<Song>): String {
    val count = "${songs.size} song${if (songs.size == 1) "" else "s"}"
    val ms = songs.sumOf { it.durationMs }
    return if (ms > 0) "$count · ${formatTime(ms)}" else count
}

@Composable
private fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Elev,
    unfocusedContainerColor = Elev,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    cursorColor = Color.White,
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedPlaceholderColor = Color(0xFF8D8D8D),
    unfocusedPlaceholderColor = Color(0xFF8D8D8D),
)
