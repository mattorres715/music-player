package com.mattorres.music

import com.mattorres.music.data.AudioFiles
import com.mattorres.music.data.LibraryRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFilesTest {
    @Test
    fun acceptsLibraryExtensionsAndRejectsOtherFiles() {
        listOf("mp3", "m4a", "wav", "flac", "ogg", "aac", "opus").forEach { ext ->
            assertTrue(ext, AudioFiles.isAudio("song.$ext"))
        }
        assertTrue(AudioFiles.isAudio("voice.m4a", "audio/mp4"))
        assertFalse(AudioFiles.isAudio("notes.txt"))
        assertFalse(AudioFiles.isAudio("cover.jpg", "image/jpeg"))
        assertFalse(AudioFiles.isAudio("playlist.m3u"))
    }

    @Test
    fun relativeMusicPathsKeepSubfolders() {
        assertEquals("Music" to "Music", LibraryRepository.folderFromRelative("Music/"))
        assertEquals("Music/Rock" to "Rock", LibraryRepository.folderFromRelative("Music/Rock/"))
        assertEquals("Music/Live", LibraryRepository.relativeFromData("/storage/emulated/0/Music/Live/a.mp3"))
    }
}
