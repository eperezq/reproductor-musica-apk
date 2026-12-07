package com.tuusuario.musicplayer.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class PlaylistManager(context: Context) {
    private val prefs = context.getSharedPreferences("playlists_db", Context.MODE_PRIVATE)

    fun savePlaylist(name: String, songIds: List<Long>) {
        val all = getAllPlaylists().toMutableMap()
        all[name] = songIds
        val json = JSONObject()
        all.forEach { (k, v) -> json.put(k, JSONArray(v)) }
        prefs.edit().putString("saved_lists", json.toString()).apply()
    }

    fun getAllPlaylists(): Map<String, List<Long>> {
        val raw = prefs.getString("saved_lists", "{}") ?: "{}"
        val json = JSONObject(raw)
        val result = mutableMapOf<String, List<Long>>()
        json.keys().forEach { key ->
            val arr = json.getJSONArray(key)
            val ids = (0 until arr.length()).map { arr.getLong(it) }
            result[key] = ids
        }
        return result
    }
}
