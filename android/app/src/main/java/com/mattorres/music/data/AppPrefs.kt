package com.mattorres.music.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class AppPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("music_v7", Context.MODE_PRIVATE)

    var cleanTitles: Boolean
        get() = prefs.getBoolean("clean", true)
        set(value) { prefs.edit().putBoolean("clean", value).apply() }

    var sort: String
        get() = prefs.getString("sort", "title") ?: "title"
        set(value) { prefs.edit().putString("sort", value).apply() }

    fun folders(): List<String> = prefs.getStringSet(FOLDERS, emptySet())?.toList()?.sorted().orEmpty()

    fun addFolder(uri: String) {
        prefs.edit().putStringSet(FOLDERS, folders().toMutableSet().apply { add(uri) }).apply()
    }

    fun removeFolder(uri: String) {
        prefs.edit().putStringSet(FOLDERS, folders().toMutableSet().apply { remove(uri) }).apply()
    }

    fun playlists(): List<Playlist> {
        val raw = prefs.getString(PLAYLISTS, null) ?: return listOf(liked())
        return try {
            val array = JSONArray(raw)
            val out = SafeCollections.arrayList<Playlist>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val ids = obj.optJSONArray("songIds") ?: JSONArray()
                val songIds = SafeCollections.arrayList<String>(ids.length())
                for (j in 0 until ids.length()) songIds += ids.getString(j)
                out += Playlist(
                    id = obj.getString("id"),
                    name = obj.optString("name", "Playlist"),
                    songIds = songIds,
                    system = obj.optBoolean("system", false),
                )
            }
            if (out.none { it.id == LIKED }) out.add(0, liked())
            out
        } catch (_: Exception) {
            listOf(liked())
        }
    }

    fun savePlaylists(lists: List<Playlist>) {
        val array = JSONArray()
        for (playlist in lists) {
            val ids = JSONArray()
            playlist.songIds.forEach { ids.put(it) }
            array.put(
                JSONObject()
                    .put("id", playlist.id)
                    .put("name", playlist.name)
                    .put("songIds", ids)
                    .put("system", playlist.system),
            )
        }
        prefs.edit().putString(PLAYLISTS, array.toString()).apply()
    }

    fun queueIds(): List<String> =
        prefs.getString(QUEUE, null)?.lineSequence()?.filter { it.isNotBlank() }?.toList().orEmpty()

    fun queueIndex(): Int = prefs.getInt(QUEUE_INDEX, 0)

    fun queuePos(): Long = prefs.getLong(QUEUE_POS, 0L)

    fun saveQueue(ids: List<String>, index: Int, positionMs: Long) {
        prefs.edit()
            .putString(QUEUE, ids.joinToString("\n"))
            .putInt(QUEUE_INDEX, index)
            .putLong(QUEUE_POS, positionMs)
            .apply()
    }

    var lastPlayerError: String?
        get() = prefs.getString(PLAYER_ERROR, null)
        set(value) {
            prefs.edit().putString(PLAYER_ERROR, value).apply()
        }

    var lastScanError: String?
        get() = prefs.getString(SCAN_ERROR, null)
        set(value) {
            prefs.edit().putString(SCAN_ERROR, value).apply()
        }

    private fun liked() = Playlist(id = LIKED, name = "Liked songs", songIds = emptyList(), system = true)

    private companion object {
        const val FOLDERS = "trees"
        const val PLAYLISTS = "playlists"
        const val QUEUE = "queue"
        const val QUEUE_INDEX = "qIndex"
        const val QUEUE_POS = "qPos"
        const val LIKED = "liked"
        const val PLAYER_ERROR = "playerError"
        const val SCAN_ERROR = "scanError"
    }
}
