package com.mattorres.music.playback

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.mattorres.music.MainActivity

/**
 * Process-wide ExoPlayer. The UI talks to this player directly so a song starts
 * even when Samsung blocks MediaSessionService or MediaController binding.
 */
object PlaybackEngine {
    @Volatile
    private var app: Application? = null

    @Volatile
    private var exo: ExoPlayer? = null

    @Volatile
    private var mediaSession: MediaSession? = null

    @Volatile
    var onPlaybackError: ((String) -> Unit)? = null

    private var errorStreak = 0

    fun start(application: Application) {
        app = application
        try {
            ensurePlayer(application)
        } catch (error: Throwable) {
            PlaybackDiagnostics.playerReady = false
            PlaybackDiagnostics.playerStartError = PlayerRecovery.describe(error)
        }
        tryAttachSession(application)
    }

    fun playerOrNull(): ExoPlayer? = exo

    fun sessionOrNull(): MediaSession? = mediaSession

    @Synchronized
    fun ensurePlayer(context: Context): ExoPlayer {
        exo?.let { return it }
        val created = buildPlayer(context.applicationContext)
        exo = created
        PlaybackDiagnostics.playerReady = true
        PlaybackDiagnostics.playerStartError = null
        return created
    }

    @Synchronized
    fun tryAttachSession(context: Context): MediaSession? {
        mediaSession?.let {
            PlaybackDiagnostics.sessionReady = true
            return it
        }
        return try {
            val player = ensurePlayer(context)
            val openApp = PendingIntent.getActivity(
                context.applicationContext,
                0,
                Intent(context.applicationContext, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val session = MediaSession.Builder(context.applicationContext, player)
                .setId("com.mattorres.music")
                .setSessionActivity(openApp)
                .build()
            mediaSession = session
            PlaybackDiagnostics.sessionReady = true
            PlaybackDiagnostics.sessionError = null
            session
        } catch (error: Throwable) {
            PlaybackDiagnostics.sessionReady = false
            PlaybackDiagnostics.sessionError = PlayerRecovery.describe(error)
            null
        }
    }

    fun tryStartSessionService(context: Context) {
        tryAttachSession(context)
        try {
            context.startService(Intent(context, PlaybackService::class.java))
        } catch (error: SecurityException) {
            rememberSessionError(error)
        } catch (error: IllegalStateException) {
            rememberSessionError(error)
        } catch (error: Exception) {
            if (Build.VERSION.SDK_INT >= 31 && error.javaClass.name == "android.app.ForegroundServiceStartNotAllowedException") {
                rememberSessionError(error)
            } else {
                rememberSessionError(error)
            }
        }
    }

    fun rememberSessionError(error: Throwable) {
        PlaybackDiagnostics.serviceReady = false
        PlaybackDiagnostics.sessionError = PlayerRecovery.describe(error)
    }

    private fun buildPlayer(context: Context): ExoPlayer {
        val player = ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    errorStreak = 0
                    PlaybackDiagnostics.lastPlaybackError = null
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                errorStreak += 1
                val title = player.currentMediaItem?.mediaMetadata?.title?.toString()
                val detail = PlayerRecovery.describePlayback(
                    errorCodeName = error.errorCodeName,
                    message = error.message,
                    cause = error.cause,
                    title = title,
                )
                PlaybackDiagnostics.lastPlaybackError = detail
                onPlaybackError?.invoke(detail)
                if (errorStreak > 8) {
                    player.pause()
                    return
                }
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
            }
        })
        return player
    }
}
