package com.mattorres.music.data

import android.content.Context
import java.io.File

class PlayCountStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, FILE)
    private val tmp = File(context.applicationContext.filesDir, "$FILE.tmp")

    fun load(): PlayCountBook {
        if (!file.exists()) return PlayCountBook()
        return try {
            PlayCountBook.decode(file.readText())
        } catch (_: Exception) {
            PlayCountBook()
        }
    }

    fun save(book: PlayCountBook) {
        try {
            tmp.writeText(PlayCountBook.encode(book))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val FILE = "play-counts-v11.json"
    }
}
