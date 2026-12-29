package com.mattorres.music.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Queue
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mattorres.music.data.Permissions
import com.mattorres.music.data.Playlist
import com.mattorres.music.data.Song
import com.mattorres.music.ui.theme.Bg
import com.mattorres.music.ui.theme.Dim
import com.mattorres.music.ui.theme.Elev
import com.mattorres.music.ui.theme.Sheet
import com.mattorres.music.ui.theme.YtRed
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicApp(vm: PlayerViewModel) {
    val context = LocalContext.current
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onPermission(Permissions.hasAudio(context))
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            vm.addFolder(uri.toString())
        } catch (_: SecurityException) {
            vm.message("Couldn't keep access to that folder. Try picking it again.")
        }
    }
    LaunchedEffect(Unit) {
        val needed = mutableListOf<String>()
        if (!Permissions.hasAudio(context)) needed += Permissions.audioPermission()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isNotEmpty()) permissions.launch(needed.toTypedArray())
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.onForeground()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val allow = {
        permissions.launch(arrayOf(Permissions.audioPermission()))
    }
    val pick = {
        folder.launch(null)
    }
    val battery = {
        val pkg = Uri.parse("package:${context.packageName}")
        try {
            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg))
        } catch (_: Exception) {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
        }
    }

    var adding by remember { mutableStateOf(false) }
    var menuSong by remember { mutableStateOf<Song?>(null) }
    var creating by remember { mutableStateOf(false) }
    var createFor by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<Playlist?>(null) }

    val snackHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        snapshotFlow { vm.snack }.collect { message ->
            if (!message.isNullOrBlank()) {
                vm.consumeSnack()
                scope.launch { snackHost.showSnackbar(message) }
            }
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(Bg).windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime)),
    ) {
        val window = maxWidth
        val viewport = maxHeight
        val windowDp = window.value
        val rail = MusicLayout.rail(windowDp)
        val side = MusicLayout.sidePlayer(windowDp, vm.now.hasMedia)
        val contentWidth = MusicLayout.contentWidthDp(windowDp, vm.now.hasMedia).dp
        val pane = paneFor(contentWidth)
        val overlayWanted = MusicLayout.overlayWanted(vm.npOpen, vm.now.hasMedia, windowDp)
        val sheet = rememberNowPlayingSheetState()
        val sheetProgress = NowPlayingMotion.clampProgress(sheet.progress.value)
        val sheetShowing = NowPlayingMotion.dismissKeepsOverlayUntilSettled(sheet.visible, sheetProgress)

        BackHandler(enabled = vm.stackDepth > 0 && !sheetShowing) { vm.back() }

        Box(Modifier.fillMaxSize().nowPlayingBackdrop(if (side) 0f else sheetProgress)) {
            Row(Modifier.fillMaxSize()) {
                if (rail) SideTabs(vm.tab, vm::selectTab)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (vm.library.scanning) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = YtRed, trackColor = Color.Transparent)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                        ScreenBody(vm, pane, allow, pick, battery, { adding = true }, { menuSong = it }, { deleting = it }, { creating = true; createFor = null })
                    }
                    if (!side && vm.now.hasMedia) MiniPlayer(vm) { vm.openNowPlaying() }
                    if (!rail) BottomTabs(vm.tab, vm::selectTab)
                }
                if (side) {
                    Box(Modifier.width(400.dp).fillMaxHeight().background(Bg)) {
                        NowPlaying(vm, wide = false, side = true, viewport = viewport, onClose = { vm.closeNowPlaying() }, onMenu = {
                            vm.now.songId?.let { id -> vm.library.index.byId[id] }?.let { menuSong = it }
                        })
                    }
                }
            }
        }

        if (!side) {
            NowPlayingScrim(sheetProgress)
            NowPlayingOverlay(
                vm = vm,
                sheet = sheet,
                wanted = overlayWanted,
                wide = MusicLayout.nowPlayingWide(windowDp),
                viewport = viewport,
                openRequest = vm.npRequest,
                onMenu = {
                    vm.now.songId?.let { id -> vm.library.index.byId[id] }?.let { menuSong = it }
                },
            )
        }

        SnackbarHost(
            snackHost,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (rail) 24.dp else 132.dp, start = 16.dp, end = 16.dp),
        ) { data ->
            Snackbar(snackbarData = data, containerColor = Elev, contentColor = Color.White)
        }
    }

    if (adding) {
        ModalBottomSheet(onDismissRequest = { adding = false }, containerColor = Sheet, contentColor = Color.White) {
            Text("Add music", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            SheetRow(Icons.Filled.Refresh, "Rescan Music folder") {
                adding = false
                vm.refresh()
            }
            SheetRow(Icons.Filled.Folder, "Pick a folder") {
                adding = false
                pick()
            }
            Text(
                "Songs stay where they already are. Nothing is copied into the app, so Android will not wipe them when storage gets tight.",
                color = Dim,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    val song = menuSong
    val playlistId = (vm.screen as? Screen.Playlist)?.id
    if (song != null) {
        val shown = vm.library.index.show(song)
        ModalBottomSheet(onDismissRequest = { menuSong = null }, containerColor = Sheet, contentColor = Color.White) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(song, shown.title, Modifier.size(48.dp), corner = 4.dp)
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(shown.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(shown.artist, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            SheetRow(Icons.Filled.SkipNext, "Play next") { menuSong = null; vm.playNext(song) }
            SheetRow(Icons.Filled.Queue, "Add to queue") { menuSong = null; vm.enqueue(song) }
            SheetRow(if (vm.isLiked(song.id)) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (vm.isLiked(song.id)) "Remove from Liked songs" else "Save to Liked songs") {
                menuSong = null
                vm.toggleLike(song.id)
            }
            if (playlistId != null && playlistId != "liked") {
                SheetRow(Icons.AutoMirrored.Filled.PlaylistAdd, "Remove from this playlist") {
                    menuSong = null
                    vm.removeFromPlaylist(playlistId, song.id)
                }
            }
            Text("Add to playlist", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            vm.library.playlists.filter { !it.system }.forEach { playlist ->
                Text(
                    playlist.name,
                    color = Color.White,
                    modifier = Modifier.fillMaxWidth().clickable {
                        menuSong = null
                        vm.addToPlaylist(playlist.id, song.id)
                    }.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
            SheetRow(Icons.Filled.Add, "New playlist") {
                menuSong = null
                createFor = song.id
                newName = ""
                creating = true
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            containerColor = Sheet,
            title = { Text("New playlist", color = Color.White) },
            text = {
                TextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    placeholder = { Text("Playlist name", color = Color(0xFF8D8D8D)) },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Bg,
                        unfocusedContainerColor = Bg,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = Color.White,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.createPlaylist(newName, createFor)
                    creating = false
                }) { Text("Save", color = Color.White) }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel", color = Dim) } },
        )
    }

    deleting?.let { playlist ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = Sheet,
            title = { Text("Delete ${playlist.name}?", color = Color.White) },
            text = { Text("The songs stay on the phone. Only the playlist is removed.", color = Dim) },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePlaylist(playlist.id)
                    deleting = null
                }) { Text("Delete", color = Color(0xFFFF9A9A)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel", color = Dim) } },
        )
    }
}

@Composable
private fun ScreenBody(
    vm: PlayerViewModel,
    pane: Pane,
    onAllow: () -> Unit,
    onPick: () -> Unit,
    onBattery: () -> Unit,
    onAdd: () -> Unit,
    onMenu: (Song) -> Unit,
    onDelete: (Playlist) -> Unit,
    onCreate: () -> Unit,
) {
    var lastDepth by remember { mutableIntStateOf(vm.stackDepth) }
    val depth = vm.stackDepth
    AnimatedContent(
        targetState = vm.screen,
        transitionSpec = {
            val tabs = targetState.isTab() && initialState.isTab()
            when {
                tabs -> fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                depth >= lastDepth && !targetState.isTab() -> {
                    (slideInHorizontally(tween(260)) { it / 7 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(220)) { -it / 12 } + fadeOut(tween(160)))
                }
                else -> {
                    (slideInHorizontally(tween(260)) { -it / 8 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(220)) { it / 10 } + fadeOut(tween(160)))
                }
            }
        },
        label = "screen",
    ) { screen ->
        when (screen) {
            Screen.Home -> HomeScreen(vm, pane, onAdd, onAllow, onPick, onMenu)
            Screen.Explore -> ExploreScreen(vm, pane, onMenu)
            Screen.Library -> LibraryScreen(vm, pane, onMenu, onAllow, onPick, onAdd, onCreate)
            is Screen.Album -> AlbumScreen(vm, screen.key, pane, onMenu)
            is Screen.Artist -> ArtistScreen(vm, screen.id, pane, onMenu)
            is Screen.Folder -> FolderScreen(vm, screen.key, pane, onMenu)
            is Screen.Playlist -> PlaylistScreen(vm, screen.id, pane, onMenu, onDelete)
            Screen.Settings -> SettingsScreen(vm, onAllow, onPick, onBattery)
        }
    }
    SideEffect { lastDepth = depth }
}

private fun Screen.isTab(): Boolean =
    this == Screen.Home || this == Screen.Explore || this == Screen.Library

@Composable
private fun SheetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).clickable(onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        Text(label, color = Color.White, modifier = Modifier.padding(start = 16.dp), fontSize = 15.sp)
    }
}
