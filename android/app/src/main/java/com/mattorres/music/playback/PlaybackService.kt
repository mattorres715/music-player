package com.mattorres.music.playback

import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.mattorres.music.R

/**
 * Optional lock-screen / notification layer. Playback already runs on the
 * in-process ExoPlayer, so a blocked foreground promotion must not stop audio.
 */
class PlaybackService : MediaSessionService() {
    private var sessionAdded = false

    override fun onCreate() {
        super.onCreate()
        try {
            attachSession()
        } catch (error: Throwable) {
            PlaybackEngine.rememberSessionError(error)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return try {
            attachSession()
        } catch (error: Throwable) {
            PlaybackEngine.rememberSessionError(error)
            PlaybackEngine.sessionOrNull()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exo = PlaybackEngine.playerOrNull()
        val ongoing = exo != null &&
            exo.playWhenReady &&
            exo.mediaItemCount > 0 &&
            exo.playbackState != Player.STATE_ENDED
        if (!ongoing) stopSelf()
    }

    override fun onDestroy() {
        PlaybackDiagnostics.serviceReady = false
        super.onDestroy()
    }

    private fun attachSession(): MediaSession? {
        val session = PlaybackEngine.tryAttachSession(this) ?: return null
        if (!sessionAdded) {
            try {
                addSession(session)
                sessionAdded = true
            } catch (error: Throwable) {
                PlaybackEngine.rememberSessionError(error)
            }
        }
        attachNotification()
        PlaybackDiagnostics.serviceReady = true
        return session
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
            PlaybackEngine.rememberSessionError(error)
        }
    }
}
