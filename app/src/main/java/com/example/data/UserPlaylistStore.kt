package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.userPlaylistsDataStore by preferencesDataStore(name = "user_favorite_playlists")

class UserPlaylistStore(private val context: Context) {

    private val keyPlaylistsJson = stringPreferencesKey("playlists_json_v1")
    private val keyPlatformPlaylistsJson = stringPreferencesKey("platform_synced_playlists_json_v1")

    val customPlaylists: Flow<List<UserCustomPlaylist>> =
        context.userPlaylistsDataStore.data.map { prefs ->
            decodePlaylists(prefs[keyPlaylistsJson].orEmpty())
        }

    val platformSyncedPlaylists: Flow<List<PlatformQuickPlaylist>> =
        context.userPlaylistsDataStore.data.map { prefs ->
            decodePlatformPlaylists(prefs[keyPlatformPlaylistsJson].orEmpty())
        }

    suspend fun createPlaylist(title: String, description: String = ""): UserCustomPlaylist {
        val created = UserCustomPlaylist(
            id = "pl_${UUID.randomUUID().toString().take(8)}",
            title = title.trim().ifBlank { "新建歌单" },
            description = description.trim(),
            trackKeys = emptyList(),
            createdAtMs = System.currentTimeMillis(),
        )
        context.userPlaylistsDataStore.edit { prefs ->
            val current = decodePlaylists(prefs[keyPlaylistsJson].orEmpty()).toMutableList()
            current.add(0, created)
            prefs[keyPlaylistsJson] = encodePlaylists(current)
        }
        return created
    }

    suspend fun deletePlaylist(playlistId: String) {
        context.userPlaylistsDataStore.edit { prefs ->
            val current = decodePlaylists(prefs[keyPlaylistsJson].orEmpty())
                .filterNot { it.id == playlistId }
            prefs[keyPlaylistsJson] = encodePlaylists(current)
        }
    }

    suspend fun addTrackToPlaylist(playlistId: String, trackKey: String) {
        context.userPlaylistsDataStore.edit { prefs ->
            val current = decodePlaylists(prefs[keyPlaylistsJson].orEmpty()).map { pl ->
                if (pl.id == playlistId && trackKey !in pl.trackKeys) {
                    pl.copy(trackKeys = listOf(trackKey) + pl.trackKeys)
                } else {
                    pl
                }
            }
            prefs[keyPlaylistsJson] = encodePlaylists(current)
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, trackKey: String) {
        context.userPlaylistsDataStore.edit { prefs ->
            val current = decodePlaylists(prefs[keyPlaylistsJson].orEmpty()).map { pl ->
                if (pl.id == playlistId) {
                    pl.copy(trackKeys = pl.trackKeys.filterNot { it == trackKey })
                } else {
                    pl
                }
            }
            prefs[keyPlaylistsJson] = encodePlaylists(current)
        }
    }

    suspend fun replacePlatformPlaylists(
        platform: MusicPlatform,
        playlists: List<PlatformQuickPlaylist>,
    ) {
        context.userPlaylistsDataStore.edit { prefs ->
            val existing = decodePlatformPlaylists(prefs[keyPlatformPlaylistsJson].orEmpty())
                .filterNot { it.platform == platform }
            val updated = existing + playlists
            prefs[keyPlatformPlaylistsJson] = encodePlatformPlaylists(updated)
        }
    }

    suspend fun clearPlatformPlaylists(platform: MusicPlatform) {
        context.userPlaylistsDataStore.edit { prefs ->
            val updated = decodePlatformPlaylists(prefs[keyPlatformPlaylistsJson].orEmpty())
                .filterNot { it.platform == platform }
            prefs[keyPlatformPlaylistsJson] = encodePlatformPlaylists(updated)
        }
    }

    private fun decodePlaylists(raw: String): List<UserCustomPlaylist> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = mutableListOf<UserCustomPlaylist>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { continue }
                val title = obj.optString("title").ifBlank { continue }
                val desc = obj.optString("description")
                val created = obj.optLong("createdAtMs", 0L)
                val keysArr = obj.optJSONArray("trackKeys")
                val keys = mutableListOf<String>()
                if (keysArr != null) {
                    for (j in 0 until keysArr.length()) {
                        val k = keysArr.optString(j)
                        if (k.isNotBlank()) keys.add(k)
                    }
                }
                out.add(
                    UserCustomPlaylist(
                        id = id,
                        title = title,
                        description = desc,
                        trackKeys = keys,
                        createdAtMs = created,
                    ),
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun encodePlaylists(list: List<UserCustomPlaylist>): String {
        val arr = JSONArray()
        for (pl in list) {
            val keysArr = JSONArray()
            pl.trackKeys.forEach { keysArr.put(it) }
            arr.put(
                JSONObject().apply {
                    put("id", pl.id)
                    put("title", pl.title)
                    put("description", pl.description)
                    put("createdAtMs", pl.createdAtMs)
                    put("trackKeys", keysArr)
                },
            )
        }
        return arr.toString()
    }

    private fun decodePlatformPlaylists(raw: String): List<PlatformQuickPlaylist> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = mutableListOf<PlatformQuickPlaylist>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { continue }
                val title = obj.optString("title").ifBlank { continue }
                val platformName = obj.optString("platform")
                val platform = runCatching { MusicPlatform.valueOf(platformName) }.getOrNull() ?: continue
                out.add(
                    PlatformQuickPlaylist(
                        id = id,
                        title = title,
                        subtitle = obj.optString("subtitle"),
                        coverUrl = obj.optString("coverUrl").ifBlank { null },
                        trackCount = obj.optInt("trackCount", 0),
                        platform = platform,
                        tracks = emptyList(),
                    ),
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun encodePlatformPlaylists(list: List<PlatformQuickPlaylist>): String {
        val arr = JSONArray()
        for (pl in list) {
            arr.put(
                JSONObject().apply {
                    put("id", pl.id)
                    put("title", pl.title)
                    put("subtitle", pl.subtitle)
                    put("coverUrl", pl.coverUrl.orEmpty())
                    put("trackCount", pl.trackCount)
                    put("platform", pl.platform.name)
                },
            )
        }
        return arr.toString()
    }
}
