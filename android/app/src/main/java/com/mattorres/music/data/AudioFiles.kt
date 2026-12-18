package com.mattorres.music.data

object AudioFiles {
    val extensions = setOf("mp3", "m4a", "wav", "flac", "ogg", "aac", "opus")

    private val mimes = setOf(
        "audio/mpeg",
        "audio/mp3",
        "audio/mp4",
        "audio/x-m4a",
        "audio/m4a",
        "audio/wav",
        "audio/x-wav",
        "audio/wave",
        "audio/flac",
        "audio/x-flac",
        "audio/ogg",
        "audio/opus",
        "audio/aac",
        "audio/aac-adts",
        "audio/x-aac",
    )

    fun isAudio(name: String, mime: String = ""): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext in extensions) return true
        val normalized = mime.lowercase().substringBefore(';').trim()
        return normalized in mimes
    }
}
