package com.mattorres.music.data

import android.content.Context
import java.io.File

class LibraryCache(context: Context) {
    private val dir = context.applicationContext.filesDir
    private val file = File(dir, LibraryCacheFiles.CURRENT)

    fun load(): List<Song> {
        for (name in LibraryCacheFiles.LOAD_ORDER) {
            val candidate = File(dir, name)
            val songs = read(candidate)
            if (songs.isNotEmpty()) return songs
        }
        return emptyList()
    }

    fun save(songs: List<Song>) {
        try {
            val tmp = File(dir, LibraryCacheFiles.CURRENT_TMP)
            tmp.writeText(LibraryCatalog.encode(songs))
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun read(candidate: File): List<Song> {
        if (!candidate.exists()) return emptyList()
        return try {
            LibraryCatalog.decode(candidate.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }
}

object LibraryCacheFiles {
    const val CURRENT = "library-v10.json"
    const val CURRENT_TMP = "library-v10.json.tmp"
    val LOAD_ORDER = listOf(CURRENT, "library-v9.json")
}
