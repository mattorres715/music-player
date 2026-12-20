package com.mattorres.music.data

import android.content.Context
import java.io.File

class LibraryCache(context: Context) {
    private val file = File(context.applicationContext.filesDir, "library-v9.json")

    fun load(): List<Song> {
        if (!file.exists()) return emptyList()
        return try {
            LibraryCatalog.decode(file.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(songs: List<Song>) {
        try {
            val tmp = File(file.parentFile, "library-v9.json.tmp")
            tmp.writeText(LibraryCatalog.encode(songs))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }
}
