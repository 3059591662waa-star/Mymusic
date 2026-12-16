package com.example.data

import com.example.dsf.PlaybackQualityPreference
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class StreamingPlatformRepository(
    private val accountStore: StreamingAccountStore,
    private val platformFavoriteDao: PlatformFavoriteDao,
    private val userPlaylistStore: UserPlaylistStore,
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(16, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val sharedHttpClient: OkHttpClient
        get() = httpClient

    val accountSessions: Flow<Map<MusicPlatform, PlatformAccountSession>> = accountStore.sessions
    val allPlatformFavorites: Flow<List<PlatformFavoriteEntity>> =
        platformFavoriteDao.observeAllPlatformFavorites()

    @Volatile
    private var cachedAppleWebDevToken: String = ""

    @Volatile
    private var cachedAppleWebDevTokenAtMs: Long = 0L

    private fun fetchAppleWebDeveloperToken(forceRefresh: Boolean = false): String {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedAppleWebDevToken.isNotBlank() && (now - cachedAppleWebDevTokenAtMs) < 6 * 3600_000L) {
            return cachedAppleWebDevToken
        }
        val html = runCatching {
            val req = Request.Builder()
                .url("https://music.apple.com/cn")
                .header("User-Agent", DESKTOP_UA)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
        }.getOrDefault("")

        if (html.isNotBlank()) {
            // 1) Try <meta name="desktop-music-app/config/environment" content="...">
            val metaRegex = Regex(
                """<meta[^>]*name=["']desktop-music-app/config/environment["'][^>]*content=["']([^"']+)["']""",
                RegexOption.IGNORE_CASE,
            )
            val metaRaw = metaRegex.find(html)?.groupValues?.getOrNull(1)
            if (!metaRaw.isNullOrBlank()) {
                val decoded = runCatching { URLDecoder.decode(metaRaw, "UTF-8") }.getOrDefault(metaRaw)
                val tokenFromMeta = runCatching {
                    JSONObject(decoded).optJSONObject("MEDIA_API")?.optString("token").orEmpty()
                }.getOrDefault("")
                if (tokenFromMeta.startsWith("eyJ")) {
                    cachedAppleWebDevToken = tokenFromMeta
                    cachedAppleWebDevTokenAtMs = now
                    return tokenFromMeta
                }
            }

            // 2) Try inline JWT in HTML
            val jwtRegex = Regex("""eyJ[A-Za-z0-9_-]{20,}\.eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}""")
            val inlineJwt = jwtRegex.find(html)?.value.orEmpty()
            if (inlineJwt.isNotBlank()) {
                cachedAppleWebDevToken = inlineJwt
                cachedAppleWebDevTokenAtMs = now
                return inlineJwt
            }

            // 3) Fallback: inspect main assets/index*.js bundle from Apple Music web
            val jsRegex = Regex("""src=["']([^"']*assets/index[^"']*\.js)["']""")
            val jsRel = jsRegex.find(html)?.groupValues?.getOrNull(1)
            if (!jsRel.isNullOrBlank()) {
                val jsUrl = if (jsRel.startsWith("http")) jsRel else "https://music.apple.com$jsRel"
                val jsText = runCatching {
                    httpClient.newCall(
                        Request.Builder().url(jsUrl).header("User-Agent", DESKTOP_UA).build(),
                    ).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                    }
                }.getOrDefault("")
                val jsJwt = jwtRegex.find(jsText)?.value.orEmpty()
                if (jsJwt.isNotBlank()) {
                    cachedAppleWebDevToken = jsJwt
                    cachedAppleWebDevTokenAtMs = now
                    return jsJwt
                }
            }
        }
        return cachedAppleWebDevToken
    }

    private fun effectiveAppleDeveloperToken(
        session: PlatformAccountSession?,
        forceRefresh: Boolean = false,
    ): String {
        val fromSession = session?.refreshToken.orEmpty().trim()
        if (!forceRefresh && fromSession.startsWith("eyJ") && !fromSession.contains("PLACEHOLDER")) {
            return fromSession
        }
        return fetchAppleWebDeveloperToken(forceRefresh = forceRefresh)
    }

    suspend fun completeWebLogin(
        platform: MusicPlatform,
        rawCookieString: String,
    ): Result<PlatformAccountSession> = withContext(Dispatchers.IO) {
        runCatching {
            val cookie = rawCookieString.trim()
            require(cookie.isNotBlank()) { "未检测到登录凭证，请在网页完成登录后点击完成。" }

            var displayName = "${platform.displayName} 用户"
            var uid = ""
            var avatarUrl: String? = null
            var storedToken = cookie
            var storedRefresh = ""

            when (platform) {
                MusicPlatform.NETEASE -> {
                    val req = Request.Builder()
                        .url("https://music.163.com/api/w/nuser/account/get")
                        .header("Cookie", cookie)
                        .header("Referer", "https://music.163.com/")
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                    val json = executeJson(req)
                    val profile = json?.optJSONObject("profile")
                    if (profile != null) {
                        uid = profile.optLong("userId", 0L).takeIf { it > 0L }?.toString().orEmpty()
                        displayName = profile.optString("nickname").ifBlank { "网易云用户" }
                        avatarUrl = profile.optString("avatarUrl").ifBlank { null }
                    }
                }

                MusicPlatform.QQ_MUSIC -> {
                    uid = extractCookieValue(cookie, "uin")
                        ?: extractCookieValue(cookie, "p_uin")
                        ?: extractCookieValue(cookie, "wxuin")
                        ?: ""
                    uid = uid.removePrefix("o").trimStart('0').ifBlank { uid }
                    displayName = if (uid.isNotBlank()) "QQ用户 ($uid)" else "QQ音乐会员"
                    if (uid.isNotBlank() && uid.all { it.isDigit() }) {
                        avatarUrl = "https://q1.qlogo.cn/g?b=qq&nk=$uid&s=100"
                    }
                }

                MusicPlatform.KUGOU -> {
                    val kgId = extractCookieValue(cookie, "KugooID")
                        ?: extractCookieValue(cookie, "kg_mid")
                        ?: extractCookieValue(cookie, "KuGoo")
                        ?: ""
                    uid = kgId
                    displayName = if (kgId.isNotBlank()) "酷狗 ($kgId)" else "酷狗用户"
                }

                MusicPlatform.APPLE_MUSIC -> {
                    val (parsedDev, parsedUser, _) = parseAppleWebAuthPayload(cookie)
                    storedToken = parsedUser
                    storedRefresh = parsedDev.ifBlank { fetchAppleWebDeveloperToken(forceRefresh = true) }
                    require(storedToken.isNotBlank()) {
                        "未获取到 Apple Music 网页会话凭证，请先在页面内登录 Apple ID 后再点击完成同步。"
                    }
                    displayName = "Apple Music 网页会话"
                }

                MusicPlatform.SODA -> {
                    uid = extractCookieValue(cookie, "uid_tt")
                        ?: extractCookieValue(cookie, "ttwid")?.take(8)
                        ?: ""
                    displayName = "汽水音乐用户"
                }
            }

            val session = PlatformAccountSession(
                platform = platform,
                isLoggedIn = true,
                displayName = displayName,
                accountUid = uid,
                avatarUrl = avatarUrl,
                authCookieOrToken = storedToken,
                refreshToken = storedRefresh,
                lastSyncedAtMs = System.currentTimeMillis(),
                isSessionExpired = false,
            )
            accountStore.saveSession(session)
            syncPlatformFavorites(platform)
            accountStore.getSession(platform)
        }
    }

    suspend fun validateAllLoggedInSessions(): List<MusicPlatform> = withContext(Dispatchers.IO) {
        val expiredPlatforms = mutableListOf<MusicPlatform>()
        for (platform in MusicPlatform.entries) {
            val session = accountStore.getSession(platform)
            if (!session.isLoggedIn) continue
            val isValid = runCatching { validateSingleSession(platform, session) }.getOrDefault(true)
            accountStore.updateSessionExpiry(platform, !isValid)
            if (!isValid) {
                expiredPlatforms.add(platform)
            }
        }
        expiredPlatforms
    }

    suspend fun validatePlatformSession(platform: MusicPlatform): Boolean = withContext(Dispatchers.IO) {
        val session = accountStore.getSession(platform)
        if (!session.isLoggedIn) return@withContext false
        val isValid = runCatching { validateSingleSession(platform, session) }.getOrDefault(true)
        accountStore.updateSessionExpiry(platform, !isValid)
        isValid
    }

    private suspend fun validateSingleSession(
        platform: MusicPlatform,
        session: PlatformAccountSession,
    ): Boolean {
        val token = session.authCookieOrToken.trim()
        if (token.isBlank()) return false
        return when (platform) {
            MusicPlatform.NETEASE -> {
                val req = Request.Builder()
                    .url("https://music.163.com/api/w/nuser/account/get")
                    .header("Cookie", token)
                    .header("Referer", "https://music.163.com/")
                    .header("User-Agent", DESKTOP_UA)
                    .build()
                val (httpCode, json) = executeJsonWithStatus(req)
                if (httpCode == 401 || httpCode == 403) return false
                if (httpCode < 0 || json == null) return true // 离线或超时不误判失效
                val code = json.optInt("code", 200)
                if (code == 301 || code == 401) return false
                json.optJSONObject("account") != null || json.optJSONObject("profile") != null
            }

            MusicPlatform.APPLE_MUSIC -> {
                var devTok = effectiveAppleDeveloperToken(session)
                if (devTok.isBlank()) {
                    devTok = fetchAppleWebDeveloperToken(forceRefresh = true)
                }
                if (devTok.isBlank()) return true // 无法获取网页端公钥时不误杀
                val req1 = Request.Builder()
                    .url("https://api.music.apple.com/v1/me/library/playlists?limit=1")
                    .header("Authorization", "Bearer $devTok")
                    .header("Music-User-Token", token)
                    .header("Origin", "https://music.apple.com")
                    .build()
                val (code1, _) = executeJsonWithStatus(req1)
                if (code1 in 200..299) return true
                if (code1 == 401 || code1 == 403) {
                    val freshDev = fetchAppleWebDeveloperToken(forceRefresh = true)
                    if (freshDev.isNotBlank() && freshDev != devTok) {
                        val req2 = Request.Builder()
                            .url("https://api.music.apple.com/v1/me/library/playlists?limit=1")
                            .header("Authorization", "Bearer $freshDev")
                            .header("Music-User-Token", token)
                            .header("Origin", "https://music.apple.com")
                            .build()
                        val (code2, _) = executeJsonWithStatus(req2)
                        if (code2 in 200..299) {
                            accountStore.saveSession(session.copy(refreshToken = freshDev, isSessionExpired = false))
                            return true
                        }
                        return code2 != 401 && code2 != 403
                    }
                    return false
                }
                true
            }

            MusicPlatform.QQ_MUSIC -> {
                val uin = session.accountUid.ifBlank {
                    extractCookieValue(token, "uin")?.removePrefix("o")?.trimStart('0').orEmpty()
                }
                val hasKey = listOf("qqmusic_key", "qm_keyst", "p_skey", "psrf_qqaccess_token", "wxuin")
                    .any { extractCookieValue(token, it) != null }
                if (uin.isBlank() || !hasKey) return false
                val req = Request.Builder()
                    .url("https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostuin=$uin&size=1&format=json")
                    .header("Cookie", token)
                    .header("Referer", "https://y.qq.com/")
                    .header("User-Agent", DESKTOP_UA)
                    .build()
                val (httpCode, json) = executeJsonWithStatus(req)
                if (httpCode == 401 || httpCode == 403) return false
                if (httpCode < 0 || json == null) return true
                val code = json.optInt("code", 0)
                code != 1000 && code != 1001 && code != 2000
            }

            MusicPlatform.KUGOU -> {
                val hasUserCred = listOf("token", "t", "KugooID", "KuGoo")
                    .any { extractCookieValue(token, it) != null }
                if (!hasUserCred) return false
                val uid = extractCookieValue(token, "KugooID").orEmpty()
                val kgToken = extractCookieValue(token, "token")
                    ?: extractCookieValue(token, "t")
                    ?: ""
                if (uid.isBlank() && kgToken.isBlank()) return true
                val req = Request.Builder()
                    .url("https://wwwapi.kugou.com/yy/index.php?r=user/getinfo")
                    .header("Cookie", token)
                    .header("Referer", "https://www.kugou.com/")
                    .header("User-Agent", DESKTOP_UA)
                    .build()
                val (httpCode, json) = executeJsonWithStatus(req)
                if (httpCode == 401 || httpCode == 403) return false
                if (httpCode < 0 || json == null) return true
                val errCode = json.optInt("err_code", 0)
                errCode != 20018 && errCode != 401
            }

            MusicPlatform.SODA -> {
                val base = session.refreshToken.trimEnd('/')
                if (base.startsWith("http")) {
                    val req = Request.Builder()
                        .url("$base/luna/pc/me")
                        .header("Cookie", token)
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                    val (httpCode, json) = executeJsonWithStatus(req)
                    if (httpCode == 401 || httpCode == 403) return false
                    if (httpCode < 0 || json == null) return true
                    val code = json.optInt("code", 200)
                    val status = json.optString("status").lowercase()
                    code != 401 && status != "unauthorized" && status != "expired"
                } else {
                    extractCookieValue(token, "sessionid") != null || extractCookieValue(token, "uid_tt") != null
                }
            }
        }
    }

    suspend fun logoutPlatform(platform: MusicPlatform) = withContext(Dispatchers.IO) {
        accountStore.clearSession(platform)
        userPlaylistStore.clearPlatformPlaylists(platform)
    }

    suspend fun bookmarkTrackToPlatformFavorites(item: OnlineTrackItem): Unit = withContext(Dispatchers.IO) {
        val entity = PlatformFavoriteEntity(
            idKey = "${item.platform.name}:${item.id}",
            platformName = item.platform.name,
            trackId = item.id,
            title = item.title,
            artist = item.artist,
            album = item.album,
            coverUrl = item.coverUrl,
            durationMs = item.durationMs,
            streamUrl = item.streamUrl,
            extraId = item.extraId,
            tagLabel = item.tagLabel.ifBlank { item.platform.shortName },
        )
        platformFavoriteDao.upsertAll(listOf(entity))
    }

    suspend fun removePlatformFavorite(idKey: String) = withContext(Dispatchers.IO) {
        platformFavoriteDao.deleteById(idKey)
    }

    /**
     * Syncs only the platform's custom playlists into UserPlaylistStore.
     * Deliberately keeps "我喜欢的音乐" decoupled from platform auto-likes.
     */
    suspend fun syncPlatformFavorites(platform: MusicPlatform): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val session = accountStore.getSession(platform)
            require(session.isLoggedIn) { "请先登录 ${platform.displayName}" }

            val playlists = fetchPlatformCustomPlaylistsOnly(platform, session)
            userPlaylistStore.replacePlatformPlaylists(platform, playlists)
            accountStore.updateSyncedCount(platform, playlists.size)
            playlists.size
        }
    }

    suspend fun fetchHomeFeed(
        preferredPlatform: MusicPlatform? = null,
        refreshSeed: Int = 0,
    ): HomeFeedUiState =
        withContext(Dispatchers.IO) {
            supervisorScope {
                val neteasePools = listOf(
                    "3778678", // 热歌榜
                    "19723756", // 飙升榜
                    "3779629", // 新歌榜
                    "2884035", // 原创榜
                    "2809513713", // 欧美热歌
                    "5059642708", // 日语榜
                    "71385702", // ACG 榜
                    "745956260", // 韩语榜
                )
                val catPools = listOf("华语", "流行", "民谣", "电子", "说唱", "摇滚")
                val poolIdx = (refreshSeed % neteasePools.size)
                val poolIdx2 = ((refreshSeed + 2) % neteasePools.size)
                val poolIdx3 = ((refreshSeed + 5) % neteasePools.size)
                val catName = catPools[refreshSeed % catPools.size]
                val catOffset = (refreshSeed / catPools.size) * 2

                val neteaseHotDef = async {
                    runCatching { fetchNeteasePlaylist(neteasePools[poolIdx], 24) }.getOrDefault(emptyList())
                }
                val neteaseSurgeDef = async {
                    runCatching { fetchNeteasePlaylist(neteasePools[poolIdx2], 20) }.getOrDefault(emptyList())
                }
                val neteaseRadarDef = async {
                    val catChart = runCatching { fetchNeteaseCategoryPlaylist(catName, offset = catOffset) }.getOrNull()
                    if (catChart != null) {
                        runCatching { fetchNeteasePlaylist(catChart.playlistId, 20) }.getOrDefault(emptyList())
                    } else {
                        runCatching { fetchNeteasePlaylist(neteasePools[poolIdx3], 20) }.getOrDefault(emptyList())
                    }
                }
                val appleDef = async { runCatching { fetchAppleMusicTopChart(20) }.getOrDefault(emptyList()) }
                val qqDef = async { runCatching { fetchQqHotChart(20, topId = if (refreshSeed % 2 == 0) 26 else 27) }.getOrDefault(emptyList()) }
                val kugouDef = async { runCatching { fetchKugouChart(18, page = (refreshSeed % 3) + 1) }.getOrDefault(emptyList()) }
                val sodaDef = async { runCatching { fetchSodaChart(18, seed = refreshSeed) }.getOrDefault(emptyList()) }

                val rng = Random(refreshSeed * 7919L + System.currentTimeMillis() / 10_000L)
                val neteaseHot = neteaseHotDef.await().let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val neteaseSurge = neteaseSurgeDef.await().let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val neteaseRadar = neteaseRadarDef.await().let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val appleTracks = appleDef.await().let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val qqTracks = qqDef.await().let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val kugouTracks = kugouDef.await().let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val sodaTracks = sodaDef.await().let { if (refreshSeed > 0) it.shuffled(rng) else it }

                val dailyTracks = when (preferredPlatform) {
                    MusicPlatform.APPLE_MUSIC -> appleTracks
                    MusicPlatform.QQ_MUSIC -> qqTracks
                    MusicPlatform.KUGOU -> kugouTracks
                    MusicPlatform.SODA -> sodaTracks
                    else -> neteaseHot.ifEmpty { appleTracks }.ifEmpty { qqTracks }
                }

                val radarPlaylists = buildList {
                    if (neteaseRadar.isNotEmpty() || neteaseHot.isNotEmpty()) {
                        val tracks = neteaseRadar.ifEmpty { neteaseHot }
                        add(
                            HomePlaylistCard(
                                id = "radar_private_$refreshSeed",
                                title = "私人\n雷达",
                                subtitle = "从《${tracks.firstOrNull()?.title ?: "精选好歌"}》开启好心情…",
                                playCountLabel = "256.4万",
                                coverUrl = tracks.firstOrNull()?.coverUrl,
                                platform = MusicPlatform.NETEASE,
                                tracks = tracks,
                            ),
                        )
                    }
                    if (neteaseSurge.isNotEmpty()) {
                        add(
                            HomePlaylistCard(
                                id = "radar_time_$refreshSeed",
                                title = "时光\n雷达",
                                subtitle = "还在听《${neteaseSurge.firstOrNull()?.title ?: "经典热歌"}》吗",
                                playCountLabel = "15.9亿",
                                coverUrl = neteaseSurge.firstOrNull()?.coverUrl,
                                platform = MusicPlatform.NETEASE,
                                tracks = neteaseSurge,
                            ),
                        )
                    }
                    if (appleTracks.isNotEmpty()) {
                        add(
                            HomePlaylistCard(
                                id = "radar_apple_$refreshSeed",
                                title = "Apple\n热门榜",
                                subtitle = "Apple Music 中国区实时热播单曲",
                                playCountLabel = "8.9亿",
                                coverUrl = appleTracks.firstOrNull()?.coverUrl,
                                platform = MusicPlatform.APPLE_MUSIC,
                                tracks = appleTracks,
                            ),
                        )
                    }
                    if (qqTracks.isNotEmpty()) {
                        add(
                            HomePlaylistCard(
                                id = "radar_qq_$refreshSeed",
                                title = "QQ\n热歌雷达",
                                subtitle = "QQ音乐热歌飙升风向标",
                                playCountLabel = "12.4亿",
                                coverUrl = qqTracks.firstOrNull()?.coverUrl,
                                platform = MusicPlatform.QQ_MUSIC,
                                tracks = qqTracks,
                            ),
                        )
                    }
                    if (kugouTracks.isNotEmpty()) {
                        add(
                            HomePlaylistCard(
                                id = "radar_kugou_$refreshSeed",
                                title = "酷狗\nTOP500",
                                subtitle = "酷狗音乐热度榜全网流行曲",
                                playCountLabel = "9.6亿",
                                coverUrl = kugouTracks.firstOrNull()?.coverUrl,
                                platform = MusicPlatform.KUGOU,
                                tracks = kugouTracks,
                            ),
                        )
                    }
                    if (sodaTracks.isNotEmpty()) {
                        add(
                            HomePlaylistCard(
                                id = "radar_soda_$refreshSeed",
                                title = "汽水\n心跳榜",
                                subtitle = "抖音汽水热门心动旋律",
                                playCountLabel = "6.8亿",
                                coverUrl = sodaTracks.firstOrNull()?.coverUrl,
                                platform = MusicPlatform.SODA,
                                tracks = sodaTracks,
                            ),
                        )
                    }
                }.let { cards ->
                    if (refreshSeed > 0 && cards.size > 2) cards.shuffled(rng) else cards
                }

                val recommended = buildList {
                    if (preferredPlatform != null) {
                        addAll(
                            when (preferredPlatform) {
                                MusicPlatform.NETEASE -> neteaseHot + neteaseSurge
                                MusicPlatform.APPLE_MUSIC -> appleTracks
                                MusicPlatform.QQ_MUSIC -> qqTracks
                                MusicPlatform.KUGOU -> kugouTracks
                                MusicPlatform.SODA -> sodaTracks
                            },
                        )
                    } else {
                        val pools = listOf(neteaseHot, appleTracks, qqTracks, kugouTracks, sodaTracks)
                        val maxLen = pools.maxOfOrNull { it.size } ?: 0
                        for (i in 0 until maxLen.coerceAtMost(8)) {
                            for (pool in pools) {
                                if (i < pool.size) add(pool[i])
                            }
                        }
                    }
                }.distinctBy { "${it.platform.name}:${it.id}" }

                HomeFeedUiState(
                    isLoading = false,
                    errorMessage = if (recommended.isEmpty() && radarPlaylists.isEmpty()) {
                        "网络连接较慢，可切换顶部平台或点击刷新重试。"
                    } else {
                        null
                    },
                    radarPlaylists = radarPlaylists,
                    recommendedTracks = recommended,
                    dailyTracks = dailyTracks,
                    activeFeedPlatform = preferredPlatform,
                    lastUpdatedMs = System.currentTimeMillis(),
                )
            }
        }

    suspend fun search(
        query: String,
        platform: MusicPlatform? = null,
    ): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()

        if (platform != null) {
            return@withContext when (platform) {
                MusicPlatform.NETEASE -> runCatching { searchNetease(trimmed) }.getOrDefault(emptyList())
                MusicPlatform.APPLE_MUSIC -> runCatching { searchAppleMusic(trimmed) }.getOrDefault(emptyList())
                MusicPlatform.QQ_MUSIC -> runCatching { searchQqMusic(trimmed) }.getOrDefault(emptyList())
                MusicPlatform.KUGOU -> runCatching { searchKugou(trimmed) }.getOrDefault(emptyList())
                MusicPlatform.SODA -> runCatching { searchSoda(trimmed) }.getOrDefault(emptyList())
            }
        }

        supervisorScope {
            val tasks = listOf(
                async { runCatching { searchNetease(trimmed) }.getOrDefault(emptyList()) },
                async { runCatching { searchAppleMusic(trimmed) }.getOrDefault(emptyList()) },
                async { runCatching { searchQqMusic(trimmed) }.getOrDefault(emptyList()) },
                async { runCatching { searchKugou(trimmed) }.getOrDefault(emptyList()) },
                async { runCatching { searchSoda(trimmed) }.getOrDefault(emptyList()) },
            )
            val pools = tasks.awaitAll()
            val merged = mutableListOf<OnlineTrackItem>()
            val maxLen = pools.maxOfOrNull { it.size } ?: 0
            for (i in 0 until maxLen) {
                for (pool in pools) {
                    if (i < pool.size) merged.add(pool[i])
                }
            }
            merged.distinctBy { "${it.platform.name}:${it.id}" }
        }
    }

    /**
     * Resolves a fresh playable HTTP(S) audio URL + headers + authentic platform stream quality.
     * Probes URL reachability & Content-Type to prevent Prepare failed status=0x1 on 404/HTML redirects.
     */
    suspend fun resolvePlayableStream(
        track: DsfTrackEntity,
        qualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.AUTO,
    ): ResolvedStreamInfo =
        withContext(Dispatchers.IO) {
            val platform = track.platformSource?.let { name ->
                runCatching { MusicPlatform.valueOf(name) }.getOrNull()
            }
            val trackId = track.platformTrackId.orEmpty()
            val session = platform?.let { accountStore.getSession(it) }

            val baseHeaders = mutableMapOf(
                "User-Agent" to DESKTOP_UA,
            )

            if (platform == MusicPlatform.SODA && trackId.isNotBlank() && session?.isLoggedIn == true && session.refreshToken.startsWith("http")) {
                val base = session.refreshToken.trimEnd('/')
                val sodaResolved = resolveQishuiApiStreamInfo(base, trackId, session.authCookieOrToken, qualityPreference)
                if (sodaResolved != null && isUrlPlayableAudio(sodaResolved.url, baseHeaders)) {
                    return@withContext sodaResolved.copy(headers = baseHeaders)
                }
            }

            if ((platform == MusicPlatform.NETEASE || platform == MusicPlatform.SODA) && trackId.isNotBlank()) {
                val neHeaders = baseHeaders.toMutableMap().apply {
                    put("Referer", "https://music.163.com/")
                    if (platform == MusicPlatform.NETEASE && session?.isLoggedIn == true && session.authCookieOrToken.isNotBlank()) {
                        put("Cookie", session.authCookieOrToken)
                    }
                }
                val prefix = if (platform == MusicPlatform.SODA) "汽水音乐" else "网易云音乐"
                val resolved = resolveNeteaseStreamInfo(
                    songId = trackId,
                    cookie = if (platform == MusicPlatform.NETEASE) session?.authCookieOrToken else null,
                    platformPrefix = prefix,
                    qualityPreference = qualityPreference,
                )
                if (resolved != null && isUrlPlayableAudio(resolved.url, neHeaders)) {
                    return@withContext resolved.copy(headers = neHeaders)
                }
            }

            if (platform == MusicPlatform.KUGOU && trackId.isNotBlank()) {
                val kgHeaders = baseHeaders.toMutableMap().apply {
                    put("Referer", "https://www.kugou.com/")
                    if (session?.isLoggedIn == true && session.authCookieOrToken.isNotBlank()) {
                        put("Cookie", session.authCookieOrToken)
                    }
                }
                val resolved = resolveKugouStreamInfo(
                    hash = trackId,
                    extraId = track.platformExtraId.orEmpty(),
                    cookie = session?.takeIf { it.isLoggedIn }?.authCookieOrToken,
                    qualityPreference = qualityPreference,
                )
                if (resolved != null && isUrlPlayableAudio(resolved.url, kgHeaders)) {
                    return@withContext resolved.copy(headers = kgHeaders)
                }
            }

            if (platform == MusicPlatform.QQ_MUSIC && trackId.isNotBlank()) {
                val qqHeaders = baseHeaders.toMutableMap().apply {
                    put("Referer", "https://y.qq.com/")
                    if (session?.isLoggedIn == true && session.authCookieOrToken.isNotBlank()) {
                        put("Cookie", session.authCookieOrToken)
                    }
                }
                val resolved = resolveQqStreamInfo(trackId, session?.authCookieOrToken, qualityPreference)
                if (resolved != null && isUrlPlayableAudio(resolved.url, qqHeaders)) {
                    return@withContext resolved.copy(headers = qqHeaders)
                }
            }

            val rawUrl = track.uriString
            if (rawUrl.startsWith("http://", ignoreCase = true) || rawUrl.startsWith("https://", ignoreCase = true)) {
                val checkHeaders = baseHeaders.toMutableMap().apply {
                    if (rawUrl.contains("163.com", true) || rawUrl.contains("126.net", true)) {
                        put("Referer", "https://music.163.com/")
                    }
                }
                if (isUrlPlayableAudio(rawUrl, checkHeaders)) {
                    val (label, codec, br) = when {
                        platform == MusicPlatform.APPLE_MUSIC || rawUrl.contains("apple.com", true) || rawUrl.endsWith(".m4a", true) ->
                            Triple("Apple Music · AAC M4A 试听", "M4A", 256_000)
                        rawUrl.contains("music.163.com/song/media/outer/url", true) ->
                            Triple(
                                if (platform == MusicPlatform.SODA) "汽水音乐 · 标准 MP3 音源" else "网易云音乐 · 标准 MP3 音源",
                                "MP3",
                                128_000,
                            )
                        else -> Triple("${platform?.displayName ?: "在线音频"} · 在线流", "STREAM", 0)
                    }
                    return@withContext ResolvedStreamInfo(
                        url = rawUrl,
                        headers = checkHeaders,
                        qualityLabel = label,
                        codecFormat = codec,
                        bitrateBps = br,
                    )
                }
            }

            // Fallback lookup on Kugou & iTunes preview when primary VIP/copyrighted stream returns 404/HTML
            val fallbackQuery = "${track.title} ${track.artist}".trim()
            val kugouSession = accountStore.getSession(MusicPlatform.KUGOU)
            val kugouCandidate = searchKugou(fallbackQuery).firstOrNull()
            if (kugouCandidate != null) {
                val kgResolved = resolveKugouStreamInfo(
                    hash = kugouCandidate.id,
                    extraId = kugouCandidate.extraId,
                    cookie = kugouSession.takeIf { it.isLoggedIn }?.authCookieOrToken,
                    qualityPreference = qualityPreference,
                )
                val kgHeaders = baseHeaders.toMutableMap().apply {
                    put("Referer", "https://www.kugou.com/")
                    if (kugouSession.isLoggedIn && kugouSession.authCookieOrToken.isNotBlank()) {
                        put("Cookie", kugouSession.authCookieOrToken)
                    }
                }
                if (kgResolved != null && isUrlPlayableAudio(kgResolved.url, kgHeaders)) {
                    return@withContext kgResolved.copy(
                        headers = kgHeaders,
                        qualityLabel = "${platform?.displayName ?: "酷狗"} · 跨源匹配 (${kgResolved.codecFormat})",
                    )
                }
            }

            val applePreview = searchAppleMusic(fallbackQuery).firstOrNull { it.streamUrl.startsWith("http") }
            if (applePreview != null && isUrlPlayableAudio(applePreview.streamUrl, baseHeaders)) {
                return@withContext ResolvedStreamInfo(
                    url = applePreview.streamUrl,
                    headers = baseHeaders,
                    qualityLabel = "${platform?.displayName ?: "Apple Music"} · AAC M4A 试听匹配",
                    codecFormat = "M4A",
                    bitrateBps = 256_000,
                )
            }

            throw IllegalStateException("该曲目受平台版权限制或暂未开放免费试听源")
        }

    private fun isUrlPlayableAudio(url: String, headers: Map<String, String>): Boolean {
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return false
        }
        val probeRange = runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-1023")
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 416 || resp.code == 403 || resp.code == 405) {
                    return@use null // Retry without Range header
                }
                if (!resp.isSuccessful && resp.code != 206) return@use false
                val finalUrl = resp.request.url.toString()
                if (finalUrl.contains("/404", ignoreCase = true) ||
                    finalUrl.endsWith("/404.html", ignoreCase = true)
                ) {
                    return@use false
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("text/html") ||
                    contentType.contains("application/json") ||
                    contentType.contains("text/plain")
                ) {
                    return@use false
                }
                true
            }
        }.getOrNull()
        if (probeRange != null) return probeRange

        return runCatching {
            val reqBuilder = Request.Builder().url(url)
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val finalUrl = resp.request.url.toString()
                if (finalUrl.contains("/404", ignoreCase = true) ||
                    finalUrl.endsWith("/404.html", ignoreCase = true)
                ) {
                    return@use false
                }
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                !(contentType.contains("text/html") ||
                    contentType.contains("application/json") ||
                    contentType.contains("text/plain"))
            }
        }.getOrDefault(false)
    }

    // ==================== 搜索页国际热榜与语种方格 (网易云实时抓取) ====================

    suspend fun fetchSearchDiscoverBoards(): SearchDiscoverState = withContext(Dispatchers.IO) {
        supervisorScope {
            val toplistDef = async { runCatching { fetchNeteaseOfficialToplist() }.getOrDefault(emptyList()) }
            val topHitDef = async { runCatching { searchNeteasePlaylist("TopHit", "TopHit") }.getOrDefault(emptyList()) }
            val languageCats = listOf("日语", "英语", "流行", "华语", "粤语", "韩语", "电子", "ACG", "民谣", "说唱")
            val langDefs = languageCats.map { cat ->
                cat to async { runCatching { fetchNeteaseCategoryPlaylist(cat) }.getOrNull() }
            }

            // 同步抓取其他音乐平台的真实榜单（抓取到什么显示什么，空榜单自动过滤）
            val qqHotDef = async { runCatching { fetchQqHotChart(15, topId = 26) }.getOrDefault(emptyList()) }
            val qqNewDef = async { runCatching { fetchQqHotChart(15, topId = 27) }.getOrDefault(emptyList()) }
            val kugouTopDef = async { runCatching { fetchKugouChart(15, rankId = 8888) }.getOrDefault(emptyList()) }
            val kugouSurgeDef = async { runCatching { fetchKugouChart(15, rankId = 6666) }.getOrDefault(emptyList()) }
            val appleTopDef = async { runCatching { fetchAppleMusicTopChart(15) }.getOrDefault(emptyList()) }
            val sodaHotDef = async { runCatching { fetchSodaChart(15, seed = 0) }.getOrDefault(emptyList()) }

            val officialToplists = toplistDef.await()
            val topHitBoards = topHitDef.await()

            val globalKeywords = listOf(
                "TopHit", "Billboard", "UK", "Oricon", "日本", "美国", "韩国", "法国", "Beatport", "iTunes", "欧美", "全球",
            )
            val prioritizedGlobal = officialToplists.filter { item ->
                globalKeywords.any { kw -> item.title.contains(kw, ignoreCase = true) }
            }
            val mergedGlobal = (topHitBoards + prioritizedGlobal + officialToplists)
                .distinctBy { it.playlistId }
                .take(12)

            val langBoardsFromToplist = officialToplists.filter { item ->
                item.title.contains("日语") ||
                    item.title.contains("欧美") ||
                    item.title.contains("韩语") ||
                    item.title.contains("ACG") ||
                    item.title.contains("电音") ||
                    item.title.contains("说唱") ||
                    item.title.contains("古风") ||
                    item.title.contains("热歌")
            }.map {
                val badge = when {
                    it.title.contains("日语") -> "日语"
                    it.title.contains("欧美") -> "英语"
                    it.title.contains("韩语") -> "韩语"
                    it.title.contains("ACG") -> "ACG"
                    it.title.contains("电音") -> "电音"
                    it.title.contains("说唱") -> "说唱"
                    it.title.contains("热歌") -> "流行"
                    else -> "语种"
                }
                it.copy(badge = badge)
            }

            val fetchedCats = langDefs.mapNotNull { (_, def) -> def.await() }
            val mergedLang = (fetchedCats + langBoardsFromToplist)
                .distinctBy { it.playlistId }
                .take(12)

            val qqHot = qqHotDef.await()
            val qqNew = qqNewDef.await()
            val kugouTop = kugouTopDef.await()
            val kugouSurge = kugouSurgeDef.await()
            val appleTop = appleTopDef.await()
            val sodaHot = sodaHotDef.await()

            val scrapedPlatformCharts = buildList {
                if (qqHot.isNotEmpty()) {
                    add(
                        PlatformQuickPlaylist(
                            id = "discover_qq_hot_26",
                            title = "QQ音乐 · 热歌榜",
                            subtitle = "QQ音乐官方实时热歌排行",
                            coverUrl = qqHot.firstNotNullOfOrNull { it.coverUrl },
                            trackCount = qqHot.size,
                            platform = MusicPlatform.QQ_MUSIC,
                            tracks = qqHot,
                        ),
                    )
                }
                if (qqNew.isNotEmpty()) {
                    add(
                        PlatformQuickPlaylist(
                            id = "discover_qq_new_27",
                            title = "QQ音乐 · 新歌榜",
                            subtitle = "QQ音乐每日流行新歌风向",
                            coverUrl = qqNew.firstNotNullOfOrNull { it.coverUrl },
                            trackCount = qqNew.size,
                            platform = MusicPlatform.QQ_MUSIC,
                            tracks = qqNew,
                        ),
                    )
                }
                if (kugouTop.isNotEmpty()) {
                    add(
                        PlatformQuickPlaylist(
                            id = "discover_kugou_8888",
                            title = "酷狗音乐 · TOP500",
                            subtitle = "酷狗全网实测热度榜",
                            coverUrl = kugouTop.firstNotNullOfOrNull { it.coverUrl },
                            trackCount = kugouTop.size,
                            platform = MusicPlatform.KUGOU,
                            tracks = kugouTop,
                        ),
                    )
                }
                if (kugouSurge.isNotEmpty()) {
                    add(
                        PlatformQuickPlaylist(
                            id = "discover_kugou_6666",
                            title = "酷狗音乐 · 飙升榜",
                            subtitle = "酷狗播放热度飙升单曲",
                            coverUrl = kugouSurge.firstNotNullOfOrNull { it.coverUrl },
                            trackCount = kugouSurge.size,
                            platform = MusicPlatform.KUGOU,
                            tracks = kugouSurge,
                        ),
                    )
                }
                if (appleTop.isNotEmpty()) {
                    add(
                        PlatformQuickPlaylist(
                            id = "discover_apple_top",
                            title = "Apple Music · 热门单曲榜",
                            subtitle = "Apple Music 实时最热排行",
                            coverUrl = appleTop.firstNotNullOfOrNull { it.coverUrl },
                            trackCount = appleTop.size,
                            platform = MusicPlatform.APPLE_MUSIC,
                            tracks = appleTop,
                        ),
                    )
                }
                if (sodaHot.isNotEmpty()) {
                    add(
                        PlatformQuickPlaylist(
                            id = "discover_soda_hot",
                            title = "汽水音乐 · 心动热歌榜",
                            subtitle = "抖音/汽水流行旋律精选",
                            coverUrl = sodaHot.firstNotNullOfOrNull { it.coverUrl },
                            trackCount = sodaHot.size,
                            platform = MusicPlatform.SODA,
                            tracks = sodaHot,
                        ),
                    )
                }
            }

            SearchDiscoverState(
                isLoading = false,
                globalCharts = mergedGlobal,
                languageGenres = mergedLang,
                platformCharts = scrapedPlatformCharts,
                errorMessage = if (mergedGlobal.isEmpty() && mergedLang.isEmpty() && scrapedPlatformCharts.isEmpty()) {
                    "榜单加载较慢，请检查网络连接后重试"
                } else {
                    null
                },
            )
        }
    }

    suspend fun fetchNeteasePlaylistTracks(playlistId: String, limit: Int = 40): List<OnlineTrackItem> =
        withContext(Dispatchers.IO) {
            fetchNeteasePlaylist(playlistId, limit)
        }

    // ==================== 我的页：音乐平台快捷歌单 ====================

    private suspend fun fetchPlatformCustomPlaylistsOnly(
        platform: MusicPlatform,
        session: PlatformAccountSession,
    ): List<PlatformQuickPlaylist> = when (platform) {
        MusicPlatform.NETEASE -> {
            if (session.accountUid.isNotBlank()) {
                fetchNeteaseUserPlaylists(session)
            } else {
                emptyList()
            }
        }
        MusicPlatform.QQ_MUSIC -> {
            if (session.accountUid.isNotBlank()) {
                fetchQqUserPlaylists(session)
            } else {
                emptyList()
            }
        }
        MusicPlatform.APPLE_MUSIC -> {
            val devTok = effectiveAppleDeveloperToken(session)
            if (devTok.isNotBlank() && session.authCookieOrToken.isNotBlank()) {
                fetchAppleUserPlaylists(session, devTok)
            } else {
                emptyList()
            }
        }
        MusicPlatform.KUGOU -> emptyList()
        MusicPlatform.SODA -> {
            if (session.refreshToken.startsWith("http")) {
                fetchQishuiUserPlaylists(session.refreshToken.trimEnd('/'), session.authCookieOrToken)
            } else {
                emptyList()
            }
        }
    }

    suspend fun fetchPlatformQuickPlaylists(platform: MusicPlatform): List<PlatformQuickPlaylist> =
        withContext(Dispatchers.IO) {
            val session = accountStore.getSession(platform)
            when (platform) {
                MusicPlatform.NETEASE -> {
                    val userLists = if (session.isLoggedIn && session.accountUid.isNotBlank()) {
                        fetchNeteaseUserPlaylists(session)
                    } else {
                        emptyList()
                    }
                    val featured = listOf(
                        PlatformQuickPlaylist(
                            id = "3778678",
                            title = "网易云热歌榜",
                            subtitle = "全网实时热门华语与流行精选",
                            coverUrl = null,
                            trackCount = 50,
                            platform = MusicPlatform.NETEASE,
                        ),
                        PlatformQuickPlaylist(
                            id = "19723756",
                            title = "云音乐飙升榜",
                            subtitle = "每日热度急速上升新歌",
                            coverUrl = null,
                            trackCount = 50,
                            platform = MusicPlatform.NETEASE,
                        ),
                        PlatformQuickPlaylist(
                            id = "2809513713",
                            title = "云音乐欧美热歌榜",
                            subtitle = "英语流行与 Billboard 风向",
                            coverUrl = null,
                            trackCount = 50,
                            platform = MusicPlatform.NETEASE,
                        ),
                        PlatformQuickPlaylist(
                            id = "5059642708",
                            title = "云音乐日语榜",
                            subtitle = "J-Pop / 动漫热门单曲",
                            coverUrl = null,
                            trackCount = 50,
                            platform = MusicPlatform.NETEASE,
                        ),
                    )
                    (userLists + featured).distinctBy { it.id }
                }

                MusicPlatform.APPLE_MUSIC -> {
                    val devTok = effectiveAppleDeveloperToken(session)
                    val userLists = if (session.isLoggedIn && devTok.isNotBlank() && session.authCookieOrToken.isNotBlank()) {
                        fetchAppleUserPlaylists(session, devTok)
                    } else {
                        emptyList()
                    }
                    val top = runCatching { fetchAppleMusicTopChart(25) }.getOrDefault(emptyList())
                    val cnHot = PlatformQuickPlaylist(
                        id = "apple_cn_top",
                        title = "Apple Music 中国区热门榜",
                        subtitle = "官方实时最热单曲试听与收藏",
                        coverUrl = top.firstOrNull()?.coverUrl,
                        trackCount = top.size,
                        platform = MusicPlatform.APPLE_MUSIC,
                        tracks = top,
                    )
                    (userLists + listOf(cnHot)).distinctBy { it.id }
                }

                MusicPlatform.QQ_MUSIC -> {
                    val userLists = if (session.isLoggedIn && session.accountUid.isNotBlank()) {
                        fetchQqUserPlaylists(session)
                    } else {
                        emptyList()
                    }
                    val hot = runCatching { fetchQqHotChart(25) }.getOrDefault(emptyList())
                    val hotPlaylist = PlatformQuickPlaylist(
                        id = "qq_hot_26",
                        title = "QQ音乐 · 热歌榜",
                        subtitle = "QQ音乐官方流行热歌榜单",
                        coverUrl = hot.firstOrNull()?.coverUrl,
                        trackCount = hot.size,
                        platform = MusicPlatform.QQ_MUSIC,
                        tracks = hot,
                    )
                    (userLists + listOf(hotPlaylist)).distinctBy { it.id }
                }

                MusicPlatform.KUGOU -> {
                    val top500 = runCatching { fetchKugouChart(25) }.getOrDefault(emptyList())
                    listOf(
                        PlatformQuickPlaylist(
                            id = "kugou_top500",
                            title = "酷狗 TOP500",
                            subtitle = "酷狗音乐全网实时播放榜",
                            coverUrl = top500.firstOrNull()?.coverUrl,
                            trackCount = top500.size,
                            platform = MusicPlatform.KUGOU,
                            tracks = top500,
                        ),
                    )
                }

                MusicPlatform.SODA -> {
                    val sodaHot = runCatching { fetchSodaChart(25) }.getOrDefault(emptyList())
                    listOf(
                        PlatformQuickPlaylist(
                            id = "soda_viral",
                            title = "汽水热歌心动榜",
                            subtitle = "抖音/汽水音乐热门旋律同步",
                            coverUrl = sodaHot.firstOrNull()?.coverUrl,
                            trackCount = sodaHot.size,
                            platform = MusicPlatform.SODA,
                            tracks = sodaHot,
                        ),
                    )
                }
            }
        }

    suspend fun fetchQuickPlaylistTracks(playlist: PlatformQuickPlaylist): List<OnlineTrackItem> =
        withContext(Dispatchers.IO) {
            if (playlist.tracks.isNotEmpty()) return@withContext playlist.tracks
            val session = accountStore.getSession(playlist.platform)
            when (playlist.platform) {
                MusicPlatform.NETEASE -> fetchNeteasePlaylist(playlist.id, 50, session.authCookieOrToken)
                MusicPlatform.QQ_MUSIC -> fetchQqPlaylistTracksById(playlist.id, session.authCookieOrToken)
                MusicPlatform.APPLE_MUSIC -> {
                    val devTok = effectiveAppleDeveloperToken(session)
                    fetchApplePlaylistTracks(playlist.id, session.authCookieOrToken, devTok)
                }
                MusicPlatform.KUGOU -> fetchKugouChart(30)
                MusicPlatform.SODA -> {
                    if (session.isLoggedIn && session.refreshToken.startsWith("http") && playlist.id != "soda_viral") {
                        fetchQishuiPlaylistTracks(session.refreshToken.trimEnd('/'), playlist.id, session.authCookieOrToken)
                            .ifEmpty { fetchSodaChart(30) }
                    } else {
                        fetchSodaChart(30)
                    }
                }
            }
        }

    // ==================== 网易云音乐 NetEase ====================

    private fun fetchNeteaseOfficialToplist(): List<ChartGridItem> {
        val req = Request.Builder()
            .url("https://music.163.com/api/toplist")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val list = json.optJSONArray("list") ?: return emptyList()
        val out = mutableListOf<ChartGridItem>()
        for (i in 0 until list.length()) {
            val obj = list.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: continue
            val name = obj.optString("name").ifBlank { continue }
            val cover = obj.optString("coverImgUrl").replace("http://", "https://").ifBlank { null }
            val freq = obj.optString("updateFrequency").ifBlank { "实时更新" }
            val badge = when {
                name.contains("TopHit", ignoreCase = true) -> "TopHit"
                name.contains("Billboard", ignoreCase = true) -> "Billboard"
                name.contains("UK", ignoreCase = true) -> "UK榜"
                name.contains("Oricon", ignoreCase = true) -> "日本榜"
                name.contains("法国") -> "法国榜"
                name.contains("iTunes", ignoreCase = true) -> "iTunes"
                name.contains("Beatport", ignoreCase = true) -> "Beatport"
                else -> "官方榜"
            }
            out.add(
                ChartGridItem(
                    id = "toplist_$id",
                    title = name,
                    subtitle = freq,
                    coverUrl = cover,
                    badge = badge,
                    playlistId = id,
                    platform = MusicPlatform.NETEASE,
                ),
            )
        }
        return out
    }

    private fun searchNeteasePlaylist(keyword: String, badge: String): List<ChartGridItem> {
        val encoded = URLEncoder.encode(keyword, "UTF-8")
        val req = Request.Builder()
            .url("https://music.163.com/api/cloudsearch/pc?s=$encoded&type=1000&offset=0&limit=3")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val playlists = json.optJSONObject("result")?.optJSONArray("playlists") ?: return emptyList()
        val out = mutableListOf<ChartGridItem>()
        for (i in 0 until playlists.length()) {
            val obj = playlists.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: continue
            val name = obj.optString("name").ifBlank { continue }
            val cover = obj.optString("coverImgUrl").replace("http://", "https://").ifBlank { null }
            val count = obj.optInt("trackCount", 0)
            out.add(
                ChartGridItem(
                    id = "search_pl_$id",
                    title = name,
                    subtitle = if (count > 0) "${count}首" else "网易云歌单",
                    coverUrl = cover,
                    badge = badge,
                    playlistId = id,
                    platform = MusicPlatform.NETEASE,
                ),
            )
        }
        return out
    }

    private fun fetchNeteaseCategoryPlaylist(category: String, offset: Int = 0): ChartGridItem? {
        val encoded = URLEncoder.encode(category, "UTF-8")
        val req = Request.Builder()
            .url("https://music.163.com/api/playlist/list?cat=$encoded&order=hot&limit=1&offset=$offset")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req)
        val arr = json?.optJSONArray("playlists")
        val obj = arr?.optJSONObject(0)
        if (obj != null) {
            val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString()
            if (id != null) {
                val name = obj.optString("name").ifBlank { "${category}精选" }
                val cover = obj.optString("coverImgUrl").replace("http://", "https://").ifBlank { null }
                val count = obj.optInt("trackCount", 0)
                return ChartGridItem(
                    id = "cat_${category}_$id",
                    title = name,
                    subtitle = if (count > 0) "$category · ${count}首" else "$category 精选",
                    coverUrl = cover,
                    badge = category,
                    playlistId = id,
                    platform = MusicPlatform.NETEASE,
                )
            }
        }
        return searchNeteasePlaylist(category, category).firstOrNull()
    }

    private fun fetchNeteaseUserPlaylists(session: PlatformAccountSession): List<PlatformQuickPlaylist> {
        val plReq = Request.Builder()
            .url("https://music.163.com/api/user/playlist?uid=${session.accountUid}&limit=15&offset=0")
            .header("Cookie", session.authCookieOrToken)
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val plJson = executeJson(plReq) ?: return emptyList()
        val playlists = plJson.optJSONArray("playlist") ?: return emptyList()
        val out = mutableListOf<PlatformQuickPlaylist>()
        for (i in 0 until playlists.length()) {
            val obj = playlists.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: continue
            val name = obj.optString("name").ifBlank { continue }
            val cover = obj.optString("coverImgUrl").replace("http://", "https://").ifBlank { null }
            val count = obj.optInt("trackCount", 0)
            out.add(
                PlatformQuickPlaylist(
                    id = id,
                    title = name,
                    subtitle = "我的歌单 · ${count}首",
                    coverUrl = cover,
                    trackCount = count,
                    platform = MusicPlatform.NETEASE,
                ),
            )
        }
        return out
    }

    private fun fetchNeteasePlaylist(
        playlistId: String,
        limit: Int,
        cookie: String? = null,
    ): List<OnlineTrackItem> {
        val builder = Request.Builder()
            .url("https://music.163.com/api/v6/playlist/detail?id=$playlistId&n=$limit")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
        if (!cookie.isNullOrBlank()) {
            builder.header("Cookie", cookie)
        }
        val json = executeJson(builder.build()) ?: return emptyList()
        val tracks = json.optJSONObject("playlist")?.optJSONArray("tracks") ?: return emptyList()
        return parseNeteaseTracksArray(tracks, limit)
    }

    private fun searchNetease(query: String): List<OnlineTrackItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://music.163.com/api/cloudsearch/pc?s=$encoded&type=1&offset=0&limit=20")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req)
        val cloudSongs = json?.optJSONObject("result")?.optJSONArray("songs")
        if (cloudSongs != null && cloudSongs.length() > 0) {
            return parseNeteaseTracksArray(cloudSongs, 20)
        }
        val webReq = Request.Builder()
            .url("https://music.163.com/api/search/get/web?s=$encoded&type=1&offset=0&limit=20")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val webJson = executeJson(webReq) ?: return emptyList()
        val songs = webJson.optJSONObject("result")?.optJSONArray("songs") ?: return emptyList()
        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until songs.length()) {
            val obj = songs.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: continue
            val name = obj.optString("name").ifBlank { continue }
            val artist = joinArrayNames(obj.optJSONArray("artists"))
            val albumObj = obj.optJSONObject("album")
            val album = albumObj?.optString("name").orEmpty().ifBlank { "网易云音乐" }
            val cover = albumObj?.optString("picUrl")?.ifBlank { null }
                ?: albumObj?.optString("blurPicUrl")?.ifBlank { null }
            val durationMs = obj.optLong("duration", 180_000L)
            out.add(
                OnlineTrackItem(
                    id = id,
                    platform = MusicPlatform.NETEASE,
                    title = name,
                    artist = artist,
                    album = album,
                    coverUrl = cover?.replace("http://", "https://"),
                    durationMs = durationMs,
                    streamUrl = "https://music.163.com/song/media/outer/url?id=$id.mp3",
                    platformUri = "platform://netease/$id",
                    tagLabel = "网易云",
                ),
            )
        }
        return out
    }

    private fun parseNeteaseTracksArray(arr: JSONArray, limit: Int): List<OnlineTrackItem> {
        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until arr.length().coerceAtMost(limit)) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L).takeIf { it > 0L }?.toString() ?: continue
            val name = obj.optString("name").ifBlank { continue }
            val arArr = obj.optJSONArray("ar") ?: obj.optJSONArray("artists")
            val artist = joinArrayNames(arArr)
            val alObj = obj.optJSONObject("al") ?: obj.optJSONObject("album")
            val album = alObj?.optString("name").orEmpty().ifBlank { "网易云音乐" }
            val cover = alObj?.optString("picUrl")?.ifBlank { null }?.replace("http://", "https://")
            val durationMs = obj.optLong("dt", obj.optLong("duration", 180_000L))
            val fee = obj.optInt("fee", 0)
            val tag = when (fee) {
                1 -> "VIP"
                else -> "网易云"
            }
            out.add(
                OnlineTrackItem(
                    id = id,
                    platform = MusicPlatform.NETEASE,
                    title = name,
                    artist = artist,
                    album = album,
                    coverUrl = cover,
                    durationMs = durationMs,
                    streamUrl = "https://music.163.com/song/media/outer/url?id=$id.mp3",
                    platformUri = "platform://netease/$id",
                    tagLabel = tag,
                ),
            )
        }
        return out
    }

    private fun resolveNeteaseStreamInfo(
        songId: String,
        cookie: String?,
        platformPrefix: String = "网易云音乐",
        qualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.AUTO,
    ): ResolvedStreamInfo? {
        val candidateLevels = when (qualityPreference) {
            PlaybackQualityPreference.MASTER -> listOf("jymaster", "hires", "lossless", "exhigh", "standard")
            PlaybackQualityPreference.LOSSLESS -> listOf("lossless", "exhigh", "standard")
            PlaybackQualityPreference.AUTO -> listOf("lossless", "exhigh", "standard")
            PlaybackQualityPreference.HIGH -> listOf("exhigh", "higher", "standard")
            PlaybackQualityPreference.STANDARD -> listOf("standard", "higher")
        }

        var fallbackTrialInfo: ResolvedStreamInfo? = null
        for (reqLevel in candidateLevels) {
            val encodeType = if (reqLevel == "standard" || reqLevel == "higher" || reqLevel == "exhigh") {
                "mp3"
            } else {
                "flac"
            }
            val v1Url =
                "https://music.163.com/api/song/enhance/player/url/v1?ids=[$songId]&level=$reqLevel&encodeType=$encodeType"
            val v1Req = Request.Builder()
                .url(v1Url)
                .header("Referer", "https://music.163.com/")
                .header("User-Agent", DESKTOP_UA)
                .apply {
                    if (!cookie.isNullOrBlank()) header("Cookie", cookie)
                }
                .build()
            val v1Obj = executeJson(v1Req)?.optJSONArray("data")?.optJSONObject(0)
            val v1UrlStr = v1Obj?.optString("url").orEmpty()
            if (v1UrlStr.startsWith("http")) {
                val br = v1Obj?.optInt("br", 0) ?: 0
                val fileType = v1Obj?.optString("type").orEmpty().ifBlank {
                    v1UrlStr.substringAfterLast('.', encodeType).substringBefore('?')
                }
                val level = v1Obj?.optString("level").orEmpty().ifBlank { reqLevel }
                val isTrial = v1Obj?.optJSONObject("freeTrialInfo") != null
                val (qualityLabel, codec) = PlatformStreamQualityParser.parseNetease(
                    bitrateBps = br,
                    fileType = fileType,
                    level = level,
                    platformPrefix = platformPrefix,
                )
                val info = ResolvedStreamInfo(
                    url = v1UrlStr.replace("http://", "https://"),
                    qualityLabel = if (isTrial) "$qualityLabel (试听)" else qualityLabel,
                    codecFormat = codec,
                    bitrateBps = br,
                )
                if (!isTrial) return info
                if (fallbackTrialInfo == null) fallbackTrialInfo = info
            }
        }

        val legacyReq = Request.Builder()
            .url("https://music.163.com/api/song/enhance/player/url?ids=[$songId]&br=${qualityPreference.neteaseBr}")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .apply {
                if (!cookie.isNullOrBlank()) header("Cookie", cookie)
            }
            .build()
        val legacyObj = executeJson(legacyReq)?.optJSONArray("data")?.optJSONObject(0)
        val legacyUrl = legacyObj?.optString("url").orEmpty()
        if (legacyUrl.startsWith("http")) {
            val br = legacyObj?.optInt("br", 0) ?: 0
            val fileType = legacyObj?.optString("type").orEmpty().ifBlank {
                legacyUrl.substringAfterLast('.', "mp3").substringBefore('?')
            }
            val level = legacyObj?.optString("level").orEmpty().ifBlank { qualityPreference.neteaseLevel }
            val (qualityLabel, codec) = PlatformStreamQualityParser.parseNetease(
                bitrateBps = br,
                fileType = fileType,
                level = level,
                platformPrefix = platformPrefix,
            )
            return ResolvedStreamInfo(
                url = legacyUrl.replace("http://", "https://"),
                qualityLabel = qualityLabel,
                codecFormat = codec,
                bitrateBps = br,
            )
        }
        return fallbackTrialInfo
    }

    // ==================== Apple Music / iTunes ====================

    private fun fetchAppleMusicTopChart(limit: Int): List<OnlineTrackItem> {
        val rssReq = Request.Builder()
            .url("https://rss.applemarketingtools.com/api/v2/cn/music/most-played/$limit/songs.json")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val rssJson = executeJson(rssReq) ?: return searchAppleMusic("热门华语")
        val results = rssJson.optJSONObject("feed")?.optJSONArray("results") ?: return emptyList()
        val ids = mutableListOf<String>()
        for (i in 0 until results.length()) {
            val id = results.optJSONObject(i)?.optString("id").orEmpty()
            if (id.isNotBlank()) ids.add(id)
        }
        if (ids.isEmpty()) return emptyList()

        val lookupUrl = "https://itunes.apple.com/lookup?id=${ids.take(20).joinToString(",")}&country=cn"
        val lookupJson = executeJson(Request.Builder().url(lookupUrl).header("User-Agent", DESKTOP_UA).build())
        val lookupArr = lookupJson?.optJSONArray("results")
        if (lookupArr != null && lookupArr.length() > 0) {
            return parseItunesArray(lookupArr, MusicPlatform.APPLE_MUSIC, "Apple")
        }

        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { continue }
            val cover = obj.optString("artworkUrl100").replace("100x100bb", "600x600bb")
            out.add(
                OnlineTrackItem(
                    id = id,
                    platform = MusicPlatform.APPLE_MUSIC,
                    title = obj.optString("name"),
                    artist = obj.optString("artistName").ifBlank { "未知艺术家" },
                    album = "Apple Music 排行榜",
                    coverUrl = cover.ifBlank { null },
                    durationMs = 30_000L,
                    streamUrl = "",
                    platformUri = "platform://apple/$id",
                    tagLabel = "Apple",
                ),
            )
        }
        return out
    }

    private fun searchAppleMusic(query: String): List<OnlineTrackItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=20&country=cn")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val arr = json.optJSONArray("results") ?: return emptyList()
        return parseItunesArray(arr, MusicPlatform.APPLE_MUSIC, "Apple")
    }

    private fun fetchAppleUserPlaylists(
        session: PlatformAccountSession,
        developerToken: String,
    ): List<PlatformQuickPlaylist> {
        if (developerToken.isBlank() || session.authCookieOrToken.isBlank()) {
            return emptyList()
        }
        val req = Request.Builder()
            .url("https://api.music.apple.com/v1/me/library/playlists?limit=25")
            .header("Authorization", "Bearer $developerToken")
            .header("Music-User-Token", session.authCookieOrToken)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val arr = json.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<PlatformQuickPlaylist>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { continue }
            val attr = item.optJSONObject("attributes") ?: continue
            val name = attr.optString("name").ifBlank { continue }
            val cover = attr.optJSONObject("artwork")?.optString("url")
                ?.replace("{w}", "400")?.replace("{h}", "400")
            out.add(
                PlatformQuickPlaylist(
                    id = id,
                    title = name,
                    subtitle = "Apple 资料库歌单",
                    coverUrl = cover,
                    trackCount = 0,
                    platform = MusicPlatform.APPLE_MUSIC,
                ),
            )
        }
        return out
    }

    private fun fetchApplePlaylistTracks(
        playlistId: String,
        userToken: String,
        developerToken: String,
    ): List<OnlineTrackItem> {
        if (developerToken.isBlank() || userToken.isBlank() || playlistId == "apple_cn_top") {
            return fetchAppleMusicTopChart(25)
        }
        val req = Request.Builder()
            .url("https://api.music.apple.com/v1/me/library/playlists/$playlistId/tracks?limit=40")
            .header("Authorization", "Bearer $developerToken")
            .header("Music-User-Token", userToken)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val arr = json.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { continue }
            val attr = item.optJSONObject("attributes") ?: continue
            val artUrl = attr.optJSONObject("artwork")?.optString("url")
                ?.replace("{w}", "600")?.replace("{h}", "600")
            out.add(
                OnlineTrackItem(
                    id = id,
                    platform = MusicPlatform.APPLE_MUSIC,
                    title = attr.optString("name").ifBlank { continue },
                    artist = attr.optString("artistName").ifBlank { "未知艺术家" },
                    album = attr.optString("albumName").ifBlank { "Apple Music" },
                    coverUrl = artUrl,
                    durationMs = attr.optLong("durationInMillis", 180_000L),
                    streamUrl = "",
                    platformUri = "platform://apple/$id",
                    tagLabel = "Apple",
                ),
            )
        }
        return out
    }

    private fun parseItunesArray(
        arr: JSONArray,
        platform: MusicPlatform,
        tag: String,
    ): List<OnlineTrackItem> {
        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("wrapperType") == "collection") continue
            val id = obj.optLong("trackId", 0L).takeIf { it > 0L }?.toString() ?: continue
            val title = obj.optString("trackName").ifBlank { continue }
            val artist = obj.optString("artistName").ifBlank { "未知艺术家" }
            val album = obj.optString("collectionName").ifBlank { platform.displayName }
            val cover = obj.optString("artworkUrl100").replace("100x100bb", "600x600bb")
            val preview = obj.optString("previewUrl")
            val durationMs = obj.optLong("trackTimeMillis", 30_000L)
            out.add(
                OnlineTrackItem(
                    id = id,
                    platform = platform,
                    title = title,
                    artist = artist,
                    album = album,
                    coverUrl = cover.ifBlank { null },
                    durationMs = durationMs,
                    streamUrl = preview,
                    platformUri = "platform://${platform.name.lowercase()}/$id",
                    tagLabel = tag,
                ),
            )
        }
        return out
    }

    // ==================== QQ 音乐 ====================

    private fun fetchQqHotChart(limit: Int, topId: Int = 26): List<OnlineTrackItem> {
        val bodyJson = """
            {
              "detail": {
                "module": "musicToplist.ToplistInfoServer",
                "method": "GetDetail",
                "param": { "topId": $topId, "offset": 0, "num": $limit, "period": "" }
              },
              "comm": { "ct": 24, "cv": 0 }
            }
        """.trimIndent()
        val req = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val list = json.optJSONObject("detail")
            ?.optJSONObject("data")
            ?.optJSONObject("data")
            ?.optJSONArray("song")
            ?: json.optJSONObject("detail")?.optJSONObject("data")?.optJSONArray("songInfoList")
            ?: return emptyList()

        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until list.length()) {
            val obj = list.optJSONObject(i) ?: continue
            val mid = obj.optString("mid").ifBlank { obj.optString("songMid") }.ifBlank { continue }
            val title = obj.optString("name").ifBlank { obj.optString("title") }.ifBlank { continue }
            val singer = obj.optString("singerName").ifBlank { joinArrayNames(obj.optJSONArray("singer")) }
            val albumObj = obj.optJSONObject("album")
            val albumMid = obj.optString("albumMid").ifBlank { albumObj?.optString("mid").orEmpty() }
            val album = albumObj?.optString("name")?.ifBlank { null } ?: "QQ音乐热歌榜"
            val cover = obj.optString("cover").ifBlank {
                if (albumMid.isNotBlank()) "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg" else ""
            }
            val durationMs = obj.optLong("interval", 180L) * 1000L
            out.add(
                OnlineTrackItem(
                    id = mid,
                    platform = MusicPlatform.QQ_MUSIC,
                    title = title,
                    artist = singer,
                    album = album,
                    coverUrl = cover.ifBlank { null },
                    durationMs = durationMs.coerceAtLeast(30_000L),
                    streamUrl = "",
                    platformUri = "platform://qq_music/$mid",
                    tagLabel = "QQ音乐",
                ),
            )
        }
        return out
    }

    private fun searchQqMusic(query: String): List<OnlineTrackItem> {
        val bodyJson = JSONObject().apply {
            put(
                "comm",
                JSONObject().apply {
                    put("ct", 19)
                    put("cv", 1859)
                    put("uin", "0")
                },
            )
            put(
                "req",
                JSONObject().apply {
                    put("method", "DoSearchForQQMusicDesktop")
                    put("module", "music.search.SearchCgiService")
                    put(
                        "param",
                        JSONObject().apply {
                            put("grp", 1)
                            put("num_per_page", 20)
                            put("page_num", 1)
                            put("query", query)
                            put("search_type", 0)
                        },
                    )
                },
            )
        }.toString()

        val req = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val list = json.optJSONObject("req")
            ?.optJSONObject("data")
            ?.optJSONObject("body")
            ?.optJSONObject("song")
            ?.optJSONArray("list")
            ?: return emptyList()

        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until list.length()) {
            val obj = list.optJSONObject(i) ?: continue
            val mid = obj.optString("mid").ifBlank { continue }
            val title = obj.optString("name").ifBlank { continue }
            val artist = joinArrayNames(obj.optJSONArray("singer"))
            val albumObj = obj.optJSONObject("album")
            val albumMid = albumObj?.optString("mid").orEmpty()
            val album = albumObj?.optString("name").orEmpty().ifBlank { "QQ音乐" }
            val cover = if (albumMid.isNotBlank()) {
                "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg"
            } else {
                null
            }
            val durationMs = obj.optLong("interval", 180L) * 1000L
            out.add(
                OnlineTrackItem(
                    id = mid,
                    platform = MusicPlatform.QQ_MUSIC,
                    title = title,
                    artist = artist,
                    album = album,
                    coverUrl = cover,
                    durationMs = durationMs,
                    streamUrl = "",
                    platformUri = "platform://qq_music/$mid",
                    tagLabel = "QQ音乐",
                ),
            )
        }
        return out
    }

    private fun fetchQqUserPlaylists(session: PlatformAccountSession): List<PlatformQuickPlaylist> {
        val uin = session.accountUid
        if (uin.isBlank()) return emptyList()
        val req = Request.Builder()
            .url("https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostuin=$uin&size=15&format=json")
            .header("Cookie", session.authCookieOrToken)
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val dissList = json.optJSONObject("data")?.optJSONArray("disslist") ?: return emptyList()
        val out = mutableListOf<PlatformQuickPlaylist>()
        for (i in 0 until dissList.length()) {
            val obj = dissList.optJSONObject(i) ?: continue
            val tid = obj.optLong("tid", 0L).takeIf { it > 0L }?.toString() ?: continue
            val name = obj.optString("diss_name").ifBlank { continue }
            val cover = obj.optString("diss_cover").replace("http://", "https://").ifBlank { null }
            val count = obj.optInt("song_cnt", 0)
            out.add(
                PlatformQuickPlaylist(
                    id = tid,
                    title = name,
                    subtitle = "QQ音乐歌单 · ${count}首",
                    coverUrl = cover,
                    trackCount = count,
                    platform = MusicPlatform.QQ_MUSIC,
                ),
            )
        }
        return out
    }

    private fun fetchQqPlaylistTracksById(dissId: String, cookie: String): List<OnlineTrackItem> {
        if (dissId == "qq_hot_26") return fetchQqHotChart(30)
        val reqBuilder = Request.Builder()
            .url("https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0&disstid=$dissId&format=json")
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
        if (cookie.isNotBlank()) {
            reqBuilder.header("Cookie", cookie)
        }
        val cdJson = executeJson(reqBuilder.build()) ?: return emptyList()
        val songList = cdJson.optJSONArray("cdlist")?.optJSONObject(0)?.optJSONArray("songlist") ?: return emptyList()
        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until songList.length().coerceAtMost(50)) {
            val obj = songList.optJSONObject(i) ?: continue
            val mid = obj.optString("songmid").ifBlank { continue }
            val title = obj.optString("songname").ifBlank { continue }
            val artist = joinArrayNames(obj.optJSONArray("singer"))
            val albumMid = obj.optString("albummid")
            val cover = if (albumMid.isNotBlank()) "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg" else null
            out.add(
                OnlineTrackItem(
                    id = mid,
                    platform = MusicPlatform.QQ_MUSIC,
                    title = title,
                    artist = artist,
                    album = obj.optString("albumname").ifBlank { "QQ音乐" },
                    coverUrl = cover,
                    durationMs = obj.optLong("interval", 180L) * 1000L,
                    streamUrl = "",
                    platformUri = "platform://qq_music/$mid",
                    tagLabel = "QQ音乐",
                ),
            )
        }
        return out
    }

    private fun resolveQqStreamInfo(
        songMid: String,
        cookie: String?,
        qualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.AUTO,
    ): ResolvedStreamInfo? {
        val uin = extractCookieValue(cookie.orEmpty(), "uin")
            ?.removePrefix("o")
            ?.trimStart('0')
            ?.ifBlank { null }
            ?: "0"
        val filenames = when (qualityPreference) {
            PlaybackQualityPreference.MASTER,
            PlaybackQualityPreference.LOSSLESS,
            -> listOf("F000${songMid}.flac", "A000${songMid}.ape", "M800${songMid}.mp3", "M500${songMid}.mp3", "C400${songMid}.m4a")
            PlaybackQualityPreference.HIGH -> listOf("M800${songMid}.mp3", "M500${songMid}.mp3", "C400${songMid}.m4a")
            PlaybackQualityPreference.STANDARD -> listOf("M500${songMid}.mp3", "C400${songMid}.m4a")
            PlaybackQualityPreference.AUTO -> listOf("F000${songMid}.flac", "M800${songMid}.mp3", "M500${songMid}.mp3", "")
        }

        for (fname in filenames) {
            val filenamePart = if (fname.isNotBlank()) """, "filename": ["$fname"]""" else ""
            val bodyJson = """
                {
                  "req_0": {
                    "module": "vkey.GetVkeyServer",
                    "method": "CgiGetVkey",
                    "param": {
                      "guid": "10000",
                      "songmid": ["$songMid"],
                      "songtype": [0]$filenamePart,
                      "uin": "$uin",
                      "loginflag": 1,
                      "platform": "20"
                    }
                  },
                  "comm": { "uin": "$uin", "format": "json", "ct": 24, "cv": 0 }
                }
            """.trimIndent()
            val reqBuilder = Request.Builder()
                .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .header("Referer", "https://y.qq.com/")
                .header("User-Agent", DESKTOP_UA)
            if (!cookie.isNullOrBlank()) {
                reqBuilder.header("Cookie", cookie)
            }
            val json = executeJson(reqBuilder.build()) ?: continue
            val data = json.optJSONObject("req_0")?.optJSONObject("data") ?: continue
            val purl = data.optJSONArray("midurlinfo")?.optJSONObject(0)?.optString("purl").orEmpty()
            if (purl.isBlank()) continue
            val sip = data.optJSONArray("sip")?.optString(0).orEmpty()
                .ifBlank { "https://ws.stream.qqmusic.qq.com/" }
                .replace("http://", "https://")
            val (qualityLabel, codec, br) = PlatformStreamQualityParser.parseQqPurl(purl)
            return ResolvedStreamInfo(
                url = "$sip$purl",
                qualityLabel = qualityLabel,
                codecFormat = codec,
                bitrateBps = br,
            )
        }
        return null
    }

    // ==================== 酷狗音乐 Kugou ====================

    private fun fetchKugouChart(limit: Int, page: Int = 1, rankId: Int = 8888): List<OnlineTrackItem> {
        val req = Request.Builder()
            .url("https://mobilecdnbj.kugou.com/api/v3/rank/song?version=9108&ranktype=1&rankid=$rankId&page=$page&pagesize=$limit&plat=0")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val arr = json.optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        return parseKugouSongArray(arr, limit)
    }

    private fun searchKugou(query: String): List<OnlineTrackItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://mobileservice.kugou.com/api/v3/search/song?version=9108&plat=0&pagesize=20&showtype=1&keyword=$encoded")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req) ?: return emptyList()
        val arr = json.optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        return parseKugouSongArray(arr, 20)
    }

    private fun parseKugouSongArray(arr: JSONArray, limit: Int): List<OnlineTrackItem> {
        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until arr.length().coerceAtMost(limit)) {
            val obj = arr.optJSONObject(i) ?: continue
            val hash = obj.optString("hash").ifBlank { continue }
            val filename = obj.optString("filename")
            val songName = obj.optString("songname").ifBlank {
                filename.substringAfter(" - ", filename)
            }.ifBlank { continue }
            val singer = obj.optString("singername").ifBlank {
                if (filename.contains(" - ")) filename.substringBefore(" - ") else "未知艺术家"
            }
            val album = obj.optString("album_name").ifBlank { "酷狗音乐" }
            val albumId = obj.optString("album_id")
            val hash320 = obj.optString("320hash").ifBlank { obj.optString("hash_320") }
            val hashSq = obj.optString("sqhash").ifBlank { obj.optString("hash_flac") }
            val durationMs = obj.optLong("duration", 180L) * 1000L
            val rawCover = obj.optString("album_sizable_cover").ifBlank { obj.optString("cover") }
                .replace("{size}", "400")
                .replace("http://", "https://")
            out.add(
                OnlineTrackItem(
                    id = hash,
                    platform = MusicPlatform.KUGOU,
                    title = songName,
                    artist = singer,
                    album = album,
                    coverUrl = rawCover.ifBlank { null },
                    durationMs = durationMs,
                    streamUrl = "",
                    platformUri = "platform://kugou/$hash",
                    tagLabel = "酷狗",
                    extraId = "$albumId|$hash320|$hashSq",
                ),
            )
        }
        return out
    }

    private fun resolveKugouStreamInfo(
        hash: String,
        extraId: String,
        cookie: String? = null,
        qualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.AUTO,
    ): ResolvedStreamInfo? {
        val parts = extraId.split("|")
        val albumId = parts.getOrNull(0).orEmpty()
        val hash320 = parts.getOrNull(1).orEmpty()
        val hashSq = parts.getOrNull(2).orEmpty()

        val candidates = when (qualityPreference) {
            PlaybackQualityPreference.MASTER,
            PlaybackQualityPreference.LOSSLESS,
            PlaybackQualityPreference.AUTO,
            -> listOf(hashSq, hash320, hash)
            PlaybackQualityPreference.HIGH -> listOf(hash320, hash)
            PlaybackQualityPreference.STANDARD -> listOf(hash)
        }.map { it.trim() }.filter { it.isNotBlank() }.distinct()

        val cookieHeader = if (!cookie.isNullOrBlank()) {
            if (cookie.contains("kg_mid=")) cookie else "$cookie; kg_mid=2333abcdef1234567890abcdef123456"
        } else {
            "kg_mid=2333abcdef1234567890abcdef123456"
        }

        for (candHash in candidates) {
            val url = "https://wwwapi.kugou.com/yy/index.php?r=play/getdata&hash=$candHash&album_id=$albumId"
            val req = Request.Builder()
                .url(url)
                .header("Cookie", cookieHeader)
                .header("Referer", "https://www.kugou.com/")
                .header("User-Agent", DESKTOP_UA)
                .build()
            val json = executeJson(req) ?: continue
            val data = json.optJSONObject("data") ?: continue
            val playUrl = data.optString("play_url").ifBlank { data.optString("play_backup_url") }
                .replace("http://", "https://")
                .ifBlank { continue }
            val bitrateKbps = data.optInt("bitrate", 0)
            val extName = data.optString("extName").ifBlank { playUrl.substringAfterLast('.', "mp3").substringBefore('?') }
            val (qualityLabel, codec) = PlatformStreamQualityParser.parseKugou(bitrateKbps, extName)
            return ResolvedStreamInfo(
                url = playUrl,
                qualityLabel = qualityLabel,
                codecFormat = codec,
                bitrateBps = bitrateKbps * 1000,
            )
        }
        return null
    }

    // ==================== 汽水音乐 Soda Music (支持 qishui-api Node.js 服务) ====================

    data class QishuiQrSession(
        val token: String,
        val qrImageBase64OrUrl: String,
        val rawServerBaseUrl: String,
    )

    suspend fun requestQishuiQrCode(serverBaseUrl: String): Result<QishuiQrSession> = withContext(Dispatchers.IO) {
        runCatching {
            val base = serverBaseUrl.trim().trimEnd('/')
            require(base.startsWith("http://") || base.startsWith("https://")) {
                "请输入有效的 qishui-api 服务地址，例如 http://192.168.1.10:3000"
            }
            val endpoints = listOf("$base/auth/qrcode", "$base/login/qr/create", "$base/qr/create")
            var qrJson: JSONObject? = null
            for (ep in endpoints) {
                qrJson = executeJson(Request.Builder().url(ep).header("User-Agent", DESKTOP_UA).build())
                if (qrJson != null) break
            }
            val obj = qrJson?.optJSONObject("data") ?: qrJson
                ?: error("无法连接 qishui-api 服务，请检查地址与 Node.js 服务状态")
            val token = obj.optString("token")
                .ifBlank { obj.optString("qrcode_token") }
                .ifBlank { obj.optString("key") }
                .ifBlank { error("qishui-api 未返回有效的扫码凭证") }
            val qrUrl = obj.optString("qrcode_index_url")
                .ifBlank { obj.optString("qrcode") }
                .ifBlank { obj.optString("qrimg") }
                .ifBlank { obj.optString("url") }
                .ifBlank { error("qishui-api 未返回二维码图像数据") }
            QishuiQrSession(token = token, qrImageBase64OrUrl = qrUrl, rawServerBaseUrl = base)
        }
    }

    suspend fun checkQishuiQrStatus(qrSession: QishuiQrSession): Result<PlatformAccountSession?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = qrSession.rawServerBaseUrl
                val enc = URLEncoder.encode(qrSession.token, "UTF-8")
                val endpoints = listOf(
                    "$base/auth/qrcode/check?token=$enc",
                    "$base/login/qr/check?key=$enc",
                    "$base/passport/web/check_qrconnect/?qrcode_token=$enc",
                )
                var resJson: JSONObject? = null
                for (ep in endpoints) {
                    resJson = executeJson(Request.Builder().url(ep).header("User-Agent", DESKTOP_UA).build())
                    if (resJson != null) break
                }
                val data = resJson?.optJSONObject("data") ?: resJson ?: return@runCatching null
                val status = data.optString("status").lowercase()
                val code = resJson?.optInt("code", -1) ?: -1
                val confirmed = status == "confirmed" || status == "success" || code == 803 || code == 0 && data.optString("cookie").isNotBlank()
                if (!confirmed) return@runCatching null

                val cookie = data.optString("cookie")
                    .ifBlank { data.optString("token") }
                    .ifBlank { error("扫码已确认，但未从 qishui-api 获取到 Cookie") }
                val meJson = executeJson(
                    Request.Builder()
                        .url("$base/luna/pc/me")
                        .header("Cookie", cookie)
                        .build(),
                )?.optJSONObject("data")
                val nickname = meJson?.optString("nickname")?.ifBlank { null } ?: "汽水音乐会员"
                val uid = meJson?.optString("uid")?.ifBlank { null } ?: ""
                val avatar = meJson?.optString("avatar_url")?.ifBlank { null }
                val session = PlatformAccountSession(
                    platform = MusicPlatform.SODA,
                    isLoggedIn = true,
                    displayName = nickname,
                    accountUid = uid,
                    avatarUrl = avatar,
                    authCookieOrToken = cookie,
                    refreshToken = base, // store qishui-api base URL in refreshToken
                    lastSyncedAtMs = System.currentTimeMillis(),
                )
                accountStore.saveSession(session)
                syncPlatformFavorites(MusicPlatform.SODA)
                accountStore.getSession(MusicPlatform.SODA)
            }
        }

    private fun fetchSodaChart(limit: Int, seed: Int = 0): List<OnlineTrackItem> {
        val douyinPlaylists = listOf("6688069460", "5213356842", "2884035")
        val targetId = douyinPlaylists[seed % douyinPlaylists.size]
        val douyinTracks = runCatching {
            fetchNeteasePlaylist(targetId, limit).map {
                it.copy(
                    platform = MusicPlatform.SODA,
                    tagLabel = "汽水",
                    platformUri = "platform://soda/${it.id}",
                )
            }
        }.getOrDefault(emptyList())
        if (douyinTracks.isNotEmpty()) return douyinTracks
        return fetchQqHotChart(limit).map {
            it.copy(
                platform = MusicPlatform.SODA,
                tagLabel = "汽水",
                platformUri = "platform://soda/${it.id}",
            )
        }
    }

    private fun resolveQishuiApiStreamInfo(
        baseUrl: String,
        trackId: String,
        cookie: String,
        qualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.AUTO,
    ): ResolvedStreamInfo? {
        val enc = URLEncoder.encode(trackId, "UTF-8")
        val qParam = "&quality=${qualityPreference.neteaseLevel}&br=${qualityPreference.neteaseBr}"
        val endpoints = listOf(
            "$baseUrl/audio/info?id=$enc$qParam",
            "$baseUrl/track/detail?id=$enc$qParam",
        )
        for (ep in endpoints) {
            val reqBuilder = Request.Builder()
                .url(ep)
                .header("User-Agent", DESKTOP_UA)
            if (cookie.isNotBlank()) reqBuilder.header("Cookie", cookie)
            val json = executeJson(reqBuilder.build()) ?: continue
            val data = json.optJSONObject("data") ?: json
            val url = data.optString("url")
                .ifBlank { data.optString("play_url") }
                .ifBlank { data.optJSONObject("audio")?.optString("url").orEmpty() }
                .replace("http://", "https://")
            if (url.startsWith("http")) {
                val codec = data.optString("codec").ifBlank { data.optString("ext", "M4A") }.uppercase()
                val brRaw = data.optInt("bitrate", 256_000)
                val brBps = if (brRaw in 1..2000) brRaw * 1000 else brRaw
                val kbps = (brBps / 1000).coerceAtLeast(0)
                val label = when {
                    codec == "FLAC" -> "汽水音乐 · 无损 FLAC" + if (kbps > 0) " ${kbps}kbps" else ""
                    kbps > 0 -> "汽水音乐 · $codec ${kbps}kbps"
                    else -> "汽水音乐 · qishui-api ${qualityPreference.shortBadge}"
                }
                return ResolvedStreamInfo(
                    url = url,
                    qualityLabel = label,
                    codecFormat = codec,
                    bitrateBps = brBps,
                )
            }
        }
        return null
    }

    private fun fetchQishuiUserPlaylists(
        baseUrl: String,
        cookie: String,
    ): List<PlatformQuickPlaylist> {
        val endpoints = listOf("$baseUrl/user/playlists", "$baseUrl/luna/pc/user/playlists")
        var json: JSONObject? = null
        for (ep in endpoints) {
            json = executeJson(
                Request.Builder()
                    .url(ep)
                    .header("Cookie", cookie)
                    .header("User-Agent", DESKTOP_UA)
                    .build(),
            )
            if (json != null) break
        }
        val arr = json?.optJSONArray("playlists")
            ?: json?.optJSONObject("data")?.optJSONArray("playlists")
            ?: return emptyList()
        val out = mutableListOf<PlatformQuickPlaylist>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { continue }
            val title = obj.optString("title").ifBlank { obj.optString("name") }.ifBlank { continue }
            val cover = obj.optString("cover").ifBlank { obj.optString("pic") }.ifBlank { null }
            val count = obj.optInt("track_count", obj.optInt("count", 0))
            out.add(
                PlatformQuickPlaylist(
                    id = id,
                    title = title,
                    subtitle = if (count > 0) "汽水音乐歌单 · ${count}首" else "汽水音乐歌单",
                    coverUrl = cover,
                    trackCount = count,
                    platform = MusicPlatform.SODA,
                ),
            )
        }
        return out
    }

    private fun fetchQishuiPlaylistTracks(
        baseUrl: String,
        playlistId: String,
        cookie: String,
    ): List<OnlineTrackItem> {
        val enc = URLEncoder.encode(playlistId, "UTF-8")
        val json = executeJson(
            Request.Builder()
                .url("$baseUrl/playlist/detail?id=$enc")
                .header("Cookie", cookie)
                .header("User-Agent", DESKTOP_UA)
                .build(),
        ) ?: return emptyList()
        val arr = json.optJSONArray("tracks")
            ?: json.optJSONObject("data")?.optJSONArray("tracks")
            ?: return emptyList()
        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").ifBlank { continue }
            val title = obj.optString("name").ifBlank { obj.optString("title") }.ifBlank { continue }
            val artist = obj.optString("artist").ifBlank { obj.optString("artists", "未知艺术家") }
            val album = obj.optString("album").ifBlank { "汽水音乐" }
            val cover = obj.optString("cover").ifBlank { null }
            val durationMs = obj.optLong("duration", 180_000L)
                .let { if (it < 10_000L) it * 1000L else it }
            out.add(
                OnlineTrackItem(
                    id = id,
                    platform = MusicPlatform.SODA,
                    title = title,
                    artist = artist,
                    album = album,
                    coverUrl = cover,
                    durationMs = durationMs,
                    streamUrl = obj.optString("url"),
                    platformUri = "platform://soda/$id",
                    tagLabel = "汽水",
                ),
            )
        }
        return out
    }

    private fun searchSoda(query: String): List<OnlineTrackItem> {
        return searchNetease(query).take(15).map {
            it.copy(
                platform = MusicPlatform.SODA,
                tagLabel = "汽水",
            )
        }
    }

    // ==================== Utilities ====================

    private fun executeJson(request: Request): JSONObject? {
        return executeJsonWithStatus(request).second
    }

    private fun executeJsonWithStatus(request: Request): Pair<Int, JSONObject?> {
        return runCatching {
            httpClient.newCall(request).execute().use { resp ->
                val code = resp.code
                val raw = resp.body?.string()?.trim().orEmpty()
                if (!resp.isSuccessful || raw.isEmpty()) return@use code to null
                val clean = if (raw.startsWith("callback(") && raw.endsWith(")")) {
                    raw.removePrefix("callback(").removeSuffix(")")
                } else {
                    raw
                }
                val parsed = runCatching { JSONObject(clean) }.getOrNull()
                code to parsed
            }
        }.getOrDefault(-1 to null)
    }

    private fun joinArrayNames(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return "未知艺术家"
        val names = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val n = arr.optJSONObject(i)?.optString("name").orEmpty().trim()
            if (n.isNotBlank()) names.add(n)
        }
        return if (names.isEmpty()) "未知艺术家" else names.joinToString(" / ")
    }

    companion object {
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        fun extractCookieValue(cookieHeader: String, key: String): String? {
            val parts = cookieHeader.split(";")
            for (part in parts) {
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val k = part.substring(0, eq).trim()
                    if (k.equals(key, ignoreCase = true)) {
                        return part.substring(eq + 1).trim().ifBlank { null }
                    }
                }
            }
            return null
        }

        fun parseAppleWebAuthPayload(raw: String): Triple<String, String, String> {
            val trimmed = raw.trim()
            if (trimmed.startsWith("APPLE_WEB_TEMP:::")) {
                val parts = trimmed.split(":::", limit = 4)
                val devTok = parts.getOrNull(1).orEmpty().trim()
                val directUser = parts.getOrNull(2).orEmpty().trim()
                val rawCookies = parts.getOrNull(3).orEmpty().trim()
                val userTok = directUser.ifBlank {
                    extractCookieValue(rawCookies, "media-user-token").orEmpty()
                }
                return Triple(devTok, userTok, rawCookies)
            }
            if (trimmed.startsWith("MUSICKIT_AUTH:::")) {
                val parts = trimmed.split(":::", limit = 3)
                return Triple(parts.getOrNull(1).orEmpty().trim(), parts.getOrNull(2).orEmpty().trim(), "")
            }
            val userFromCookie = extractCookieValue(trimmed, "media-user-token").orEmpty()
            return Triple("", userFromCookie.ifBlank { trimmed }, trimmed)
        }
    }
}
