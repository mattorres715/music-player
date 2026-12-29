package com.mattorres.music.ui

import android.app.Application
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mattorres.music.data.AppPrefs
import com.mattorres.music.data.AutoQueue
import com.mattorres.music.data.LibraryCache
import com.mattorres.music.data.LibraryIndex
import com.mattorres.music.data.LibraryRepository
import com.mattorres.music.data.Permissions
import com.mattorres.music.data.PlayCountBook
import com.mattorres.music.data.PlayCountStore
import com.mattorres.music.data.PlayCountTracker
import com.mattorres.music.data.Playlist
import com.mattorres.music.data.QueueOrder
import com.mattorres.music.data.SafeCollections
import com.mattorres.music.data.ScanSupport
import com.mattorres.music.data.Song
import com.mattorres.music.playback.ArtworkLoader
import com.mattorres.music.playback.PlaybackDiagnostics
import com.mattorres.music.playback.PlaybackEngine
import com.mattorres.music.playback.PlayerRecovery
import com.mattorres.music.playback.toMediaItem
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data object Explore : Screen
    data object Library : Screen
    data class Album(val key: String) : Screen
    data class Artist(val id: String) : Screen
    data class Folder(val key: String) : Screen
    data class Playlist(val id: String) : Screen
    data object Settings : Screen
}

data class LibraryUi(
    val scanning: Boolean = true,
    val enriching: Boolean = false,
    val audioPermission: Boolean = false,
    val songs: List<Song> = emptyList(),
    val index: LibraryIndex = LibraryIndex.empty(),
    val playlists: List<Playlist> = listOf(Playlist("liked", "Liked songs", emptyList(), true)),
    val cleanTitles: Boolean = true,
    val folders: List<String> = emptyList(),
    val warning: String? = null,
    val playerReady: Boolean = false,
    val playerError: String? = null,
    val sessionError: String? = null,
    val scanError: String? = null,
)

data class QueueRow(val index: Int, val songId: String, val title: String, val artist: String)

data class Now(
    val hasMedia: Boolean = false,
    val songId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val playing: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val queue: List<QueueRow> = emptyList(),
    val queueLeft: Int = 0,
)

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = AppPrefs(app)
    private val repository = LibraryRepository(app)
    private val cache = LibraryCache(app)
    private val playStore = PlayCountStore(app)
    private val playBook = playStore.load()
    private val playTracker = PlayCountTracker()
    private var player: ExoPlayer? = null
    private var scanGen = 0
    private var restored = false
    private var observing = false
    private val backStack = ArrayDeque<Screen>()

    var library by mutableStateOf(
        LibraryUi(
            cleanTitles = prefs.cleanTitles,
            playlists = prefs.playlists(),
            folders = prefs.folders(),
            audioPermission = Permissions.hasAudio(app),
            playerError = prefs.lastPlayerError,
            scanError = prefs.lastScanError,
        ),
    )
        private set
    var now by mutableStateOf(Now())
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var screen by mutableStateOf<Screen>(Screen.Home)
        private set
    var tab by mutableStateOf<Screen>(Screen.Home)
        private set
    var stackDepth by mutableIntStateOf(0)
        private set
    var chip by mutableStateOf("songs")
    var homeChip by mutableStateOf("all")
    var sort by mutableStateOf(prefs.sort)
    var query by mutableStateOf("")
    var npOpen by mutableStateOf(false)
    var npRequest by mutableIntStateOf(0)
        private set
    var snack by mutableStateOf<String?>(null)
        private set
    var playRevision by mutableIntStateOf(0)
        private set

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleRescan()
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            try {
                publish()
                maybeCountPlay(player)
                if (events.containsAny(
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_POSITION_DISCONTINUITY,
                    )
                ) {
                    persistQueue()
                }
            } catch (_: Exception) {
                // A queue snapshot must never take down Now Playing or Home.
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            playTracker.onMediaItem(mediaItem?.mediaId)
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                playTracker.onRepeatOrLoop(mediaItem?.mediaId)
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val current = player ?: return
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION &&
                current.repeatMode == Player.REPEAT_MODE_ONE
            ) {
                playTracker.onRepeatOrLoop(current.currentMediaItem?.mediaId)
            }
        }
    }

    init {
        restoreCache()
        refresh()
        watchStore()
        ensurePlayer()
        viewModelScope.launch {
            while (isActive) {
                val current = player
                if (current != null) {
                    positionMs = current.currentPosition.coerceAtLeast(0L)
                    val duration = current.duration
                    durationMs = if (duration > 0) duration else 0L
                }
                delay(if (current?.isPlaying == true) 250 else 800)
            }
        }
    }

    fun ensurePlayer() {
        val app = getApplication<Application>()
        try {
            val ready = PlaybackEngine.ensurePlayer(app)
            if (player !== ready) {
                try {
                    player?.removeListener(listener)
                } catch (_: Exception) {
                }
                player = ready
                ready.addListener(listener)
            }
            PlaybackEngine.onPlaybackError = { detail -> rememberPlaybackError(detail) }
            prefs.lastPlayerError = PlaybackDiagnostics.lastPlaybackError
            library = library.copy(
                playerReady = true,
                playerError = PlaybackDiagnostics.lastPlaybackError ?: prefs.lastPlayerError,
                sessionError = PlaybackDiagnostics.sessionError,
            )
            publish()
            tryRestore()
        } catch (error: Exception) {
            val detail = PlayerRecovery.describe(error)
            prefs.lastPlayerError = detail
            PlaybackDiagnostics.playerStartError = detail
            library = library.copy(playerReady = false, playerError = detail)
        }
    }

    fun onForeground() {
        val granted = Permissions.hasAudio(getApplication())
        val gained = granted && !library.audioPermission
        library = library.copy(audioPermission = granted)
        watchStore()
        if (gained) refresh()
        ensurePlayer()
    }

    fun consumeSnack() {
        snack = null
    }

    fun message(text: String) {
        snack = text
    }

    fun selectTab(next: Screen) {
        backStack.clear()
        stackDepth = 0
        screen = next
        tab = next
    }

    fun open(next: Screen) {
        backStack.addLast(screen)
        stackDepth = backStack.size
        screen = next
    }

    fun back() {
        if (backStack.isEmpty()) return
        screen = backStack.removeLast()
        stackDepth = backStack.size
    }

    fun seeAll(nextChip: String) {
        chip = nextChip
        selectTab(Screen.Library)
    }

    fun setSortMode(next: String) {
        sort = next
        prefs.sort = next
    }

    fun setClean(on: Boolean) {
        prefs.cleanTitles = on
        library = library.copy(cleanTitles = on, index = LibraryIndex.build(library.songs, on))
    }

    fun onPermission(granted: Boolean) {
        library = library.copy(audioPermission = granted || Permissions.hasAudio(getApplication()))
        watchStore()
        refresh()
    }

    fun addFolder(uri: String) {
        prefs.addFolder(uri)
        refresh()
        snack = "Folder added"
    }

    fun removeFolder(uri: String) {
        try {
            getApplication<Application>().contentResolver.releasePersistableUriPermission(
                Uri.parse(uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: Exception) {
        }
        prefs.removeFolder(uri)
        refresh()
    }

    fun refresh() {
        val gen = ++scanGen
        viewModelScope.launch {
            library = library.copy(scanning = true, scanError = library.scanError)
            ArtworkLoader.clearMissing()
            val trees = prefs.folders()
            val previous = library.songs.ifEmpty { withContext(Dispatchers.IO) { cache.load() } }
            if (previous.isNotEmpty() && library.songs.isEmpty()) {
                publishSongs(previous, scanning = true, enriching = false, folders = trees, warning = library.warning, scanError = library.scanError)
            }
            val result = try {
                withContext(Dispatchers.IO) { repository.listLibrary(trees) }
            } catch (error: Exception) {
                val reason = error.message ?: error.javaClass.simpleName
                prefs.lastScanError = reason
                if (gen != scanGen) return@launch
                if (previous.isNotEmpty()) {
                    publishSongs(
                        songs = previous,
                        scanning = false,
                        enriching = false,
                        folders = trees,
                        warning = "The library scan failed. Showing the last saved songs.",
                        scanError = reason,
                    )
                } else {
                    library = library.copy(
                        scanning = false,
                        audioPermission = Permissions.hasAudio(getApplication()),
                        folders = trees,
                        warning = "The library scan failed. Showing the last saved songs.",
                        scanError = reason,
                    )
                }
                return@launch
            }
            if (gen != scanGen) return@launch
            val songs = ScanSupport.publishListing(previous, result.songs, result.listingOk)
            publishSongs(
                songs = songs,
                scanning = false,
                enriching = songs.isNotEmpty(),
                folders = trees,
                warning = result.warnings.firstOrNull(),
                scanError = if (result.listingOk) null else result.warnings.firstOrNull(),
            )
            prefs.lastScanError = library.scanError
            if (result.listingOk) {
                withContext(Dispatchers.IO) { cache.save(songs) }
            }
            tryRestore()
            if (songs.isEmpty()) {
                library = library.copy(enriching = false)
                return@launch
            }
            val enriched = try {
                withContext(Dispatchers.IO) { repository.enrich(songs) }
            } catch (error: Exception) {
                prefs.lastScanError = error.message ?: error.javaClass.simpleName
                songs
            }
            if (gen != scanGen) return@launch
            publishSongs(
                songs = enriched,
                scanning = false,
                enriching = false,
                folders = trees,
                warning = result.warnings.firstOrNull(),
                scanError = library.scanError,
            )
            withContext(Dispatchers.IO) { cache.save(enriched) }
            tryRestore()
        }
    }

    private fun restoreCache() {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { cache.load() }
            if (cached.isEmpty() || library.songs.isNotEmpty()) return@launch
            publishSongs(
                songs = cached,
                scanning = true,
                enriching = false,
                folders = library.folders,
                warning = library.warning,
                scanError = library.scanError,
            )
            tryRestore()
        }
    }

    private fun publishSongs(
        songs: List<Song>,
        scanning: Boolean,
        enriching: Boolean,
        folders: List<String>,
        warning: String?,
        scanError: String?,
    ) {
        val clean = library.cleanTitles
        library = library.copy(
            scanning = scanning,
            enriching = enriching,
            audioPermission = Permissions.hasAudio(getApplication()),
            songs = songs,
            index = LibraryIndex.build(songs, clean),
            folders = folders,
            warning = warning,
            scanError = scanError,
        )
    }

    private var rescanJob: kotlinx.coroutines.Job? = null
    private fun scheduleRescan() {
        rescanJob?.cancel()
        rescanJob = viewModelScope.launch {
            delay(1200)
            refresh()
        }
    }

    fun playCount(song: Song): Int {
        playRevision
        return playBook.countFor(song)
    }

    fun mostReplayed(limit: Int = 12): List<Song> {
        playRevision
        return playBook.mostReplayed(library.songs, limit)
    }

    fun quickPicks(): List<Song> = mostReplayed(12)

    fun sortedSongs(): List<Song> {
        val index = library.index
        return when (sort) {
            "recent" -> index.recent
            "artist" -> index.songList.sortedWith(
                compareBy({ index.show(it).artist.lowercase() }, { index.show(it).title.lowercase() }),
            )
            else -> index.songList
        }
    }

    fun isLiked(id: String): Boolean =
        library.playlists.firstOrNull { it.id == "liked" }?.songIds?.contains(id) == true

    fun toggleLike(songId: String) {
        val lists = library.playlists.toMutableList()
        val index = lists.indexOfFirst { it.id == "liked" }
        val current = if (index >= 0) lists[index] else Playlist("liked", "Liked songs", emptyList(), true)
        val ids = current.songIds.toMutableList()
        val added = if (!ids.remove(songId)) {
            ids.add(0, songId)
            true
        } else {
            false
        }
        val updated = current.copy(songIds = ids)
        if (index >= 0) lists[index] = updated else lists.add(0, updated)
        savePlaylists(lists)
        snack = if (added) "Saved to Liked songs" else "Removed from Liked songs"
    }

    fun createPlaylist(name: String, songId: String? = null) {
        val title = name.trim().ifBlank { "Playlist" }
        val id = "pl-" + UUID.randomUUID()
        val ids = listOfNotNull(songId)
        savePlaylists(library.playlists + Playlist(id, title, ids, false))
        snack = "Saved \"$title\""
    }

    fun addToPlaylist(playlistId: String, songId: String) {
        val name = library.playlists.firstOrNull { it.id == playlistId }?.name ?: "playlist"
        savePlaylists(
            library.playlists.map { playlist ->
                if (playlist.id != playlistId || songId in playlist.songIds) playlist
                else playlist.copy(songIds = playlist.songIds + songId)
            },
        )
        snack = "Added to $name"
    }

    fun removeFromPlaylist(playlistId: String, songId: String) {
        savePlaylists(
            library.playlists.map { playlist ->
                if (playlist.id == playlistId) playlist.copy(songIds = playlist.songIds.filterNot { it == songId })
                else playlist
            },
        )
    }

    fun deletePlaylist(id: String) {
        if (id == "liked") return
        savePlaylists(library.playlists.filterNot { it.id == id })
        val current = screen
        if (current is Screen.Playlist && current.id == id) back()
    }

    fun play(songs: List<Song>, startId: String?, shuffle: Boolean) {
        if (songs.isEmpty() && library.songs.isEmpty()) return
        val plan = AutoQueue.build(
            context = songs,
            startId = startId,
            shuffle = shuffle,
            library = library.songs,
            maxUpcoming = if (shuffle) library.songs.size.coerceAtLeast(AutoQueue.MAX_UPCOMING) else AutoQueue.MAX_UPCOMING,
        )
        if (plan.queue.isEmpty()) return
        val current = readyPlayer() ?: return
        startPlayback(current, plan.queue, plan.startIndex, shuffle)
        publish()
        openNowPlaying()
    }

    fun shuffleAll() {
        play(library.songs, null, true)
    }

    fun openNowPlaying() {
        val loaded = now.hasMedia || (player?.mediaItemCount ?: 0) > 0
        if (!loaded) return
        npOpen = true
        npRequest += 1
    }

    fun closeNowPlaying() {
        npOpen = false
    }

    fun playNext(song: Song) {
        val current = readyPlayer()
        if (current == null || current.mediaItemCount == 0) {
            play(listOf(song), song.id, false)
            return
        }
        val at = (SafeCollections.boundedIndex(current.currentMediaItemIndex, current.mediaItemCount) + 1)
            .coerceAtMost(current.mediaItemCount.coerceAtLeast(0))
        current.addMediaItem(at, song.toMediaItem(library.cleanTitles))
        snack = "Playing next"
    }

    fun enqueue(song: Song) {
        val current = readyPlayer()
        if (current == null || current.mediaItemCount == 0) {
            play(listOf(song), song.id, false)
            return
        }
        current.addMediaItem(song.toMediaItem(library.cleanTitles))
        snack = "Added to queue"
    }

    fun jump(index: Int) {
        val current = player ?: return
        if (index !in 0 until current.mediaItemCount) return
        current.seekTo(index, 0)
        current.play()
        keepBackgroundSession()
    }

    fun removeQueued(index: Int) {
        val current = player ?: return
        if (index in 0 until current.mediaItemCount && index != current.currentMediaItemIndex) {
            current.removeMediaItem(index)
        }
    }

    fun toggle() {
        val current = readyPlayer() ?: return
        if (current.isPlaying) current.pause() else {
            current.play()
            keepBackgroundSession()
        }
    }

    fun next() {
        player?.seekToNext()
        keepBackgroundSession()
    }

    fun prev() {
        player?.seekToPrevious()
    }

    fun seek(position: Long) {
        player?.seekTo(position.coerceAtLeast(0L))
    }

    fun toggleShuffle() {
        player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun cycleRepeat() {
        val current = player ?: return
        current.repeatMode = when (current.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private fun savePlaylists(lists: List<Playlist>) {
        prefs.savePlaylists(lists)
        library = library.copy(playlists = lists)
    }

    private fun readyPlayer(): ExoPlayer? {
        player?.let { return it }
        ensurePlayer()
        return player
    }

    private fun startPlayback(current: ExoPlayer, songs: List<Song>, start: Int, shuffle: Boolean) {
        current.shuffleModeEnabled = shuffle
        current.setMediaItems(
            songs.map { it.toMediaItem(library.cleanTitles) },
            SafeCollections.boundedIndex(start, songs.size),
            0L,
        )
        current.prepare()
        current.play()
        keepBackgroundSession()
    }

    private fun keepBackgroundSession() {
        try {
            PlaybackEngine.tryStartSessionService(getApplication())
        } catch (error: Exception) {
            PlaybackEngine.rememberSessionError(error)
        }
        library = library.copy(sessionError = PlaybackDiagnostics.sessionError)
    }

    private fun rememberPlaybackError(detail: String) {
        prefs.lastPlayerError = detail
        library = library.copy(playerError = detail, sessionError = PlaybackDiagnostics.sessionError)
        snack = detail
    }

    private fun tryRestore() {
        if (restored) return
        val current = player ?: return
        if (current.mediaItemCount > 0) {
            restored = true
            return
        }
        val ids = prefs.queueIds()
        if (ids.isEmpty()) {
            restored = true
            return
        }
        val songs = ids.mapNotNull { library.index.byId[it] }
        if (songs.isEmpty()) {
            if (!library.scanning && library.songs.isNotEmpty()) restored = true
            return
        }
        restored = true
        val index = SafeCollections.boundedIndex(prefs.queueIndex(), songs.size)
        current.setMediaItems(songs.map { it.toMediaItem(library.cleanTitles) }, index, prefs.queuePos().coerceAtLeast(0L))
        current.prepare()
    }

    private fun publish() {
        val current = player ?: return
        val item = current.currentMediaItem
        val meta = item?.mediaMetadata
        val count = current.mediaItemCount.coerceAtLeast(0)
        val currentIndex = current.currentMediaItemIndex
        val timeline = current.currentTimeline
        val upcoming = QueueOrder.upcomingIndices(
            currentIndex = currentIndex,
            mediaItemCount = count,
            shuffleModeEnabled = current.shuffleModeEnabled,
        ) { from ->
            if (timeline.isEmpty) {
                -1
            } else {
                val next = timeline.getNextWindowIndex(from, current.repeatMode, current.shuffleModeEnabled)
                if (next == C.INDEX_UNSET) -1 else next
            }
        }
        val queue = SafeCollections.arrayList<QueueRow>(upcoming.size)
        for (i in upcoming) {
            val media = current.getMediaItemAt(i)
            queue += QueueRow(
                index = i,
                songId = media.mediaId,
                title = media.mediaMetadata.title?.toString().orEmpty().ifBlank { "Unknown" },
                artist = media.mediaMetadata.artist?.toString().orEmpty(),
            )
        }
        now = Now(
            hasMedia = count > 0,
            songId = item?.mediaId,
            title = meta?.title?.toString().orEmpty(),
            artist = meta?.artist?.toString().orEmpty(),
            album = meta?.albumTitle?.toString().orEmpty(),
            playing = current.isPlaying,
            shuffle = current.shuffleModeEnabled,
            repeat = current.repeatMode,
            queue = queue,
            queueLeft = if (count <= 0) 0 else upcoming.size.let { shown ->
                if (current.shuffleModeEnabled) shown else (count - SafeCollections.boundedIndex(currentIndex, count) - 1).coerceAtLeast(0)
            },
        )
    }

    private fun persistQueue() {
        val current = player ?: return
        val count = current.mediaItemCount
        if (count <= 0) return
        val ids = SafeCollections.arrayList<String>(count)
        for (i in 0 until count) ids += current.getMediaItemAt(i).mediaId
        prefs.saveQueue(ids, SafeCollections.boundedIndex(current.currentMediaItemIndex, count), current.currentPosition)
    }

    private fun maybeCountPlay(current: Player) {
        val mediaId = current.currentMediaItem?.mediaId
        playTracker.onMediaItem(mediaId)
        if (!playTracker.onPlaying(mediaId, current.isPlaying)) return
        val song = mediaId?.let { library.index.byId[it] } ?: songFromPlayer(current) ?: return
        playBook.record(song, System.currentTimeMillis())
        playStore.save(playBook)
        playRevision += 1
    }

    private fun songFromPlayer(current: Player): Song? {
        val item = current.currentMediaItem ?: return null
        val uri = item.localConfiguration?.uri?.toString().orEmpty()
        return Song(
            id = item.mediaId,
            uri = uri,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
            albumArtist = "",
            filename = uri.substringAfterLast('/'),
            folderKey = "",
            folderName = "",
        )
    }

    private fun watchStore() {
        if (observing || !Permissions.hasAudio(getApplication())) return
        getApplication<Application>().contentResolver.registerContentObserver(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            true,
            observer,
        )
        observing = true
    }

    override fun onCleared() {
        if (observing) {
            getApplication<Application>().contentResolver.unregisterContentObserver(observer)
        }
        try {
            player?.removeListener(listener)
        } catch (_: Exception) {
        }
        if (PlaybackEngine.onPlaybackError != null) {
            PlaybackEngine.onPlaybackError = null
        }
        player = null
        super.onCleared()
    }
}
