package com.mattorres.music.playback

object PlaybackDiagnostics {
    @Volatile
    var playerStartError: String? = null

    @Volatile
    var lastPlaybackError: String? = null

    @Volatile
    var sessionError: String? = null

    @Volatile
    var playerReady: Boolean = false

    @Volatile
    var serviceReady: Boolean = false

    @Volatile
    var sessionReady: Boolean = false
}
