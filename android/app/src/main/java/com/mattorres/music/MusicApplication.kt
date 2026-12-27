package com.mattorres.music

import android.app.Application
import com.mattorres.music.playback.PlaybackEngine

class MusicApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PlaybackEngine.start(this)
    }
}
