package com.mattorres.music.ui

import android.app.Application
import android.content.ComponentName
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.mattorres.music.data.AppPrefs
import com.mattorres.music.data.LibraryIndex
import com.mattorres.music.data.LibraryRepository
import com.mattorres.music.data.Permissions
import com.mattorres.music.data.Playlist
import com.mattorres.music.data.Song
import com.mattorres.music.playback.ArtworkLoader
import com.mattorres.music.playback.PlaybackService
import com.mattorres.music.playback.toMediaItem
import java.util.UUID
import kotlin.random.Random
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
    val audioPermission: Boolean = false,
    val songs: List<Song> = emptyList(),
    val index: LibraryIndex = LibraryIndex.empty(),
    val playlists: List<Playlist> = listOf(Playlist("liked", "Liked songs", emptyList(), true)),
    val cleanTitles: Boolean = true,
    val folders: List<String> = emptyList(),
    val warning: String? = null,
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
    private var controller: MediaController? = null
    private var scanGen = 0
    private var restored = false
    private var observing = false
    private var pending: Pending? = null
    private var picksCache: List<Song> = emptyList()
    private var picksStamp = Int.MIN_VALUE
    private val backStack = ArrayDeque<Screen>()

    var library by mutableStateOf(
        LibraryUi(
            cleanTitles = prefs.cleanTitles,
            playlists = prefs.playlists(),
            folders = prefs.folders(),
            audioPermission = Permissions.hasAudio(app),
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
    var snack by mutableStateOf<String?>(null)
        private set

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleRescan()
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish()
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_POSITION_DISCONTINUITY,
                )
            ) {
                persistQueue()
            }
        }
    }

    init {
        refresh()
        watchStore()
        connect()
        viewModelScope.launch {
            while (isActive) {
                val player = controller
                if (player != null) {
                    positionMs = player.currentPosition.coerceAtLeast(0L)
                    val duration = player.duration
                    durationMs = if (duration > 0) duration else 0L
                }
                delay(if (player?.isPlaying == true) 250 else 800)
            }
        }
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
        picksStamp = Int.MIN_VALUE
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
            library = library.copy(scanning = true)
            ArtworkLoader.clearMissing()
            val trees = prefs.folders()
            val result = withContext(Dispatchers.IO) { repository.scan(trees) }
            if (gen != scanGen) return@launch
            val clean = library.cleanTitles
            library = library.copy(
                scanning = false,
                audioPermission = Permissions.hasAudio(getApplication()),
                songs = result.songs,
                index = LibraryIndex.build(result.songs, clean),
                folders = trees,
                warning = result.warnings.firstOrNull(),
            )
            picksStamp = Int.MIN_VALUE
            tryRestore()
        }
    }

    private var rescanJob: kotlinx.coroutines.Job? = null
    private fun scheduleRescan() {
        rescanJob?.cancel()
        rescanJob = viewModelScope.launch {
            delay(1200)
            refresh()
        }
    }

    fun quickPicks(): List<Song> {
        val songs = library.songs
        if (picksStamp != songs.size) {
            picksStamp = songs.size
            picksCache = if (songs.isEmpty()) {
                emptyList()
            } else {
                val seed = songs.size * 31L xor songs.first().id.hashCode().toLong() xor songs.last().id.hashCode().toLong()
                songs.shuffled(Random(seed)).take(12)
            }
        }
        return picksCache
    }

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
        if (songs.isEmpty()) return
        val start = if (shuffle) {
            Random.nextInt(songs.size)
        } else {
            songs.indexOfFirst { it.id == startId }.let { if (it < 0) 0 else it }
        }
        val player = controller
        if (player == null) {
            pending = Pending(songs, start, shuffle)
            snack = "Starting player…"
            return
        }
        startPlayback(player, songs, start, shuffle)
        npOpen = true
    }

    fun shuffleAll() {
        play(library.songs, null, true)
    }

    fun playNext(song: Song) {
        val player = controller
        if (player == null || player.mediaItemCount == 0) {
            play(listOf(song), song.id, false)
            return
        }
        val at = (player.currentMediaItemIndex + 1).coerceAtMost(player.mediaItemCount)
        player.addMediaItem(at, song.toMediaItem(library.cleanTitles))
        snack = "Playing next"
    }

    fun enqueue(song: Song) {
        val player = controller
        if (player == null || player.mediaItemCount == 0) {
            play(listOf(song), song.id, false)
            return
        }
        player.addMediaItem(song.toMediaItem(library.cleanTitles))
        snack = "Added to queue"
    }

    fun jump(index: Int) {
        val player = controller ?: return
        if (index !in 0 until player.mediaItemCount) return
        player.seekTo(index, 0)
        player.play()
    }

    fun removeQueued(index: Int) {
        val player = controller ?: return
        if (index in 0 until player.mediaItemCount && index != player.currentMediaItemIndex) {
            player.removeMediaItem(index)
        }
    }

    fun toggle() {
        val player = controller ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun next() {
        controller?.seekToNext()
    }

    fun prev() {
        controller?.seekToPrevious()
    }

    fun seek(position: Long) {
        controller?.seekTo(position.coerceAtLeast(0L))
    }

    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun cycleRepeat() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private fun savePlaylists(lists: List<Playlist>) {
        prefs.savePlaylists(lists)
        library = library.copy(playlists = lists)
    }

    private fun startPlayback(player: MediaController, songs: List<Song>, start: Int, shuffle: Boolean) {
        player.shuffleModeEnabled = shuffle
        player.setMediaItems(songs.map { it.toMediaItem(library.cleanTitles) }, start.coerceIn(0, songs.lastIndex), 0L)
        player.prepare()
        player.play()
    }

    private fun connect() {
        val app = getApplication<Application>()
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener(
            {
                try {
                    val player = future.get()
                    controller = player
                    player.addListener(listener)
                    publish()
                    pending?.let { queued ->
                        pending = null
                        startPlayback(player, queued.songs, queued.start, queued.shuffle)
                        npOpen = true
                    }
                    tryRestore()
                } catch (_: Exception) {
                    snack = "Player didn't start. Reopen Music and try again."
                }
            },
            ContextCompat.getMainExecutor(app),
        )
    }

    private fun tryRestore() {
        if (restored) return
        val player = controller ?: return
        if (player.mediaItemCount > 0) {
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
        val index = prefs.queueIndex().coerceIn(0, songs.lastIndex)
        player.setMediaItems(songs.map { it.toMediaItem(library.cleanTitles) }, index, prefs.queuePos().coerceAtLeast(0L))
        player.prepare()
    }

    private fun publish() {
        val player = controller ?: return
        val item = player.currentMediaItem
        val meta = item?.mediaMetadata
        val start = player.currentMediaItemIndex + 1
        val end = minOf(player.mediaItemCount, start + 100)
        val queue = ArrayList<QueueRow>(end - start)
        for (i in start until end) {
            val media = player.getMediaItemAt(i)
            queue += QueueRow(
                index = i,
                songId = media.mediaId,
                title = media.mediaMetadata.title?.toString().orEmpty().ifBlank { "Unknown" },
                artist = media.mediaMetadata.artist?.toString().orEmpty(),
            )
        }
        now = Now(
            hasMedia = player.mediaItemCount > 0,
            songId = item?.mediaId,
            title = meta?.title?.toString().orEmpty(),
            artist = meta?.artist?.toString().orEmpty(),
            album = meta?.albumTitle?.toString().orEmpty(),
            playing = player.isPlaying,
            shuffle = player.shuffleModeEnabled,
            repeat = player.repeatMode,
            queue = queue,
            queueLeft = (player.mediaItemCount - player.currentMediaItemIndex - 1).coerceAtLeast(0),
        )
    }

    private fun persistQueue() {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return
        val ids = ArrayList<String>(player.mediaItemCount)
        for (i in 0 until player.mediaItemCount) ids += player.getMediaItemAt(i).mediaId
        prefs.saveQueue(ids, player.currentMediaItemIndex, player.currentPosition)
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
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        super.onCleared()
    }

    private data class Pending(val songs: List<Song>, val start: Int, val shuffle: Boolean)
}
