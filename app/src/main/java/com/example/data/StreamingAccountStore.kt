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
    private fun keyIsVip(p: MusicPlatform) = booleanPreferencesKey("${p.name}_is_vip")
    private fun keyVipLevelLabel(p: MusicPlatform) = stringPreferencesKey("${p.name}_vip_level_label")
    private fun keyVipCheckedAt(p: MusicPlatform) = longPreferencesKey("${p.name}_vip_checked_at")
    private fun keyStorefront(p: MusicPlatform) = stringPreferencesKey("${p.name}_storefront")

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
            prefs[keyIsVip(p)] = session.isVip
            prefs[keyVipLevelLabel(p)] = session.vipLevelLabel
            prefs[keyVipCheckedAt(p)] = session.vipCheckedAtMs
            prefs[keyStorefront(p)] = session.storefrontCode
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

    suspend fun updateVipStatus(
        platform: MusicPlatform,
        isVip: Boolean,
        vipLevelLabel: String,
        displayName: String? = null,
        avatarUrl: String? = null,
    ) {
        context.streamingAccountsDataStore.edit { prefs ->
            prefs[keyIsVip(platform)] = isVip
            prefs[keyVipLevelLabel(platform)] = vipLevelLabel
            prefs[keyVipCheckedAt(platform)] = System.currentTimeMillis()
            if (!displayName.isNullOrBlank()) {
                prefs[keyName(platform)] = displayName
            }
            if (!avatarUrl.isNullOrBlank()) {
                prefs[keyAvatar(platform)] = avatarUrl
            }
        }
    }

    suspend fun updateStorefront(platform: MusicPlatform, storefrontCode: String) {
        val clean = storefrontCode.trim().lowercase()
        if (clean.isBlank()) return
        context.streamingAccountsDataStore.edit { prefs ->
            prefs[keyStorefront(platform)] = clean
        }
    }

    suspend fun clearAuthStateKeepSettings(
        platform: MusicPlatform,
        overrideStorefront: String? = null,
    ) {
        context.streamingAccountsDataStore.edit { prefs ->
            prefs[keyLoggedIn(platform)] = false
            prefs.remove(keyName(platform))
            prefs.remove(keyUid(platform))
            prefs.remove(keyAvatar(platform))
            prefs.remove(keyToken(platform))
            prefs.remove(keyRefresh(platform))
            prefs[keyExpired(platform)] = false
            prefs.remove(keyIsVip(platform))
            prefs.remove(keyVipLevelLabel(platform))
            prefs.remove(keyVipCheckedAt(platform))
            if (!overrideStorefront.isNullOrBlank()) {
                prefs[keyStorefront(platform)] = overrideStorefront.trim().lowercase()
            }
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
            prefs.remove(keyIsVip(platform))
            prefs.remove(keyVipLevelLabel(platform))
            prefs.remove(keyVipCheckedAt(platform))
            prefs.remove(keyStorefront(platform))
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
            isVip = prefs[keyIsVip(p)] ?: false,
            vipLevelLabel = prefs[keyVipLevelLabel(p)] ?: "",
            vipCheckedAtMs = prefs[keyVipCheckedAt(p)] ?: 0L,
            storefrontCode = prefs[keyStorefront(p)] ?: "",
        )
    }
}
