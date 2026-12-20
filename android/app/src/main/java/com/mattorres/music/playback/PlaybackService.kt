package com.mattorres.music.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.mattorres.music.MainActivity
import com.mattorres.music.R

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var player: ExoPlayer? = null
    private var errorStreak = 0

    override fun onCreate() {
        super.onCreate()
        try {
            ensureSession()
        } catch (error: Throwable) {
            PlaybackDiagnostics.playerStartError = PlayerRecovery.describe(error)
            PlaybackDiagnostics.serviceReady = false
            try {
                ensureSession()
            } catch (retry: Throwable) {
                PlaybackDiagnostics.playerStartError = PlayerRecovery.describe(retry)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        if (session == null) {
            try {
                ensureSession()
            } catch (error: Throwable) {
                PlaybackDiagnostics.playerStartError = PlayerRecovery.describe(error)
            }
        }
        return session
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exo = player
        val ongoing = exo != null &&
            exo.playWhenReady &&
            exo.mediaItemCount > 0 &&
            exo.playbackState != Player.STATE_ENDED
        if (!ongoing) stopSelf()
    }

    override fun onDestroy() {
        try {
            session?.release()
        } catch (_: Throwable) {
        }
        try {
            player?.release()
        } catch (_: Throwable) {
        }
        session = null
        player = null
        PlaybackDiagnostics.serviceReady = false
        super.onDestroy()
    }

    @Synchronized
    private fun ensureSession() {
        if (session != null && player != null) {
            PlaybackDiagnostics.serviceReady = true
            return
        }
        val exo = player ?: buildPlayer().also { player = it }
        attachNotification()
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, exo)
            .setId("com.mattorres.music")
            .setSessionActivity(openApp)
            .build()
        PlaybackDiagnostics.serviceReady = true
        PlaybackDiagnostics.playerStartError = null
    }

    private fun buildPlayer(): ExoPlayer {
        val exo = ExoPlayer.Builder(this)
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
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) errorStreak = 0
            }

            override fun onPlayerError(error: PlaybackException) {
                errorStreak += 1
                if (errorStreak > 8) {
                    exo.pause()
                    return
                }
                if (exo.hasNextMediaItem()) {
                    exo.seekToNextMediaItem()
                    exo.prepare()
                    exo.play()
                }
            }
        })
        return exo
    }

    private fun attachNotification() {
        try {
            val notification = DefaultMediaNotificationProvider.Builder(this)
                .setChannelId("music_playback")
                .setChannelName(R.string.playback_channel)
                .build()
            notification.setSmallIcon(R.drawable.ic_stat_music)
            setMediaNotificationProvider(notification)
        } catch (error: Throwable) {
            PlaybackDiagnostics.playerStartError = PlayerRecovery.describe(error)
        }
    }
}
