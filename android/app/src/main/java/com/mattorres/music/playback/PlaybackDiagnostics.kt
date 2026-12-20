package com.mattorres.music.playback

object PlaybackDiagnostics {
    @Volatile
    var playerStartError: String? = null

    @Volatile
    var serviceReady: Boolean = false
}
