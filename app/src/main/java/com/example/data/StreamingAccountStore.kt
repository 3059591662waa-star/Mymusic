package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.streamingAccountsDataStore by preferencesDataStore(name = "streaming_accounts")

class StreamingAccountStore(private val context: Context) {

    private fun keyLoggedIn(p: MusicPlatform) = booleanPreferencesKey("${p.name}_logged_in")
    private fun keyName(p: MusicPlatform) = stringPreferencesKey("${p.name}_display_name")
    private fun keyUid(p: MusicPlatform) = stringPreferencesKey("${p.name}_uid")
    private fun keyAvatar(p: MusicPlatform) = stringPreferencesKey("${p.name}_avatar")
    private fun keyToken(p: MusicPlatform) = stringPreferencesKey("${p.name}_token")
    private fun keyRefresh(p: MusicPlatform) = stringPreferencesKey("${p.name}_refresh")
    private fun keySyncedAt(p: MusicPlatform) = longPreferencesKey("${p.name}_synced_at")
    private fun keyFavCount(p: MusicPlatform) = intPreferencesKey("${p.name}_fav_count")
    private fun keyExpired(p: MusicPlatform) = booleanPreferencesKey("${p.name}_expired")

    val sessions: Flow<Map<MusicPlatform, PlatformAccountSession>> =
        context.streamingAccountsDataStore.data.map { prefs ->
            MusicPlatform.entries.associateWith { platform ->
                readSession(prefs, platform)
            }
        }

    suspend fun getSession(platform: MusicPlatform): PlatformAccountSession {
        val prefs = context.streamingAccountsDataStore.data.first()
        return readSession(prefs, platform)
    }

    suspend fun saveSession(session: PlatformAccountSession) {
        val p = session.platform
        context.streamingAccountsDataStore.edit { prefs ->
            prefs[keyLoggedIn(p)] = session.isLoggedIn
            prefs[keyName(p)] = session.displayName
            prefs[keyUid(p)] = session.accountUid
            prefs[keyAvatar(p)] = session.avatarUrl.orEmpty()
            prefs[keyToken(p)] = session.authCookieOrToken
            prefs[keyRefresh(p)] = session.refreshToken
            prefs[keySyncedAt(p)] = session.lastSyncedAtMs
            prefs[keyFavCount(p)] = session.syncedFavoriteCount
            prefs[keyExpired(p)] = session.isSessionExpired
        }
    }

    suspend fun updateSyncedCount(platform: MusicPlatform, count: Int) {
        context.streamingAccountsDataStore.edit { prefs ->
            prefs[keyFavCount(platform)] = count
            prefs[keySyncedAt(platform)] = System.currentTimeMillis()
            prefs[keyExpired(platform)] = false
        }
    }

    suspend fun updateSessionExpiry(platform: MusicPlatform, expired: Boolean) {
        context.streamingAccountsDataStore.edit { prefs ->
            prefs[keyExpired(platform)] = expired
        }
    }

    suspend fun clearSession(platform: MusicPlatform) {
        context.streamingAccountsDataStore.edit { prefs ->
            prefs[keyLoggedIn(platform)] = false
            prefs.remove(keyName(platform))
            prefs.remove(keyUid(platform))
            prefs.remove(keyAvatar(platform))
            prefs.remove(keyToken(platform))
            prefs.remove(keyRefresh(platform))
            prefs.remove(keySyncedAt(platform))
            prefs.remove(keyFavCount(platform))
            prefs.remove(keyExpired(platform))
        }
    }

    private fun readSession(prefs: Preferences, p: MusicPlatform): PlatformAccountSession {
        return PlatformAccountSession(
            platform = p,
            isLoggedIn = prefs[keyLoggedIn(p)] ?: false,
            displayName = prefs[keyName(p)] ?: "未登录",
            accountUid = prefs[keyUid(p)] ?: "",
            avatarUrl = prefs[keyAvatar(p)]?.ifBlank { null },
            authCookieOrToken = prefs[keyToken(p)] ?: "",
            refreshToken = prefs[keyRefresh(p)] ?: "",
            lastSyncedAtMs = prefs[keySyncedAt(p)] ?: 0L,
            syncedFavoriteCount = prefs[keyFavCount(p)] ?: 0,
            isSessionExpired = prefs[keyExpired(p)] ?: false,
        )
    }
}
