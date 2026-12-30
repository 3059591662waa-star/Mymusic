package com.example.data

import com.example.dsf.PlaybackQualityPreference
import com.example.player.AppleMusicWebViewConfig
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
import okhttp3.FormBody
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

    private fun fetchAppleWebDeveloperToken(
        forceRefresh: Boolean = false,
        preferredStorefront: String = "cn",
    ): String {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedAppleWebDevToken.isNotBlank() && (now - cachedAppleWebDevTokenAtMs) < 6 * 3600_000L) {
            return cachedAppleWebDevToken
        }
        val jwtRegex = Regex("""eyJ[A-Za-z0-9_-]{20,}\.eyJ[A-Za-z0-9_-]{20,}\.[A-Za-z0-9_-]{20,}""")
        val metaRegex1 = Regex(
            """<meta[^>]*name=["']desktop-music-app/config/environment["'][^>]*content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        val metaRegex2 = Regex(
            """<meta[^>]*content=["']([^"']+)["'][^>]*name=["']desktop-music-app/config/environment["']""",
            RegexOption.IGNORE_CASE,
        )
        val scriptRegex = Regex("""(?:src|href)=["']([^"']*?/assets/[^"']+\.js)["']""", RegexOption.IGNORE_CASE)

        val sf = AppleMusicWebViewConfig.normalizeStorefront(preferredStorefront)
        val candidatePages = listOf(
            "https://music.apple.com/$sf/",
            "https://music.apple.com/cn/",
            "https://music.apple.com/us/",
        ).distinct()

        for (pageUrl in candidatePages) {
            val html = runCatching {
                val req = Request.Builder()
                    .url(pageUrl)
                    .header("User-Agent", DESKTOP_UA)
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                }
            }.getOrDefault("")
            if (html.isBlank()) continue

            val metaRaw = metaRegex1.find(html)?.groupValues?.getOrNull(1)
                ?: metaRegex2.find(html)?.groupValues?.getOrNull(1)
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

            val inlineJwt = jwtRegex.find(html)?.value.orEmpty()
            if (inlineJwt.isNotBlank()) {
                cachedAppleWebDevToken = inlineJwt
                cachedAppleWebDevTokenAtMs = now
                return inlineJwt
            }

            val scriptPaths = scriptRegex.findAll(html)
                .mapNotNull { it.groupValues.getOrNull(1) }
                .distinct()
                .sortedByDescending { it.contains("index", ignoreCase = true) }
                .take(5)
                .toList()
            for (jsRel in scriptPaths) {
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
        return fetchAppleWebDeveloperToken(
            forceRefresh = forceRefresh,
            preferredStorefront = session?.effectiveStorefront() ?: "cn",
        )
    }

    private fun fetchAppleAccountStorefront(
        developerToken: String,
        userToken: String,
    ): String? {
        if (developerToken.isBlank() || userToken.isBlank()) return null
        val req = Request.Builder()
            .url("https://api.music.apple.com/v1/me/storefront")
            .header("Authorization", "Bearer $developerToken")
            .header("Music-User-Token", userToken)
            .header("Origin", "https://music.apple.com")
            .header("Referer", "https://music.apple.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val (code, json) = executeJsonWithStatus(req)
        if (code !in 200..299 || json == null) return null
        val rawId = json.optJSONArray("data")
            ?.optJSONObject(0)
            ?.optString("id")
            .orEmpty()
            .trim()
        return rawId.takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' } }?.lowercase()
    }

    sealed interface AppleTokenValidationResult {
        data class Valid(val storefront: String?) : AppleTokenValidationResult
        data object Unauthorized : AppleTokenValidationResult
        data class NetworkError(val detail: String) : AppleTokenValidationResult
        data class OtherHttpError(val code: Int) : AppleTokenValidationResult
    }

    fun validateAppleUserToken(
        developerToken: String,
        userToken: String,
        storefrontHint: String = "cn",
    ): AppleTokenValidationResult {
        if (userToken.isBlank()) return AppleTokenValidationResult.Unauthorized
        var devTok = developerToken.trim()
        if (devTok.isBlank()) {
            devTok = fetchAppleWebDeveloperToken(forceRefresh = true, preferredStorefront = storefrontHint)
        }
        if (devTok.isBlank()) {
            return AppleTokenValidationResult.NetworkError("无法获取 Apple Music 网页授权配置")
        }
        val firstReq = Request.Builder()
            .url("https://api.music.apple.com/v1/me/storefront")
            .header("Authorization", "Bearer $devTok")
            .header("Music-User-Token", userToken)
            .header("Origin", "https://music.apple.com")
            .header("Referer", AppleMusicWebViewConfig.buildStorefrontUrl(storefrontHint))
            .header("User-Agent", AppleMusicWebViewConfig.MOBILE_CHROME_UA)
            .build()
        val (code1, json1) = executeJsonWithStatus(firstReq)
        if (code1 in 200..299) {
            val sf = json1?.optJSONArray("data")?.optJSONObject(0)?.optString("id")
                ?.trim()?.lowercase()
                ?.takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }
            return AppleTokenValidationResult.Valid(sf)
        }
        if (code1 == 401 || code1 == 403) {
            val freshDev = fetchAppleWebDeveloperToken(forceRefresh = true, preferredStorefront = storefrontHint)
            if (freshDev.isNotBlank() && freshDev != devTok) {
                val retryReq = Request.Builder()
                    .url("https://api.music.apple.com/v1/me/storefront")
                    .header("Authorization", "Bearer $freshDev")
                    .header("Music-User-Token", userToken)
                    .header("Origin", "https://music.apple.com")
                    .header("Referer", AppleMusicWebViewConfig.buildStorefrontUrl(storefrontHint))
                    .header("User-Agent", AppleMusicWebViewConfig.MOBILE_CHROME_UA)
                    .build()
                val (code2, json2) = executeJsonWithStatus(retryReq)
                if (code2 in 200..299) {
                    val sf2 = json2?.optJSONArray("data")?.optJSONObject(0)?.optString("id")
                        ?.trim()?.lowercase()
                        ?.takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }
                    return AppleTokenValidationResult.Valid(sf2)
                }
                return if (code2 == 401 || code2 == 403) {
                    AppleTokenValidationResult.Unauthorized
                } else if (code2 < 0) {
                    AppleTokenValidationResult.NetworkError("网络异常，无法验证 Apple Music 凭证")
                } else {
                    AppleTokenValidationResult.OtherHttpError(code2)
                }
            }
            return AppleTokenValidationResult.Unauthorized
        }
        if (code1 < 0) {
            return AppleTokenValidationResult.NetworkError("网络异常，无法连接 Apple Music")
        }
        return AppleTokenValidationResult.OtherHttpError(code1)
    }

    suspend fun clearAppleAuthOnly(keepStorefront: String? = null) = withContext(Dispatchers.IO) {
        accountStore.clearAuthStateKeepSettings(MusicPlatform.APPLE_MUSIC, keepStorefront)
    }

    suspend fun updateAppleStorefront(storefront: String): PlatformAccountSession = withContext(Dispatchers.IO) {
        val normalized = AppleMusicWebViewConfig.normalizeStorefront(storefront)
        accountStore.updateStorefront(MusicPlatform.APPLE_MUSIC, normalized)
        accountStore.getSession(MusicPlatform.APPLE_MUSIC)
    }

    suspend fun getApplePlaybackSession(): PlatformAccountSession = withContext(Dispatchers.IO) {
        val session = accountStore.getSession(MusicPlatform.APPLE_MUSIC)
        if (!session.isLoggedIn || session.isSessionExpired || session.authCookieOrToken.isBlank()) {
            return@withContext session.copy(authCookieOrToken = "")
        }
        var updated = session
        var devTok = effectiveAppleDeveloperToken(session)
        if (devTok.isBlank()) {
            devTok = fetchAppleWebDeveloperToken(forceRefresh = true, preferredStorefront = session.effectiveStorefront())
        }
        // Always validate the local user token before ever exposing it to WebView
        when (val check = validateAppleUserToken(devTok, updated.authCookieOrToken, updated.effectiveStorefront())) {
            is AppleTokenValidationResult.Unauthorized -> {
                // Immediately discard expired local token so it never gets injected or overwrites fresh cookies
                accountStore.clearAuthStateKeepSettings(MusicPlatform.APPLE_MUSIC, updated.effectiveStorefront())
                accountStore.updateSessionExpiry(MusicPlatform.APPLE_MUSIC, true)
                return@withContext accountStore.getSession(MusicPlatform.APPLE_MUSIC).copy(
                    isLoggedIn = false,
                    isSessionExpired = true,
                    authCookieOrToken = "",
                )
            }
            is AppleTokenValidationResult.Valid -> {
                if (devTok.isNotBlank() && session.refreshToken != devTok) {
                    updated = updated.copy(refreshToken = devTok, isSessionExpired = false)
                    accountStore.saveSession(updated)
                }
                if (!check.storefront.isNullOrBlank() && updated.storefrontCode.isBlank()) {
                    accountStore.updateStorefront(MusicPlatform.APPLE_MUSIC, check.storefront)
                    updated = accountStore.getSession(MusicPlatform.APPLE_MUSIC)
                }
                return@withContext updated
            }
            is AppleTokenValidationResult.NetworkError,
            is AppleTokenValidationResult.OtherHttpError,
            -> {
                // Do not inject an unverified token when offline/error; let WebView use its persisted cookie jar
                return@withContext updated.copy(authCookieOrToken = "")
            }
        }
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
            var storedStorefront = ""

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
                    uid = extractQqUin(cookie)
                    displayName = if (uid.isNotBlank() && uid != "0") "QQ用户 ($uid)" else "QQ音乐用户"
                    if (uid.isNotBlank() && uid.all { it.isDigit() } && uid != "0") {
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
                    val parsed = parseAppleWebAuthPayloadWithStorefront(cookie)
                    storedToken = parsed.userToken
                    val hintSf = AppleMusicWebViewConfig.normalizeStorefront(parsed.storefrontCode)
                    require(storedToken.isNotBlank()) {
                        "未检测到 Apple Music 登录状态，请先完成登录后再点击「完成同步」。"
                    }
                    storedRefresh = parsed.developerToken.ifBlank {
                        fetchAppleWebDeveloperToken(forceRefresh = true, preferredStorefront = hintSf)
                    }
                    val validation = validateAppleUserToken(storedRefresh, storedToken, hintSf)
                    val apiStorefront = when (validation) {
                        is AppleTokenValidationResult.Valid -> validation.storefront
                        is AppleTokenValidationResult.Unauthorized -> {
                            accountStore.clearAuthStateKeepSettings(MusicPlatform.APPLE_MUSIC, hintSf)
                            throw IllegalStateException("Apple Music 登录凭证已失效（401/403），请重新登录。")
                        }
                        is AppleTokenValidationResult.NetworkError -> {
                            throw IllegalStateException("网络异常，无法验证 Apple Music 登录状态，请检查网络或 VPN 后重试。")
                        }
                        is AppleTokenValidationResult.OtherHttpError -> {
                            throw IllegalStateException("Apple Music 登录验证失败（HTTP ${validation.code}），请稍后重试。")
                        }
                    }
                    if (!apiStorefront.isNullOrBlank() && apiStorefront != hintSf) {
                        throw IllegalStateException(
                            "地区或 VPN 出口不一致：当前页面为 ${hintSf.uppercase()} 区，账号地区为 ${apiStorefront.uppercase()} 区，请切换至 ${apiStorefront.uppercase()} 区并保持 VPN 一致后重试。",
                        )
                    }
                    storedStorefront = AppleMusicWebViewConfig.normalizeStorefront(apiStorefront ?: hintSf)
                    // Check active subscription explicitly so non-subscribers get accurate feedback
                    val subReq = Request.Builder()
                        .url("https://api.music.apple.com/v1/me/account?meta=subscription")
                        .header("Authorization", "Bearer $storedRefresh")
                        .header("Music-User-Token", storedToken)
                        .header("Origin", "https://music.apple.com")
                        .header("Referer", AppleMusicWebViewConfig.buildStorefrontUrl(storedStorefront))
                        .header("User-Agent", AppleMusicWebViewConfig.MOBILE_CHROME_UA)
                        .build()
                    val (subCode, subJson) = executeJsonWithStatus(subReq)
                    if (subCode in 200..299 && subJson != null) {
                        val vipCheck = parseAppleVipInfo(subJson)
                        if (!vipCheck.isVip) {
                            throw IllegalStateException("已登录 Apple Music，但该账号未开通有效订阅（无法播放完整曲目）。")
                        }
                    }
                    displayName = "Apple Music (${storedStorefront.uppercase()})"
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
                storefrontCode = storedStorefront,
            )
            accountStore.saveSession(session)
            runCatching { refreshPlatformVipStatus(platform) }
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
            } else {
                runCatching { refreshPlatformVipStatus(platform) }
            }
        }
        expiredPlatforms
    }

    suspend fun validatePlatformSession(platform: MusicPlatform): Boolean = withContext(Dispatchers.IO) {
        val session = accountStore.getSession(platform)
        if (!session.isLoggedIn) return@withContext false
        val isValid = runCatching { validateSingleSession(platform, session) }.getOrDefault(true)
        accountStore.updateSessionExpiry(platform, !isValid)
        if (isValid) {
            runCatching { refreshPlatformVipStatus(platform) }
        }
        isValid
    }

    suspend fun refreshPlatformVipStatus(platform: MusicPlatform): PlatformAccountSession =
        withContext(Dispatchers.IO) {
            val session = accountStore.getSession(platform)
            if (!session.isLoggedIn || session.isSessionExpired) return@withContext session
            val token = session.authCookieOrToken.trim()
            if (token.isBlank()) return@withContext session

            var fetchedAny = false
            var vipInfo = PlatformVipInfo(false, "")
            var updatedName: String? = null
            var updatedAvatar: String? = null

            when (platform) {
                MusicPlatform.NETEASE -> {
                    val vipReq = Request.Builder()
                        .url("https://music.163.com/api/music-vip-membership/client/vip/info")
                        .header("Cookie", token)
                        .header("Referer", "https://music.163.com/")
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                    val (vipCode, vipJson) = executeJsonWithStatus(vipReq)
                    val accReq = Request.Builder()
                        .url("https://music.163.com/api/w/nuser/account/get")
                        .header("Cookie", token)
                        .header("Referer", "https://music.163.com/")
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                    val (accCode, accJson) = executeJsonWithStatus(accReq)
                    if (vipCode in 200..299 || accCode in 200..299) {
                        fetchedAny = vipJson != null || accJson != null
                        vipInfo = parseNeteaseVipInfo(vipJson, accJson)
                        val profile = accJson?.optJSONObject("profile")
                        updatedName = profile?.optString("nickname")?.ifBlank { null }
                        updatedAvatar = profile?.optString("avatarUrl")?.ifBlank { null }?.replace("http://", "https://")
                    }
                }

                MusicPlatform.QQ_MUSIC -> {
                    val uin = extractQqUin(token, session.accountUid).ifBlank { "0" }
                    val qmKey = extractQqKey(token)
                    val gtk = computeQqGtk(token)
                    val loginType = if (
                        extractCookieValue(token, "wxuin") != null ||
                        extractCookieValue(token, "wxopenid") != null
                    ) {
                        1
                    } else {
                        2
                    }
                    val uinNum = uin.toLongOrNull() ?: 0L
                    val bodyObj = JSONObject().apply {
                        put(
                            "vip",
                            JSONObject().apply {
                                put("module", "music.vip.VipInfoServer")
                                put("method", "GetVipInfo")
                                put("param", JSONObject().apply { put("uin", uin) })
                            },
                        )
                        put(
                            "vipCenter",
                            JSONObject().apply {
                                put("module", "VipCenter.VipInfoServer")
                                put("method", "GetVipInfo")
                                put("param", JSONObject())
                            },
                        )
                        put(
                            "user",
                            JSONObject().apply {
                                put("module", "music.UserInfo.UserInfoServer")
                                put("method", "GetUserCenterInfo")
                                put("param", JSONObject().apply { put("uin", uin) })
                            },
                        )
                        if (uinNum > 0L) {
                            put(
                                "base",
                                JSONObject().apply {
                                    put("module", "userInfo.BaseUserInfoServer")
                                    put("method", "get_user_baseinfo_v2")
                                    put(
                                        "param",
                                        JSONObject().apply {
                                            put("vec_uin", JSONArray().apply { put(uin) })
                                        },
                                    )
                                },
                            )
                        }
                        put(
                            "comm",
                            JSONObject().apply {
                                put("uin", uin)
                                put("g_tk", gtk)
                                if (qmKey.isNotBlank()) put("authst", qmKey)
                                put("tmeLoginType", loginType)
                                put("format", "json")
                                put("ct", 24)
                                put("cv", 0)
                            },
                        )
                    }
                    val musicuReq = Request.Builder()
                        .url("https://u.y.qq.com/cgi-bin/musicu.fcg?_=${System.currentTimeMillis()}&g_tk=$gtk")
                        .post(bodyObj.toString().toRequestBody("application/json".toMediaType()))
                        .header("Cookie", token)
                        .header("Origin", "https://y.qq.com")
                        .header("Referer", "https://y.qq.com/")
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                    val (mCode, mJson) = executeJsonWithStatus(musicuReq)

                    val portalReq = Request.Builder()
                        .url(
                            "https://c.y.qq.com/portal/fcgi-bin/fcg_get_user_vipinfo.fcg" +
                                "?g_tk=$gtk&loginUin=$uin&hostUin=0&format=json" +
                                "&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0",
                        )
                        .header("Cookie", token)
                        .header("Referer", "https://y.qq.com/")
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                    val (pCode, pJson) = executeJsonWithStatus(portalReq)

                    val homepageReq = Request.Builder()
                        .url(
                            "https://c.y.qq.com/rsc/fcgi-bin/fcg_get_profile_homepage.fcg" +
                                "?cid=205360838&userid=$uin&reqfrom=1&format=json&g_tk=$gtk&loginUin=$uin",
                        )
                        .header("Cookie", token)
                        .header("Referer", "https://y.qq.com/")
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                    val (hCode, hJson) = executeJsonWithStatus(homepageReq)

                    if (mCode in 200..299 || pCode in 200..299 || hCode in 200..299) {
                        fetchedAny = mJson != null || pJson != null || hJson != null
                        val (parsedVip, parsedNick) = parseQqVipInfo(mJson, pJson, hJson)
                        vipInfo = parsedVip
                        updatedName = parsedNick
                        updatedAvatar = hJson?.optJSONObject("data")?.optJSONObject("creator")
                            ?.optString("headpic")
                            ?.replace("http://", "https://")
                            ?.ifBlank { null }
                    }
                }

                MusicPlatform.KUGOU -> {
                    val userReq = Request.Builder()
                        .url("https://wwwapi.kugou.com/yy/index.php?r=user/getinfo")
                        .header("Cookie", token)
                        .header("Referer", "https://www.kugou.com/")
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                    val (uCode, uJson) = executeJsonWithStatus(userReq)
                    val vipReq = Request.Builder()
                        .url("https://gateway.kugou.com/v1/vip_info")
                        .header("Cookie", token)
                        .header("Referer", "https://www.kugou.com/")
                        .header("User-Agent", DESKTOP_UA)
                        .build()
                    val (vCode, vJson) = executeJsonWithStatus(vipReq)
                    if (uCode in 200..299 || vCode in 200..299) {
                        fetchedAny = uJson != null || vJson != null
                        val (parsedVip, parsedNick, parsedAvatar) = parseKugouVipInfo(uJson, vJson)
                        vipInfo = parsedVip
                        updatedName = parsedNick
                        updatedAvatar = parsedAvatar
                    }
                }

                MusicPlatform.APPLE_MUSIC -> {
                    var devTok = effectiveAppleDeveloperToken(session)
                    if (devTok.isBlank()) {
                        devTok = fetchAppleWebDeveloperToken(
                            forceRefresh = true,
                            preferredStorefront = session.effectiveStorefront(),
                        )
                    }
                    if (devTok.isNotBlank()) {
                        val apiStorefront = fetchAppleAccountStorefront(devTok, token)
                        if (!apiStorefront.isNullOrBlank() && apiStorefront != session.storefrontCode) {
                            accountStore.updateStorefront(MusicPlatform.APPLE_MUSIC, apiStorefront)
                        }
                        val req = Request.Builder()
                            .url("https://api.music.apple.com/v1/me/account?meta=subscription")
                            .header("Authorization", "Bearer $devTok")
                            .header("Music-User-Token", token)
                            .header("Origin", "https://music.apple.com")
                            .header("Referer", AppleMusicWebViewConfig.buildStorefrontUrl(apiStorefront ?: session.effectiveStorefront()))
                            .build()
                        val (code, json) = executeJsonWithStatus(req)
                        if (code in 200..299 && json != null) {
                            fetchedAny = true
                            vipInfo = parseAppleVipInfo(json)
                        }
                    }
                }

                MusicPlatform.SODA -> {
                    val base = session.refreshToken.trimEnd('/')
                    if (base.startsWith("http")) {
                        var meJson: JSONObject? = null
                        for (ep in listOf("$base/luna/pc/me", "$base/api/me", "$base/me")) {
                            val (code, json) = executeJsonWithStatus(
                                Request.Builder()
                                    .url(ep)
                                    .header("Cookie", token)
                                    .header("Authorization", "Bearer $token")
                                    .header("User-Agent", DESKTOP_UA)
                                    .build(),
                            )
                            if (code in 200..299 && json != null) {
                                meJson = json.optJSONObject("data") ?: json
                                if (meJson != null) break
                            }
                        }
                        if (meJson != null) {
                            fetchedAny = true
                            val (parsedVip, parsedNick, parsedAvatar) = parseLibresodaVipInfo(meJson)
                            vipInfo = parsedVip
                            updatedName = parsedNick
                            updatedAvatar = parsedAvatar
                        }
                    }
                }
            }

            if (fetchedAny) {
                accountStore.updateVipStatus(
                    platform = platform,
                    isVip = vipInfo.isVip,
                    vipLevelLabel = vipInfo.vipLevelLabel,
                    displayName = updatedName,
                    avatarUrl = updatedAvatar,
                )
            }
            accountStore.getSession(platform)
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
                val devTok = effectiveAppleDeveloperToken(session)
                when (validateAppleUserToken(devTok, token, session.effectiveStorefront())) {
                    is AppleTokenValidationResult.Valid -> true
                    is AppleTokenValidationResult.Unauthorized -> {
                        accountStore.clearAuthStateKeepSettings(MusicPlatform.APPLE_MUSIC, session.effectiveStorefront())
                        false
                    }
                    is AppleTokenValidationResult.NetworkError,
                    is AppleTokenValidationResult.OtherHttpError,
                    -> true // 网络异常不误判为登录失效
                }
            }

            MusicPlatform.QQ_MUSIC -> {
                val uin = extractQqUin(token, session.accountUid)
                val hasKey = extractQqKey(token).isNotBlank() ||
                    listOf("qqmusic_key", "qm_keyst", "musickey", "p_skey", "psrf_qqaccess_token", "wxuin", "euin")
                        .any { extractCookieValue(token, it) != null }
                if (uin.isBlank() || !hasKey) return false
                val gtk = computeQqGtk(token)
                val req = Request.Builder()
                    .url("https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostuin=$uin&size=1&format=json&g_tk=$gtk")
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
                    val endpoints = listOf("$base/luna/pc/me", "$base/api/me", "$base/me")
                    var code = -1
                    var json: JSONObject? = null
                    for (ep in endpoints) {
                        val res = executeJsonWithStatus(
                            Request.Builder()
                                .url(ep)
                                .header("Cookie", token)
                                .header("Authorization", "Bearer $token")
                                .header("User-Agent", DESKTOP_UA)
                                .build(),
                        )
                        code = res.first
                        json = res.second
                        if (code in 200..499 && (json != null || code == 401 || code == 403)) break
                    }
                    if (code == 401 || code == 403) return false
                    if (code < 0 || json == null) return true
                    val respCode = json.optInt("code", 200)
                    val status = json.optString("status").lowercase()
                    respCode != 401 && status != "unauthorized" && status != "expired"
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

    suspend fun syncTrackLikeToPlatform(
        item: OnlineTrackItem,
        like: Boolean,
    ): PlatformLikeSyncResult = withContext(Dispatchers.IO) {
        val session = accountStore.getSession(item.platform)
        if (!session.isLoggedIn || session.isSessionExpired) {
            return@withContext PlatformLikeSyncResult(
                status = PlatformLikeSyncStatus.NOT_LOGGED_IN,
                message = "${item.platform.displayName}未登录",
            )
        }
        val token = session.authCookieOrToken.trim()
        if (token.isBlank()) {
            return@withContext PlatformLikeSyncResult(
                status = PlatformLikeSyncStatus.NOT_LOGGED_IN,
                message = "${item.platform.displayName}凭证为空",
            )
        }

        val synced = runCatching {
            when (item.platform) {
                MusicPlatform.NETEASE -> syncNeteaseLike(item.id, like, session)
                MusicPlatform.QQ_MUSIC -> syncQqLike(item.id, like, session)
                MusicPlatform.KUGOU -> syncKugouLike(item, like, token)
                MusicPlatform.SODA -> syncLibresodaLike(item.id, like, session)
                MusicPlatform.APPLE_MUSIC -> syncAppleMusicLike(item.id, like, session)
            }
        }.getOrDefault(false)

        if (synced) {
            PlatformLikeSyncResult(
                status = PlatformLikeSyncStatus.SYNCED,
                message = if (like) {
                    "已收藏「${item.title}」到${item.platform.displayName}「我喜欢的音乐」"
                } else {
                    "已从${item.platform.displayName}「我喜欢的音乐」移除「${item.title}」"
                },
            )
        } else {
            PlatformLikeSyncResult(
                status = PlatformLikeSyncStatus.FAILED,
                message = if (like) {
                    "已保存在本地「我喜欢的音乐」，${item.platform.displayName}远端同步未生效"
                } else {
                    "已从本地取消收藏，${item.platform.displayName}远端移除未生效"
                },
            )
        }
    }

    private fun syncNeteaseLike(
        songId: String,
        like: Boolean,
        session: PlatformAccountSession,
    ): Boolean {
        val cookie = session.authCookieOrToken
        val csrf = extractCookieValue(cookie, "__csrf").orEmpty()
        val csrfQuery = if (csrf.isNotBlank()) "&csrf_token=$csrf" else ""

        val likeReq = Request.Builder()
            .url("https://music.163.com/api/song/like?trackId=$songId&like=$like$csrfQuery")
            .post("".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .header("Cookie", cookie)
            .header("Origin", "https://music.163.com")
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val (likeCode, likeJson) = executeJsonWithStatus(likeReq)
        if (likeCode in 200..299 && likeJson?.optInt("code", -1) == 200) {
            return true
        }

        val uid = session.accountUid.ifBlank {
            extractCookieValue(cookie, "MUSIC_U")?.takeIf { it.isNotBlank() }?.let {
                val accReq = Request.Builder()
                    .url("https://music.163.com/api/w/nuser/account/get")
                    .header("Cookie", cookie)
                    .header("Referer", "https://music.163.com/")
                    .header("User-Agent", DESKTOP_UA)
                    .build()
                executeJson(accReq)?.optJSONObject("profile")?.optLong("userId", 0L)
                    ?.takeIf { id -> id > 0L }?.toString().orEmpty()
            }.orEmpty()
        }
        if (uid.isNotBlank()) {
            val plReq = Request.Builder()
                .url("https://music.163.com/api/user/playlist?uid=$uid&limit=10&offset=0")
                .header("Cookie", cookie)
                .header("Referer", "https://music.163.com/")
                .header("User-Agent", DESKTOP_UA)
                .build()
            val playlists = executeJson(plReq)?.optJSONArray("playlist")
            var likedPid: String? = null
            if (playlists != null && playlists.length() > 0) {
                for (i in 0 until playlists.length()) {
                    val obj = playlists.optJSONObject(i) ?: continue
                    val spType = obj.optInt("specialType", 0)
                    val name = obj.optString("name")
                    if (spType == 5 || name.contains("喜欢的音乐")) {
                        likedPid = obj.optLong("id", 0L).takeIf { it > 0L }?.toString()
                        if (likedPid != null) break
                    }
                }
                if (likedPid == null) {
                    likedPid = playlists.optJSONObject(0)?.optLong("id", 0L)?.takeIf { it > 0L }?.toString()
                }
            }
            if (!likedPid.isNullOrBlank()) {
                val op = if (like) "add" else "del"
                val tracksForm = FormBody.Builder()
                    .add("op", op)
                    .add("pid", likedPid)
                    .add("tracks", songId)
                    .build()
                val tracksReq = Request.Builder()
                    .url("https://music.163.com/api/playlist/tracks?op=$op&pid=$likedPid&tracks=$songId$csrfQuery")
                    .post(tracksForm)
                    .header("Cookie", cookie)
                    .header("Origin", "https://music.163.com")
                    .header("Referer", "https://music.163.com/")
                    .header("User-Agent", DESKTOP_UA)
                    .build()
                val (tCode, tJson) = executeJsonWithStatus(tracksReq)
                if (tCode in 200..299 && (tJson?.optInt("code", -1) == 200 || tJson?.optInt("code", -1) == 502)) {
                    return true
                }
            }
        }
        return false
    }

    private fun resolveQqLikedDirId(uin: String, cookie: String, gtk: Int): Int {
        if (uin.isBlank() || uin == "0") return 201
        val req = Request.Builder()
            .url("https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostuin=$uin&size=20&format=json&g_tk=$gtk")
            .header("Cookie", cookie)
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val dissList = executeJson(req)?.optJSONObject("data")?.optJSONArray("disslist") ?: return 201
        for (i in 0 until dissList.length()) {
            val obj = dissList.optJSONObject(i) ?: continue
            val dirId = obj.optInt("dirid", 0)
            val name = obj.optString("diss_name")
            if (dirId == 201 || name == "我喜欢" || name.contains("我喜欢")) {
                if (dirId > 0) return dirId
            }
        }
        return 201
    }

    private fun syncQqLike(
        songMid: String,
        like: Boolean,
        session: PlatformAccountSession,
    ): Boolean {
        val cookie = session.authCookieOrToken
        val uin = extractQqUin(cookie, session.accountUid).ifBlank { "0" }
        val qmKey = extractQqKey(cookie)
        val gtk = computeQqGtk(cookie)
        val dirId = resolveQqLikedDirId(uin, cookie, gtk)
        val loginType = if (
            extractCookieValue(cookie, "wxuin") != null ||
            extractCookieValue(cookie, "wxopenid") != null
        ) {
            1
        } else {
            2
        }

        val method = if (like) "AddSongToDiss" else "DelSongFromDiss"
        val musicuBody = JSONObject().apply {
            put(
                "req_0",
                JSONObject().apply {
                    put("module", "music.musicasset.PlaylistBaseWrite")
                    put("method", method)
                    put(
                        "param",
                        JSONObject().apply {
                            put("dirId", dirId)
                            put(
                                "v_songInfo",
                                JSONArray().apply {
                                    put(
                                        JSONObject().apply {
                                            put("songMid", songMid)
                                            put("songType", 0)
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            )
            put(
                "comm",
                JSONObject().apply {
                    put("uin", uin)
                    put("g_tk", gtk)
                    if (qmKey.isNotBlank()) put("authst", qmKey)
                    put("tmeLoginType", loginType)
                    put("format", "json")
                    put("ct", 24)
                    put("cv", 0)
                },
            )
        }.toString()
        val musicuReq = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg?_=${System.currentTimeMillis()}&g_tk=$gtk")
            .post(musicuBody.toRequestBody("application/json".toMediaType()))
            .header("Cookie", cookie)
            .header("Origin", "https://y.qq.com")
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val (mCode, mJson) = executeJsonWithStatus(musicuReq)
        val req0Code = mJson?.optJSONObject("req_0")?.optInt("code", -1) ?: -1
        if (mCode in 200..299 && req0Code == 0) {
            return true
        }

        if (like) {
            val form = FormBody.Builder()
                .add("loginUin", uin)
                .add("hostUin", "0")
                .add("format", "json")
                .add("inCharset", "utf8")
                .add("outCharset", "utf-8")
                .add("notice", "0")
                .add("platform", "yqq.post")
                .add("needNewCode", "0")
                .add("uin", uin)
                .add("midlist", songMid)
                .add("typelist", "13")
                .add("dirid", dirId.toString())
                .add("formsender", "4")
                .add("source", "153")
                .add("r2", "0")
                .add("r3", "1")
                .add("utf8", "1")
                .add("g_tk", gtk.toString())
                .build()
            val addReq = Request.Builder()
                .url("https://c.y.qq.com/splcloud/fcgi-bin/fcg_music_add2songdir.fcg?g_tk=$gtk")
                .post(form)
                .header("Cookie", cookie)
                .header("Origin", "https://y.qq.com")
                .header("Referer", "https://y.qq.com/")
                .header("User-Agent", DESKTOP_UA)
                .build()
            val (aCode, aJson) = executeJsonWithStatus(addReq)
            val code = aJson?.optInt("code", -1) ?: -1
            return aCode in 200..299 && (code == 0 || code == 2)
        } else {
            val form = FormBody.Builder()
                .add("loginUin", uin)
                .add("hostUin", "0")
                .add("format", "json")
                .add("inCharset", "utf8")
                .add("outCharset", "utf-8")
                .add("notice", "0")
                .add("platform", "yqq.post")
                .add("needNewCode", "0")
                .add("uin", uin)
                .add("dirid", dirId.toString())
                .add("ids", songMid)
                .add("types", "13")
                .add("formsender", "4")
                .add("source", "153")
                .add("g_tk", gtk.toString())
                .build()
            val delReq = Request.Builder()
                .url("https://c.y.qq.com/qzone/fcg-bin/fcg_music_delbatchsong.fcg?g_tk=$gtk")
                .post(form)
                .header("Cookie", cookie)
                .header("Origin", "https://y.qq.com")
                .header("Referer", "https://y.qq.com/")
                .header("User-Agent", DESKTOP_UA)
                .build()
            val (dCode, dJson) = executeJsonWithStatus(delReq)
            return dCode in 200..299 && dJson?.optInt("code", -1) == 0
        }
    }

    private fun syncKugouLike(
        item: OnlineTrackItem,
        like: Boolean,
        cookie: String,
    ): Boolean {
        val action = if (like) "add" else "del"
        val jsonBody = JSONObject().apply {
            put("hash", item.id)
            put("name", "${item.artist} - ${item.title}")
        }.toString()
        val gwReq = Request.Builder()
            .url("https://gateway.kugou.com/v1/favorite/$action")
            .post(jsonBody.toRequestBody("application/json".toMediaType()))
            .header("Cookie", cookie)
            .header("Referer", "https://www.kugou.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val (gCode, gJson) = executeJsonWithStatus(gwReq)
        if (gCode in 200..299 && gJson != null && gJson.optInt("status", 0) == 1) {
            return true
        }
        val legacyForm = FormBody.Builder()
            .add("hash", item.id)
            .add("name", "${item.artist} - ${item.title}")
            .build()
        val legacyReq = Request.Builder()
            .url("https://wwwapi.kugou.com/yy/index.php?r=favorite/$action")
            .post(legacyForm)
            .header("Cookie", cookie)
            .header("Referer", "https://www.kugou.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val (lCode, lJson) = executeJsonWithStatus(legacyReq)
        return lCode in 200..299 && lJson != null && (lJson.optInt("status", 0) == 1 || lJson.optInt("err_code", -1) == 0)
    }

    private fun syncLibresodaLike(
        trackId: String,
        like: Boolean,
        session: PlatformAccountSession,
    ): Boolean {
        val base = session.refreshToken.trimEnd('/')
        if (!base.startsWith("http")) return false
        val cookie = session.authCookieOrToken
        val payload = JSONObject().apply {
            put("id", trackId)
            put("track_id", trackId)
            put("like", like)
        }.toString()
        val endpoints = listOf(
            "$base/api/track/like",
            "$base/luna/pc/track/like",
            "$base/api/favorite",
        )
        for (ep in endpoints) {
            val req = Request.Builder()
                .url(ep)
                .post(payload.toRequestBody("application/json".toMediaType()))
                .header("Cookie", cookie)
                .header("Authorization", "Bearer $cookie")
                .header("User-Agent", DESKTOP_UA)
                .build()
            val (code, json) = executeJsonWithStatus(req)
            if (code in 200..299 && (json == null || json.optInt("code", 0) == 0 || json.optBoolean("ok", false))) {
                return true
            }
        }
        return false
    }

    private fun syncAppleMusicLike(
        songId: String,
        like: Boolean,
        session: PlatformAccountSession,
    ): Boolean {
        var devTok = effectiveAppleDeveloperToken(session)
        if (devTok.isBlank()) {
            devTok = fetchAppleWebDeveloperToken(forceRefresh = true)
        }
        if (devTok.isBlank() || session.authCookieOrToken.isBlank()) return false
        val userToken = session.authCookieOrToken
        var ok = false
        if (like) {
            val addReq = Request.Builder()
                .url("https://api.music.apple.com/v1/me/library?ids[songs]=$songId")
                .post("".toRequestBody("application/json".toMediaType()))
                .header("Authorization", "Bearer $devTok")
                .header("Music-User-Token", userToken)
                .header("Origin", "https://music.apple.com")
                .build()
            val addCode = runCatching { httpClient.newCall(addReq).execute().use { it.code } }.getOrDefault(-1)
            if (addCode in 200..299) ok = true

            val ratingBody = """{"type":"rating","attributes":{"value":1}}"""
            val rateReq = Request.Builder()
                .url("https://api.music.apple.com/v1/me/ratings/songs/$songId")
                .put(ratingBody.toRequestBody("application/json".toMediaType()))
                .header("Authorization", "Bearer $devTok")
                .header("Music-User-Token", userToken)
                .header("Origin", "https://music.apple.com")
                .build()
            val rateCode = runCatching { httpClient.newCall(rateReq).execute().use { it.code } }.getOrDefault(-1)
            if (rateCode in 200..299) ok = true
        } else {
            val delRateReq = Request.Builder()
                .url("https://api.music.apple.com/v1/me/ratings/songs/$songId")
                .delete()
                .header("Authorization", "Bearer $devTok")
                .header("Music-User-Token", userToken)
                .header("Origin", "https://music.apple.com")
                .build()
            val delCode = runCatching { httpClient.newCall(delRateReq).execute().use { it.code } }.getOrDefault(-1)
            if (delCode in 200..299) ok = true
        }
        return ok
    }

    /**
     * Syncs both the platform's custom playlists into [UserPlaylistStore] and the platform's
     * liked/favorite tracks into [PlatformFavoriteDao] (which backs the in-app "我喜欢的音乐" playlist).
     */
    suspend fun syncPlatformFavorites(platform: MusicPlatform): Result<Int> =
        syncPlatformFavoritesAndLikes(platform).map { it.first }

    suspend fun syncPlatformFavoritesAndLikes(platform: MusicPlatform): Result<Pair<Int, Int>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val session = accountStore.getSession(platform)
                require(session.isLoggedIn) { "请先登录 ${platform.displayName}" }

                runCatching { refreshPlatformVipStatus(platform) }
                val refreshedSession = accountStore.getSession(platform)
                val playlists = fetchPlatformCustomPlaylistsOnly(platform, refreshedSession)
                userPlaylistStore.replacePlatformPlaylists(platform, playlists)
                accountStore.updateSyncedCount(platform, playlists.size)

                val likedTracks = runCatching {
                    fetchPlatformLikedTracks(platform, refreshedSession, playlists)
                }.getOrDefault(emptyList())
                val mergedCount = upsertSyncedLikedTracks(likedTracks)
                playlists.size to mergedCount
            }
        }

    internal suspend fun upsertSyncedLikedTracks(items: List<OnlineTrackItem>): Int {
        if (items.isEmpty()) return 0
        val now = System.currentTimeMillis()
        val entities = buildLikedFavoriteEntities(items, now)
        if (entities.isEmpty()) return 0
        platformFavoriteDao.upsertAll(entities)
        return entities.size
    }

    private suspend fun fetchPlatformLikedTracks(
        platform: MusicPlatform,
        session: PlatformAccountSession,
        cachedPlaylists: List<PlatformQuickPlaylist>,
    ): List<OnlineTrackItem> = when (platform) {
        MusicPlatform.NETEASE -> fetchNeteaseLikedTracks(session, cachedPlaylists)
        MusicPlatform.QQ_MUSIC -> fetchQqLikedTracks(session, cachedPlaylists)
        MusicPlatform.APPLE_MUSIC -> {
            val devTok = effectiveAppleDeveloperToken(session)
            fetchAppleLikedTracks(session, devTok, cachedPlaylists)
        }
        MusicPlatform.SODA -> {
            if (session.refreshToken.startsWith("http")) {
                fetchLibresodaLikedTracks(session.refreshToken.trimEnd('/'), session.authCookieOrToken, cachedPlaylists)
            } else {
                emptyList()
            }
        }
        MusicPlatform.KUGOU -> emptyList()
    }

    private fun fetchNeteaseLikedTracks(
        session: PlatformAccountSession,
        cachedPlaylists: List<PlatformQuickPlaylist>,
    ): List<OnlineTrackItem> {
        val cookie = session.authCookieOrToken
        val uid = session.accountUid
        if (cookie.isBlank()) return emptyList()

        // Prefer the user's explicit "喜欢的音乐" playlist from NetEase (ordered newest first)
        val likedPlaylist = cachedPlaylists.firstOrNull {
            it.title.contains("喜欢") || it.title.contains("红心")
        }
        if (likedPlaylist != null) {
            val plTracks = fetchNeteasePlaylist(likedPlaylist.id, 100, cookie)
            if (plTracks.isNotEmpty()) return plTracks
        }

        if (uid.isBlank()) return emptyList()
        val likeListReq = Request.Builder()
            .url("https://music.163.com/api/song/like/get?uid=$uid")
            .header("Cookie", cookie)
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val idsJson = executeJson(likeListReq) ?: return emptyList()
        val idsArr = idsJson.optJSONArray("ids") ?: return emptyList()
        val ids = buildList {
            for (i in 0 until idsArr.length().coerceAtMost(100)) {
                val id = idsArr.optLong(i, 0L)
                if (id > 0L) add(id)
            }
        }
        if (ids.isEmpty()) return emptyList()
        val cParam = URLEncoder.encode(ids.joinToString(",", "[", "]") { "{\"id\":$it}" }, "UTF-8")
        val detailReq = Request.Builder()
            .url("https://music.163.com/api/v3/song/detail?c=$cParam")
            .header("Cookie", cookie)
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val detailJson = executeJson(detailReq) ?: return emptyList()
        val songs = detailJson.optJSONArray("songs") ?: return emptyList()
        return parseNeteaseTracksArray(songs, 100)
    }

    private fun fetchQqLikedTracks(
        session: PlatformAccountSession,
        cachedPlaylists: List<PlatformQuickPlaylist>,
    ): List<OnlineTrackItem> {
        val cookie = session.authCookieOrToken
        if (cookie.isBlank()) return emptyList()
        val likedPlaylist = cachedPlaylists.firstOrNull {
            it.title.contains("喜欢") || it.title.contains("红心") || it.title.equals("Favorites", ignoreCase = true)
        } ?: return emptyList()
        return fetchQqPlaylistTracksById(likedPlaylist.id, cookie)
    }

    private suspend fun fetchAppleLikedTracks(
        session: PlatformAccountSession,
        developerToken: String,
        cachedPlaylists: List<PlatformQuickPlaylist>,
    ): List<OnlineTrackItem> {
        val userToken = session.authCookieOrToken
        if (developerToken.isBlank() || userToken.isBlank()) return emptyList()

        val favPlaylist = cachedPlaylists.firstOrNull {
            it.title.contains("喜欢") ||
                it.title.contains("favorite", ignoreCase = true) ||
                it.title.contains("favourite", ignoreCase = true)
        }
        if (favPlaylist != null) {
            val fromPl = fetchApplePlaylistTracks(favPlaylist.id, userToken, developerToken)
            if (fromPl.isNotEmpty()) return fromPl
        }

        val req = Request.Builder()
            .url("https://api.music.apple.com/v1/me/library/songs?limit=100")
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
            val title = attr.optString("name").ifBlank { continue }
            val artUrl = attr.optJSONObject("artwork")?.optString("url")
                ?.replace("{w}", "600")?.replace("{h}", "600")
            val catalogId = attr.optJSONObject("playParams")?.optString("catalogId")?.takeIf { it.isNotBlank() } ?: id
            out.add(
                OnlineTrackItem(
                    id = catalogId,
                    platform = MusicPlatform.APPLE_MUSIC,
                    title = title,
                    artist = attr.optString("artistName").ifBlank { "未知艺术家" },
                    album = attr.optString("albumName").ifBlank { "Apple Music" },
                    coverUrl = artUrl,
                    durationMs = attr.optLong("durationInMillis", 180_000L),
                    streamUrl = "",
                    platformUri = "platform://apple/$catalogId",
                    tagLabel = "Apple Music",
                ),
            )
        }
        return out
    }

    private fun fetchLibresodaLikedTracks(
        baseUrl: String,
        cookie: String,
        cachedPlaylists: List<PlatformQuickPlaylist>,
    ): List<OnlineTrackItem> {
        val likedPlaylist = cachedPlaylists.firstOrNull {
            it.title.contains("喜欢") || it.title.contains("红心") || it.title.contains("favorite", ignoreCase = true)
        }
        if (likedPlaylist != null) {
            val tracks = fetchLibresodaPlaylistTracks(baseUrl, likedPlaylist.id, cookie)
            if (tracks.isNotEmpty()) return tracks
        }
        val endpoints = listOf(
            "$baseUrl/api/user/liked",
            "$baseUrl/api/user/favorites",
            "$baseUrl/user/liked",
        )
        for (ep in endpoints) {
            val json = executeJson(
                Request.Builder()
                    .url(ep)
                    .header("Cookie", cookie)
                    .header("Authorization", "Bearer $cookie")
                    .header("User-Agent", DESKTOP_UA)
                    .build(),
            ) ?: continue
            val arr = json.optJSONArray("tracks")
                ?: json.optJSONObject("data")?.optJSONArray("tracks")
                ?: continue
            val out = mutableListOf<OnlineTrackItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { continue }
                val title = obj.optString("title").ifBlank { obj.optString("name") }.ifBlank { continue }
                out.add(
                    OnlineTrackItem(
                        id = id,
                        platform = MusicPlatform.SODA,
                        title = title,
                        artist = obj.optString("artist").ifBlank { "汽水音乐" },
                        album = obj.optString("album").ifBlank { "汽水音乐" },
                        coverUrl = obj.optString("cover").ifBlank { obj.optString("pic") }.ifBlank { null },
                        durationMs = obj.optLong("duration_ms", obj.optLong("duration", 180L) * 1000L),
                        streamUrl = "",
                        platformUri = "platform://soda/$id",
                        tagLabel = "汽水音乐",
                    ),
                )
            }
            if (out.isNotEmpty()) return out
        }
        return emptyList()
    }

    suspend fun fetchHomeFeed(
        preferredPlatform: MusicPlatform? = null,
        refreshSeed: Int = 0,
        enabledPlatforms: Set<MusicPlatform> = MusicPlatform.DEFAULT_ENABLED_PLATFORMS,
    ): HomeFeedUiState =
        withContext(Dispatchers.IO) {
            val activeEnabled = enabledPlatforms.ifEmpty { MusicPlatform.DEFAULT_ENABLED_PLATFORMS }
            val effectivePreferred = preferredPlatform?.takeIf { it in activeEnabled }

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

                val neteaseEnabled = MusicPlatform.NETEASE in activeEnabled
                val appleEnabled = MusicPlatform.APPLE_MUSIC in activeEnabled
                val qqEnabled = MusicPlatform.QQ_MUSIC in activeEnabled
                val kugouEnabled = MusicPlatform.KUGOU in activeEnabled
                val sodaEnabled = MusicPlatform.SODA in activeEnabled

                val neteaseHotDef = if (neteaseEnabled) {
                    async { runCatching { fetchNeteasePlaylist(neteasePools[poolIdx], 24) }.getOrDefault(emptyList()) }
                } else null
                val neteaseSurgeDef = if (neteaseEnabled) {
                    async { runCatching { fetchNeteasePlaylist(neteasePools[poolIdx2], 20) }.getOrDefault(emptyList()) }
                } else null
                val neteaseRadarDef = if (neteaseEnabled) {
                    async {
                        val catChart = runCatching { fetchNeteaseCategoryPlaylist(catName, offset = catOffset) }.getOrNull()
                        if (catChart != null) {
                            runCatching { fetchNeteasePlaylist(catChart.playlistId, 20) }.getOrDefault(emptyList())
                        } else {
                            runCatching { fetchNeteasePlaylist(neteasePools[poolIdx3], 20) }.getOrDefault(emptyList())
                        }
                    }
                } else null
                val appleDef = if (appleEnabled) {
                    async { runCatching { fetchAppleMusicTopChart(20) }.getOrDefault(emptyList()) }
                } else null
                val qqDef = if (qqEnabled) {
                    async { runCatching { fetchQqHotChart(20, topId = if (refreshSeed % 2 == 0) 26 else 27) }.getOrDefault(emptyList()) }
                } else null
                val kugouDef = if (kugouEnabled) {
                    async { runCatching { fetchKugouChart(18, page = (refreshSeed % 3) + 1) }.getOrDefault(emptyList()) }
                } else null
                val sodaDef = if (sodaEnabled) {
                    async { runCatching { fetchSodaChart(18, seed = refreshSeed) }.getOrDefault(emptyList()) }
                } else null

                val rng = Random(refreshSeed * 7919L + System.currentTimeMillis() / 10_000L)
                val neteaseHot = (neteaseHotDef?.await() ?: emptyList()).let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val neteaseSurge = (neteaseSurgeDef?.await() ?: emptyList()).let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val neteaseRadar = (neteaseRadarDef?.await() ?: emptyList()).let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val appleTracks = (appleDef?.await() ?: emptyList()).let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val qqTracks = (qqDef?.await() ?: emptyList()).let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val kugouTracks = (kugouDef?.await() ?: emptyList()).let { if (refreshSeed > 0) it.shuffled(rng) else it }
                val sodaTracks = (sodaDef?.await() ?: emptyList()).let { if (refreshSeed > 0) it.shuffled(rng) else it }

                val dailyTracks = when (effectivePreferred) {
                    MusicPlatform.NETEASE -> neteaseHot
                    MusicPlatform.APPLE_MUSIC -> appleTracks
                    MusicPlatform.QQ_MUSIC -> qqTracks
                    MusicPlatform.KUGOU -> kugouTracks
                    MusicPlatform.SODA -> sodaTracks
                    null -> neteaseHot.ifEmpty { appleTracks }.ifEmpty { qqTracks }.ifEmpty { kugouTracks }.ifEmpty { sodaTracks }
                }

                val radarPlaylists = buildList {
                    if (neteaseEnabled && (neteaseRadar.isNotEmpty() || neteaseHot.isNotEmpty())) {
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
                    if (neteaseEnabled && neteaseSurge.isNotEmpty()) {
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
                    if (appleEnabled && appleTracks.isNotEmpty()) {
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
                    if (qqEnabled && qqTracks.isNotEmpty()) {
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
                    if (kugouEnabled && kugouTracks.isNotEmpty()) {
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
                    if (sodaEnabled && sodaTracks.isNotEmpty()) {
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
                    if (effectivePreferred != null) {
                        addAll(
                            when (effectivePreferred) {
                                MusicPlatform.NETEASE -> neteaseHot + neteaseSurge
                                MusicPlatform.APPLE_MUSIC -> appleTracks
                                MusicPlatform.QQ_MUSIC -> qqTracks
                                MusicPlatform.KUGOU -> kugouTracks
                                MusicPlatform.SODA -> sodaTracks
                            },
                        )
                    } else {
                        val pools = listOf(neteaseHot, appleTracks, qqTracks, kugouTracks, sodaTracks)
                            .filter { it.isNotEmpty() }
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
                        "网络连接较慢，可切换音源或点击刷新重试。"
                    } else {
                        null
                    },
                    radarPlaylists = radarPlaylists,
                    recommendedTracks = recommended,
                    dailyTracks = dailyTracks,
                    activeFeedPlatform = effectivePreferred,
                    lastUpdatedMs = System.currentTimeMillis(),
                )
            }
        }

    suspend fun search(
        query: String,
        platform: MusicPlatform? = null,
        enabledPlatforms: Set<MusicPlatform> = MusicPlatform.DEFAULT_ENABLED_PLATFORMS,
    ): List<OnlineTrackItem> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val activeEnabled = enabledPlatforms.ifEmpty { MusicPlatform.DEFAULT_ENABLED_PLATFORMS }

        if (platform != null) {
            if (platform !in activeEnabled) return@withContext emptyList()
            return@withContext when (platform) {
                MusicPlatform.NETEASE -> runCatching { searchNetease(trimmed) }.getOrDefault(emptyList())
                MusicPlatform.APPLE_MUSIC -> runCatching { searchAppleMusic(trimmed) }.getOrDefault(emptyList())
                MusicPlatform.QQ_MUSIC -> runCatching { searchQqMusic(trimmed) }.getOrDefault(emptyList())
                MusicPlatform.KUGOU -> runCatching { searchKugou(trimmed) }.getOrDefault(emptyList())
                MusicPlatform.SODA -> runCatching { searchSoda(trimmed) }.getOrDefault(emptyList())
            }
        }

        supervisorScope {
            val tasks = activeEnabled.map { enabledPlatform ->
                async {
                    when (enabledPlatform) {
                        MusicPlatform.NETEASE -> runCatching { searchNetease(trimmed) }.getOrDefault(emptyList())
                        MusicPlatform.APPLE_MUSIC -> runCatching { searchAppleMusic(trimmed) }.getOrDefault(emptyList())
                        MusicPlatform.QQ_MUSIC -> runCatching { searchQqMusic(trimmed) }.getOrDefault(emptyList())
                        MusicPlatform.KUGOU -> runCatching { searchKugou(trimmed) }.getOrDefault(emptyList())
                        MusicPlatform.SODA -> runCatching { searchSoda(trimmed) }.getOrDefault(emptyList())
                    }
                }
            }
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
     * Used directly by track downloader and fallback playback.
     */
    suspend fun resolvePlayableStream(
        track: DsfTrackEntity,
        qualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.AUTO,
    ): ResolvedStreamInfo =
        withContext(Dispatchers.IO) {
            val direct = resolveDirectPlatformStream(track, qualityPreference)
            if (direct != null && !direct.isTrialPreview) {
                return@withContext direct
            }
            val fallback = resolveLegacyFreeFallback(track, qualityPreference)
            if (fallback != null) {
                return@withContext fallback
            }
            if (direct != null) {
                return@withContext direct
            }
            throw IllegalStateException("该曲目受平台版权限制或暂未开放免费试听源")
        }

    /**
     * Playback resolver that detects unplayable/no-copyright or trial-only tracks and
     * automatically searches across all logged-in VIP platforms for playable full versions.
     */
    suspend fun resolveForPlaybackWithVipFallback(
        track: DsfTrackEntity,
        qualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.AUTO,
    ): PlaybackResolutionOutcome = withContext(Dispatchers.IO) {
        val sourcePlatform = track.platformSource?.let { name ->
            runCatching { MusicPlatform.valueOf(name) }.getOrNull()
        }
        val direct = resolveDirectPlatformStream(track, qualityPreference)
        if (direct != null && !direct.isTrialPreview) {
            return@withContext PlaybackResolutionOutcome.Playable(direct)
        }

        val vipCandidates = searchPlayableVipAlternatives(
            track = track,
            qualityPreference = qualityPreference,
            excludePlatform = sourcePlatform,
        )
        if (vipCandidates.isNotEmpty()) {
            val sourceName = sourcePlatform?.displayName ?: "当前平台"
            val reasonText = if (direct?.isTrialPreview == true) {
                direct.trialReason ?: "$sourceName 仅支持无会员试听片段"
            } else {
                "$sourceName 该曲目无版权或暂无法播放"
            }
            return@withContext PlaybackResolutionOutcome.NeedsVipSwitch(
                reasonText = reasonText,
                candidates = vipCandidates,
                fallbackTrialStream = direct,
            )
        }

        if (direct != null) {
            return@withContext PlaybackResolutionOutcome.Playable(direct)
        }

        val freeFallback = resolveLegacyFreeFallback(track, qualityPreference)
        if (freeFallback != null) {
            return@withContext PlaybackResolutionOutcome.Playable(freeFallback)
        }

        PlaybackResolutionOutcome.Failed("该曲目受平台版权限制或暂未开放播放源")
    }

    suspend fun searchPlayableVipAlternatives(
        track: DsfTrackEntity,
        qualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.AUTO,
        excludePlatform: MusicPlatform? = track.platformSource?.let { runCatching { MusicPlatform.valueOf(it) }.getOrNull() },
    ): List<VipSwitchCandidate> = withContext(Dispatchers.IO) {
        val vipSessions = MusicPlatform.entries
            .map { accountStore.getSession(it) }
            .filter { it.isLoggedIn && !it.isSessionExpired && it.isVip && it.platform != excludePlatform }

        if (vipSessions.isEmpty()) return@withContext emptyList()

        val cleanTitle = cleanTitleForSearchQuery(track.title)
        val cleanArtist = cleanPrimaryArtistForSearch(track.artist)
        val primaryQuery = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ").ifBlank { track.title }
        val secondaryTitleQuery = cleanTitle.ifBlank { track.title }

        supervisorScope {
            vipSessions.map { session ->
                async {
                    val primaryItems = runCatching {
                        search(primaryQuery, session.platform, MusicPlatform.entries.toSet())
                    }.getOrDefault(emptyList())

                    val topPrimaryScore = primaryItems.maxOfOrNull { scoreTrackMatch(track, it) } ?: 0
                    val mergedItems = if (topPrimaryScore >= 105 || secondaryTitleQuery == primaryQuery) {
                        primaryItems
                    } else {
                        val titleOnlyItems = runCatching {
                            search(secondaryTitleQuery, session.platform, MusicPlatform.entries.toSet())
                        }.getOrDefault(emptyList())
                        (primaryItems + titleOnlyItems).distinctBy { "${it.platform.name}:${it.id}" }
                    }

                    val ranked = mergedItems
                        .map { it to scoreTrackMatch(track, it) }
                        .filter { it.second >= MIN_MATCH_SCORE_THRESHOLD }
                        .sortedWith(
                            compareByDescending<Pair<OnlineTrackItem, Int>> { it.second }
                                .thenBy { candidateDurationDeltaMs(track.durationMs, it.first.durationMs) },
                        )
                        .take(8)

                    for ((candidateItem, score) in ranked) {
                        val resolved = resolveDirectPlatformStream(
                            track = candidateItem.toPlayableTrackEntity(),
                            qualityPreference = qualityPreference,
                            allowDrmWebStream = true,
                        )
                        if (resolved != null && !resolved.isTrialPreview) {
                            return@async VipSwitchCandidate(
                                track = candidateItem,
                                streamInfo = resolved,
                                vipBadgeText = session.formatVipBadgeText()
                                    ?: "已开通${session.platform.shortName}VIP会员",
                                qualityLabel = resolved.qualityLabel,
                                matchScore = score,
                            )
                        }
                    }
                    null
                }
            }.awaitAll().filterNotNull().sortedWith(
                compareByDescending<VipSwitchCandidate> { it.matchScore }
                    .thenBy { candidateDurationDeltaMs(track.durationMs, it.track.durationMs) }
                    .thenByDescending { qualityRank(it.streamInfo) },
            )
        }
    }

    private suspend fun resolveDirectPlatformStream(
        track: DsfTrackEntity,
        qualityPreference: PlaybackQualityPreference,
        allowDrmWebStream: Boolean = false,
    ): ResolvedStreamInfo? {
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
            val sodaResolved = resolveLibresodaStreamInfo(base, trackId, session.authCookieOrToken, qualityPreference)
            if (sodaResolved != null && isUrlPlayableAudio(sodaResolved.url, baseHeaders)) {
                return sodaResolved.copy(
                    headers = baseHeaders,
                    sourcePlatform = MusicPlatform.SODA,
                )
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
                return resolved.copy(
                    headers = neHeaders,
                    sourcePlatform = platform,
                )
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
                expectedDurationMs = track.durationMs,
            )
            if (resolved != null && isUrlPlayableAudio(resolved.url, kgHeaders)) {
                return resolved.copy(
                    headers = kgHeaders,
                    sourcePlatform = MusicPlatform.KUGOU,
                )
            }
        }

        if (platform == MusicPlatform.APPLE_MUSIC &&
            allowDrmWebStream &&
            trackId.isNotBlank() &&
            session?.isLoggedIn == true &&
            !session.isSessionExpired &&
            session.isVip
        ) {
            return ResolvedStreamInfo(
                url = "applemusic-drm://$trackId",
                headers = baseHeaders,
                qualityLabel = "Apple Music · DRM 完整播放 (${session.effectiveStorefront().uppercase()})",
                codecFormat = "ALAC/AAC",
                bitrateBps = 256_000,
                isTrialPreview = false,
                sourcePlatform = MusicPlatform.APPLE_MUSIC,
            )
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
                return resolved.copy(
                    headers = qqHeaders,
                    sourcePlatform = MusicPlatform.QQ_MUSIC,
                )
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
                val isApplePreview = platform == MusicPlatform.APPLE_MUSIC ||
                    rawUrl.contains("apple.com", true) ||
                    rawUrl.contains("mzstatic.com", true)
                val isNeteaseVipOuter = rawUrl.contains("music.163.com/song/media/outer/url", true) &&
                    track.dsdRateLabel.equals("VIP", ignoreCase = true) &&
                    session?.isVip != true
                val (label, codec, br) = when {
                    isApplePreview ->
                        Triple("Apple Music · AAC M4A 试听", "M4A", 256_000)
                    rawUrl.contains("music.163.com/song/media/outer/url", true) ->
                        Triple(
                            if (platform == MusicPlatform.SODA) "汽水音乐 · 标准 MP3 音源" else "网易云音乐 · 标准 MP3 音源",
                            "MP3",
                            128_000,
                        )
                    else -> Triple("${platform?.displayName ?: "在线音频"} · 在线流", "STREAM", 0)
                }
                val isTrial = isApplePreview || isNeteaseVipOuter
                val trialReason = when {
                    isApplePreview -> "Apple Music 仅提供 30 秒试听预览"
                    isNeteaseVipOuter -> "网易云 VIP 曲目未检测到有效黑胶会员"
                    else -> null
                }
                return ResolvedStreamInfo(
                    url = rawUrl,
                    headers = checkHeaders,
                    qualityLabel = label,
                    codecFormat = codec,
                    bitrateBps = br,
                    isTrialPreview = isTrial,
                    trialReason = trialReason,
                    sourcePlatform = platform,
                )
            }
        }
        return null
    }

    private suspend fun resolveLegacyFreeFallback(
        track: DsfTrackEntity,
        qualityPreference: PlaybackQualityPreference,
    ): ResolvedStreamInfo? {
        val platform = track.platformSource?.let { name ->
            runCatching { MusicPlatform.valueOf(name) }.getOrNull()
        }
        val baseHeaders = mutableMapOf("User-Agent" to DESKTOP_UA)
        val cleanTitle = cleanTitleForSearchQuery(track.title)
        val cleanArtist = cleanPrimaryArtistForSearch(track.artist)
        val fallbackQuery = listOf(cleanTitle, cleanArtist).filter { it.isNotBlank() }.joinToString(" ").ifBlank { track.title }

        val kugouSession = accountStore.getSession(MusicPlatform.KUGOU)
        val kugouPrimary = searchKugou(fallbackQuery)
        val kugouPool = if (kugouPrimary.maxOfOrNull { scoreTrackMatch(track, it) } ?: 0 >= 100 || cleanTitle == fallbackQuery) {
            kugouPrimary
        } else {
            (kugouPrimary + searchKugou(cleanTitle)).distinctBy { "${it.platform.name}:${it.id}" }
        }
        val kugouRanked = kugouPool
            .map { it to scoreTrackMatch(track, it) }
            .filter { it.second >= MIN_MATCH_SCORE_THRESHOLD }
            .sortedWith(
                compareByDescending<Pair<OnlineTrackItem, Int>> { it.second }
                    .thenBy { candidateDurationDeltaMs(track.durationMs, it.first.durationMs) },
            )
            .take(5)
        for ((kugouCandidate, _) in kugouRanked) {
            val kgResolved = resolveKugouStreamInfo(
                hash = kugouCandidate.id,
                extraId = kugouCandidate.extraId,
                cookie = kugouSession.takeIf { it.isLoggedIn }?.authCookieOrToken,
                qualityPreference = qualityPreference,
                expectedDurationMs = kugouCandidate.durationMs,
            )
            val kgHeaders = baseHeaders.toMutableMap().apply {
                put("Referer", "https://www.kugou.com/")
                if (kugouSession.isLoggedIn && kugouSession.authCookieOrToken.isNotBlank()) {
                    put("Cookie", kugouSession.authCookieOrToken)
                }
            }
            if (kgResolved != null && isUrlPlayableAudio(kgResolved.url, kgHeaders)) {
                return kgResolved.copy(
                    headers = kgHeaders,
                    qualityLabel = "${platform?.displayName ?: "酷狗"} · 跨源匹配 (${kgResolved.codecFormat})",
                    sourcePlatform = MusicPlatform.KUGOU,
                )
            }
        }

        val appleRanked = searchAppleMusic(fallbackQuery)
            .filter { it.streamUrl.startsWith("http") }
            .map { it to scoreTrackMatch(track, it) }
            .filter { it.second >= MIN_MATCH_SCORE_THRESHOLD }
            .sortedWith(
                compareByDescending<Pair<OnlineTrackItem, Int>> { it.second }
                    .thenBy { candidateDurationDeltaMs(track.durationMs, it.first.durationMs) },
            )
            .take(3)
        for ((applePreview, _) in appleRanked) {
            if (isUrlPlayableAudio(applePreview.streamUrl, baseHeaders)) {
                return ResolvedStreamInfo(
                    url = applePreview.streamUrl,
                    headers = baseHeaders,
                    qualityLabel = "${platform?.displayName ?: "Apple Music"} · AAC M4A 试听匹配",
                    codecFormat = "M4A",
                    bitrateBps = 256_000,
                    isTrialPreview = true,
                    trialReason = "Apple Music 30 秒试听预览",
                    sourcePlatform = MusicPlatform.APPLE_MUSIC,
                )
            }
        }
        return null
    }

    private fun qualityRank(info: ResolvedStreamInfo): Int {
        val codec = info.codecFormat.uppercase()
        return when {
            codec == "FLAC" || codec == "APE" || codec == "ALAC" -> 3_000_000 + info.bitrateBps
            info.bitrateBps >= 300_000 -> 2_000_000 + info.bitrateBps
            else -> 1_000_000 + info.bitrateBps
        }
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

    suspend fun fetchSearchDiscoverBoards(
        enabledPlatforms: Set<MusicPlatform> = MusicPlatform.DEFAULT_ENABLED_PLATFORMS,
    ): SearchDiscoverState = withContext(Dispatchers.IO) {
        val activeEnabled = enabledPlatforms.ifEmpty { MusicPlatform.DEFAULT_ENABLED_PLATFORMS }
        val neteaseEnabled = MusicPlatform.NETEASE in activeEnabled
        val qqEnabled = MusicPlatform.QQ_MUSIC in activeEnabled
        val kugouEnabled = MusicPlatform.KUGOU in activeEnabled
        val appleEnabled = MusicPlatform.APPLE_MUSIC in activeEnabled
        val sodaEnabled = MusicPlatform.SODA in activeEnabled

        supervisorScope {
            val toplistDef = if (neteaseEnabled) {
                async { runCatching { fetchNeteaseOfficialToplist() }.getOrDefault(emptyList()) }
            } else null
            val topHitDef = if (neteaseEnabled) {
                async { runCatching { searchNeteasePlaylist("TopHit", "TopHit") }.getOrDefault(emptyList()) }
            } else null
            val languageCats = listOf("日语", "英语", "流行", "华语", "粤语", "韩语", "电子", "ACG", "民谣", "说唱")
            val langDefs = if (neteaseEnabled) {
                languageCats.map { cat ->
                    cat to async { runCatching { fetchNeteaseCategoryPlaylist(cat) }.getOrNull() }
                }
            } else emptyList()

            // 同步抓取已启用音乐平台的真实榜单（抓取到什么显示什么，空榜单自动过滤）
            val qqMetasDef = if (qqEnabled) {
                async { runCatching { fetchQqToplistDirectory().take(10) }.getOrDefault(emptyList()) }
            } else null
            val kugouMetasDef = if (kugouEnabled) {
                async { runCatching { fetchKugouRankDirectory().take(10) }.getOrDefault(emptyList()) }
            } else null
            val appleTopDef = if (appleEnabled) {
                async { runCatching { fetchAppleMusicTopChart(25) }.getOrDefault(emptyList()) }
            } else null
            val sodaHotDef = if (sodaEnabled) {
                async { runCatching { fetchSodaChart(25, seed = 0) }.getOrDefault(emptyList()) }
            } else null

            val qqMetas = qqMetasDef?.await() ?: emptyList()
            val kugouMetas = kugouMetasDef?.await() ?: emptyList()
            val qqChartDefs = qqMetas.map { meta ->
                meta to async {
                    runCatching { fetchQqHotChart(25, topId = meta.topId, period = meta.period) }.getOrDefault(emptyList())
                }
            }
            val kugouChartDefs = kugouMetas.map { meta ->
                meta to async {
                    runCatching { fetchKugouChart(25, page = 1, rankId = meta.rankId) }.getOrDefault(emptyList())
                }
            }

            val officialToplists = toplistDef?.await() ?: emptyList()
            val topHitBoards = topHitDef?.await() ?: emptyList()

            val globalKeywords = listOf(
                "TopHit", "Billboard", "UK", "Oricon", "日本", "美国", "韩国", "法国", "Beatport", "iTunes", "欧美", "全球",
            )
            val prioritizedGlobal = officialToplists.filter { item ->
                globalKeywords.any { kw -> item.title.contains(kw, ignoreCase = true) }
            }
            val mergedGlobal = if (neteaseEnabled) {
                (topHitBoards + prioritizedGlobal + officialToplists)
                    .distinctBy { it.playlistId }
                    .take(12)
            } else {
                emptyList()
            }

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
            val mergedLang = if (neteaseEnabled) {
                (fetchedCats + langBoardsFromToplist)
                    .distinctBy { it.playlistId }
                    .take(12)
            } else {
                emptyList()
            }

            val qqBoards = qqChartDefs.mapNotNull { (meta, def) ->
                val tracks = def.await()
                if (tracks.isEmpty()) {
                    null
                } else {
                    val displayTitle = if (meta.title.startsWith("QQ")) meta.title else "QQ音乐 · ${meta.title}"
                    PlatformQuickPlaylist(
                        id = "discover_qq_${meta.topId}",
                        title = displayTitle,
                        subtitle = meta.subtitle,
                        coverUrl = meta.coverUrl ?: tracks.firstNotNullOfOrNull { it.coverUrl },
                        trackCount = tracks.size,
                        platform = MusicPlatform.QQ_MUSIC,
                        tracks = tracks,
                    )
                }
            }
            val kugouBoards = kugouChartDefs.mapNotNull { (meta, def) ->
                val tracks = def.await()
                if (tracks.isEmpty()) {
                    null
                } else {
                    val displayTitle = if (meta.title.startsWith("酷狗")) meta.title else "酷狗音乐 · ${meta.title}"
                    PlatformQuickPlaylist(
                        id = "discover_kugou_${meta.rankId}",
                        title = displayTitle,
                        subtitle = meta.subtitle,
                        coverUrl = meta.coverUrl ?: tracks.firstNotNullOfOrNull { it.coverUrl },
                        trackCount = tracks.size,
                        platform = MusicPlatform.KUGOU,
                        tracks = tracks,
                    )
                }
            }
            val appleTop = appleTopDef?.await() ?: emptyList()
            val sodaHot = sodaHotDef?.await() ?: emptyList()

            val scrapedPlatformCharts = buildList {
                if (qqEnabled) addAll(qqBoards)
                if (kugouEnabled) addAll(kugouBoards)
                if (appleEnabled && appleTop.isNotEmpty()) {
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
                if (sodaEnabled && sodaHot.isNotEmpty()) {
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
                fetchLibresodaUserPlaylists(session.refreshToken.trimEnd('/'), session.authCookieOrToken)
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
                    val metas = fetchQqToplistDirectory().take(8)
                    val chartBoards = supervisorScope {
                        metas.map { meta ->
                            meta to async {
                                runCatching { fetchQqHotChart(25, topId = meta.topId, period = meta.period) }.getOrDefault(emptyList())
                            }
                        }.mapNotNull { (meta, def) ->
                            val tracks = def.await()
                            if (tracks.isEmpty()) {
                                null
                            } else {
                                PlatformQuickPlaylist(
                                    id = "qq_top_${meta.topId}",
                                    title = if (meta.title.startsWith("QQ")) meta.title else "QQ音乐 · ${meta.title}",
                                    subtitle = meta.subtitle,
                                    coverUrl = meta.coverUrl ?: tracks.firstNotNullOfOrNull { it.coverUrl },
                                    trackCount = tracks.size,
                                    platform = MusicPlatform.QQ_MUSIC,
                                    tracks = tracks,
                                )
                            }
                        }
                    }
                    (userLists + chartBoards).distinctBy { it.id }
                }

                MusicPlatform.KUGOU -> {
                    val metas = fetchKugouRankDirectory().take(8)
                    supervisorScope {
                        metas.map { meta ->
                            meta to async {
                                runCatching { fetchKugouChart(25, page = 1, rankId = meta.rankId) }.getOrDefault(emptyList())
                            }
                        }.mapNotNull { (meta, def) ->
                            val tracks = def.await()
                            if (tracks.isEmpty()) {
                                null
                            } else {
                                PlatformQuickPlaylist(
                                    id = "kugou_rank_${meta.rankId}",
                                    title = if (meta.title.startsWith("酷狗")) meta.title else "酷狗 · ${meta.title}",
                                    subtitle = meta.subtitle,
                                    coverUrl = meta.coverUrl ?: tracks.firstNotNullOfOrNull { it.coverUrl },
                                    trackCount = tracks.size,
                                    platform = MusicPlatform.KUGOU,
                                    tracks = tracks,
                                )
                            }
                        }
                    }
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
                MusicPlatform.KUGOU -> {
                    val rankId = playlist.id
                        .removePrefix("kugou_rank_")
                        .removePrefix("discover_kugou_")
                        .toIntOrNull()
                        ?: 8888
                    fetchKugouChart(50, rankId = rankId)
                }
                MusicPlatform.SODA -> {
                    if (session.isLoggedIn && session.refreshToken.startsWith("http") && playlist.id != "soda_viral") {
                        fetchLibresodaPlaylistTracks(session.refreshToken.trimEnd('/'), playlist.id, session.authCookieOrToken)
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
                    isTrialPreview = isTrial,
                    trialReason = if (isTrial) "${platformPrefix}仅提供无会员试听片段" else null,
                )
                if (!isTrial) return info
                if (fallbackTrialInfo == null) fallbackTrialInfo = info
            }
        }

        if (fallbackTrialInfo != null) {
            return fallbackTrialInfo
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
            val legacyIsTrial = legacyObj?.optJSONObject("freeTrialInfo") != null
            val (qualityLabel, codec) = PlatformStreamQualityParser.parseNetease(
                bitrateBps = br,
                fileType = fileType,
                level = level,
                platformPrefix = platformPrefix,
            )
            return ResolvedStreamInfo(
                url = legacyUrl.replace("http://", "https://"),
                qualityLabel = if (legacyIsTrial) "$qualityLabel (试听)" else qualityLabel,
                codecFormat = codec,
                bitrateBps = br,
                isTrialPreview = legacyIsTrial,
                trialReason = if (legacyIsTrial) "${platformPrefix}仅提供无会员试听片段" else null,
            )
        }
        return null
    }

    // ==================== Apple Music / iTunes ====================

    private suspend fun fetchAppleMusicTopChart(limit: Int): List<OnlineTrackItem> {
        val session = runCatching { accountStore.getSession(MusicPlatform.APPLE_MUSIC) }.getOrNull()
        val sf = session?.takeIf { it.isLoggedIn }?.effectiveStorefront() ?: "cn"
        val rssReq = Request.Builder()
            .url("https://rss.applemarketingtools.com/api/v2/$sf/music/most-played/$limit/songs.json")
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

        val lookupUrl = "https://itunes.apple.com/lookup?id=${ids.take(20).joinToString(",")}&country=$sf"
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
                    platformUri = "platform://apple_music/$id",
                    tagLabel = "Apple",
                ),
            )
        }
        return out
    }

    private suspend fun searchAppleMusic(query: String): List<OnlineTrackItem> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        val encodedPlus = URLEncoder.encode(trimmed, "UTF-8")
        val encodedPct = encodedPlus.replace("+", "%20")

        // 1) 优先尝试 Apple Music Web Catalog Search API (amp-api.music.apple.com)
        val session = runCatching { accountStore.getSession(MusicPlatform.APPLE_MUSIC) }.getOrNull()
        val preferredSf = session?.takeIf { it.isLoggedIn }?.effectiveStorefront() ?: "cn"
        var devTok = effectiveAppleDeveloperToken(session)
        if (devTok.isNotBlank()) {
            val catalogResults = searchAppleWebCatalog(
                encodedQuery = encodedPct,
                devToken = devTok,
                userToken = session?.takeIf { it.isLoggedIn }?.authCookieOrToken,
                preferredStorefront = preferredSf,
                onUnauthorized = {
                    devTok = fetchAppleWebDeveloperToken(
                        forceRefresh = true,
                        preferredStorefront = preferredSf,
                    )
                    devTok
                },
            )
            if (catalogResults.isNotEmpty()) {
                return catalogResults
            }
        }

        // 2) 多区域 iTunes Search API 兜底（优先用户订阅区，再扩展 cn / hk / us / 默认区）
        val itunesRegions = listOf(preferredSf, "cn", "hk", "us").distinct()
        val itunesUrls = itunesRegions.map { sf ->
            "https://itunes.apple.com/search?term=$encodedPlus&media=music&entity=song&limit=25&country=$sf"
        } + listOf("https://itunes.apple.com/search?term=$encodedPlus&media=music&entity=song&limit=25")
        for (url in itunesUrls) {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_UA)
                .header("Accept", "application/json, text/javascript, */*; q=0.01")
                .build()
            val arr = executeJson(req)?.optJSONArray("results") ?: continue
            val parsed = parseItunesArray(arr, MusicPlatform.APPLE_MUSIC, "Apple")
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun searchAppleWebCatalog(
        encodedQuery: String,
        devToken: String,
        userToken: String?,
        preferredStorefront: String = "cn",
        onUnauthorized: () -> String,
    ): List<OnlineTrackItem> {
        var activeToken = devToken
        val storefronts = listOf(
            AppleMusicWebViewConfig.normalizeStorefront(preferredStorefront),
            "cn",
            "hk",
            "us",
        ).distinct()
        for (storefront in storefronts) {
            val url = "https://amp-api.music.apple.com/v1/catalog/$storefront/search" +
                "?term=$encodedQuery&types=songs&limit=25&l=zh-Hans-CN"
            var attempt = 0
            while (attempt < 2 && activeToken.isNotBlank()) {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $activeToken")
                    .header("Origin", "https://music.apple.com")
                    .header("Referer", AppleMusicWebViewConfig.buildStorefrontUrl(storefront))
                    .header("User-Agent", DESKTOP_UA)
                    .header("Accept", "application/json")
                if (!userToken.isNullOrBlank()) {
                    reqBuilder.header("Music-User-Token", userToken)
                }
                val (code, json) = executeJsonWithStatus(reqBuilder.build())
                if ((code == 401 || code == 403) && attempt == 0) {
                    activeToken = onUnauthorized()
                    attempt++
                    continue
                }
                val songsArr = json?.optJSONObject("results")
                    ?.optJSONObject("songs")
                    ?.optJSONArray("data")
                if (songsArr != null && songsArr.length() > 0) {
                    val parsed = parseAppleCatalogSongsArray(songsArr)
                    if (parsed.isNotEmpty()) return parsed
                }
                break
            }
        }
        return emptyList()
    }

    private fun parseAppleCatalogSongsArray(arr: JSONArray): List<OnlineTrackItem> {
        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { continue }
            val attr = item.optJSONObject("attributes") ?: continue
            val title = attr.optString("name").ifBlank { continue }
            val artist = attr.optString("artistName").ifBlank { "未知艺术家" }
            val album = attr.optString("albumName").ifBlank { "Apple Music" }
            val cover = attr.optJSONObject("artwork")?.optString("url")
                ?.replace("{w}", "600")
                ?.replace("{h}", "600")
                ?.ifBlank { null }
            val previewUrl = attr.optJSONArray("previews")
                ?.optJSONObject(0)
                ?.optString("url")
                .orEmpty()
            val durationMs = attr.optLong("durationInMillis", 180_000L).coerceAtLeast(30_000L)
            out.add(
                OnlineTrackItem(
                    id = id,
                    platform = MusicPlatform.APPLE_MUSIC,
                    title = title,
                    artist = artist,
                    album = album,
                    coverUrl = cover,
                    durationMs = durationMs,
                    streamUrl = previewUrl,
                    platformUri = "platform://apple_music/$id",
                    tagLabel = "Apple",
                ),
            )
        }
        return out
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

    private suspend fun fetchApplePlaylistTracks(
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

    private data class QqToplistMeta(
        val topId: Int,
        val title: String,
        val subtitle: String,
        val period: String = "",
        val coverUrl: String? = null,
    )

    private fun fetchQqToplistDirectory(): List<QqToplistMeta> {
        val defaults = listOf(
            QqToplistMeta(26, "热歌榜", "QQ音乐官方实时热歌排行"),
            QqToplistMeta(27, "新歌榜", "QQ音乐每日流行新歌风向"),
            QqToplistMeta(62, "飙升榜", "QQ音乐全站热度飙升单曲"),
            QqToplistMeta(4, "流行指数榜", "QQ音乐实时流行趋势"),
            QqToplistMeta(5, "内地榜", "华语内地精选热度榜"),
            QqToplistMeta(6, "港台榜", "港台流行金曲热播榜"),
            QqToplistMeta(3, "欧美榜", "欧美流行音乐热歌榜"),
            QqToplistMeta(16, "韩国榜", "K-Pop 韩国热门曲目榜"),
            QqToplistMeta(17, "日本榜", "J-Pop 日本流行单曲榜"),
            QqToplistMeta(60, "抖音热歌榜", "全网短视频热曲风向"),
            QqToplistMeta(52, "原创榜", "QQ音乐优质原创作品"),
            QqToplistMeta(28, "网络歌曲榜", "热门流行与网络热曲"),
        )
        val bodyJson = """
            {
              "toplist": {
                "module": "musicToplist.ToplistInfoServer",
                "method": "GetAll",
                "param": {}
              },
              "comm": { "ct": 24, "cv": 0 }
            }
        """.trimIndent()
        val req = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .header("Origin", "https://y.qq.com")
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req)
        val groups = json?.optJSONObject("toplist")?.optJSONObject("data")?.optJSONArray("group")
        val liveList = mutableListOf<QqToplistMeta>()
        if (groups != null) {
            for (g in 0 until groups.length()) {
                val toplistArr = groups.optJSONObject(g)?.optJSONArray("toplist") ?: continue
                for (i in 0 until toplistArr.length()) {
                    val obj = toplistArr.optJSONObject(i) ?: continue
                    val topId = obj.optInt("topId", 0)
                    if (topId <= 0) continue
                    val title = obj.optString("title").ifBlank { continue }
                    val subtitle = obj.optString("updateTips")
                        .ifBlank { obj.optString("intro") }
                        .ifBlank { "QQ音乐官方榜单" }
                    val period = obj.optString("period")
                    val cover = obj.optString("frontPicUrl")
                        .ifBlank { obj.optString("headPicUrl") }
                        .replace("http://", "https://")
                        .ifBlank { null }
                    liveList.add(
                        QqToplistMeta(
                            topId = topId,
                            title = title,
                            subtitle = subtitle,
                            period = period,
                            coverUrl = cover,
                        ),
                    )
                }
            }
        }
        val liveById = liveList.associateBy { it.topId }
        val mergedDefaults = defaults.map { def ->
            val live = liveById[def.topId]
            if (live != null) {
                def.copy(
                    title = live.title.ifBlank { def.title },
                    subtitle = live.subtitle.ifBlank { def.subtitle },
                    period = live.period,
                    coverUrl = live.coverUrl ?: def.coverUrl,
                )
            } else {
                def
            }
        }
        val extraLive = liveList.filter { it.topId !in defaults.map { d -> d.topId } && it.topId != 201 }
        return (mergedDefaults + extraLive).distinctBy { it.topId }
    }

    private fun fetchQqHotChart(limit: Int, topId: Int = 26, period: String = ""): List<OnlineTrackItem> {
        val bodyJson = JSONObject().apply {
            put(
                "detail",
                JSONObject().apply {
                    put("module", "musicToplist.ToplistInfoServer")
                    put("method", "GetDetail")
                    put(
                        "param",
                        JSONObject().apply {
                            put("topId", topId)
                            put("offset", 0)
                            put("num", limit)
                            put("period", period)
                        },
                    )
                },
            )
            put("comm", JSONObject().apply { put("ct", 24); put("cv", 0) })
        }.toString()
        val req = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .header("Origin", "https://y.qq.com")
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val json = executeJson(req)
        val detailData = json?.optJSONObject("detail")?.optJSONObject("data")
        val list = detailData?.optJSONObject("data")?.optJSONArray("song")
            ?: detailData?.optJSONArray("songInfoList")
        if (list != null && list.length() > 0) {
            val parsed = parseQqSongArray(list, limit, defaultAlbum = "QQ音乐榜单")
            if (parsed.isNotEmpty()) return parsed
        }

        // Fallback: c.y.qq.com v8 toplist endpoint
        val fallbackReq = Request.Builder()
            .url("https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg?tpl=3&page=detail&type=top&topid=$topId&song_begin=0&song_num=$limit&format=json&inCharset=utf8&outCharset=utf-8")
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val fallbackJson = executeJson(fallbackReq) ?: return emptyList()
        val songList = fallbackJson.optJSONArray("songlist") ?: return emptyList()
        return parseQqSongArray(songList, limit, defaultAlbum = "QQ音乐榜单")
    }

    private suspend fun searchQqMusic(query: String): List<OnlineTrackItem> {
        val qqSession = runCatching { accountStore.getSession(MusicPlatform.QQ_MUSIC) }.getOrNull()
        val cookie = qqSession?.takeIf { it.isLoggedIn }?.authCookieOrToken.orEmpty()
        val uin = extractCookieValue(cookie, "uin")
            ?.removePrefix("o")
            ?.trimStart('0')
            ?.ifBlank { null }
            ?: "0"

        val bodyJson = JSONObject().apply {
            put(
                "comm",
                JSONObject().apply {
                    put("ct", 19)
                    put("cv", 1859)
                    put("uin", uin)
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
                            put("num_per_page", 30)
                            put("page_num", 1)
                            put("query", query)
                            put("search_type", 0)
                        },
                    )
                },
            )
        }.toString()

        val reqBuilder = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .header("Origin", "https://y.qq.com")
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", DESKTOP_UA)
        if (cookie.isNotBlank()) reqBuilder.header("Cookie", cookie)

        val json = executeJson(reqBuilder.build())
        val reqBody = json?.optJSONObject("req")?.optJSONObject("data")?.optJSONObject("body")
        val desktopList = reqBody?.optJSONObject("song")?.optJSONArray("list")
            ?: reqBody?.optJSONArray("item_song")
        if (desktopList != null && desktopList.length() > 0) {
            val parsed = parseQqSongArray(desktopList, 30, defaultAlbum = "QQ音乐")
            if (parsed.isNotEmpty()) return parsed
        }

        // Fallback #1 & #2: soso client_search_cp (c.y.qq.com / shc.y.qq.com)
        val encoded = URLEncoder.encode(query, "UTF-8")
        val fallbackUrls = listOf(
            "https://c.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&new_json=1&remoteplace=txt.yqq.song&t=0&aggr=1&cr=1&catZhida=1&lossless=0&flag_qc=0&p=1&n=30&w=$encoded&format=json&inCharset=utf8&outCharset=utf-8",
            "https://shc.y.qq.com/soso/fcgi-bin/client_search_cp?ct=24&qqmusic_ver=1298&remoteplace=txt.yqq.song&p=1&n=30&w=$encoded&format=json&inCharset=utf8&outCharset=utf-8",
        )
        for (url in fallbackUrls) {
            val fbBuilder = Request.Builder()
                .url(url)
                .header("Referer", "https://y.qq.com/")
                .header("User-Agent", DESKTOP_UA)
            if (cookie.isNotBlank()) fbBuilder.header("Cookie", cookie)
            val fbJson = executeJson(fbBuilder.build()) ?: continue
            val fbList = fbJson.optJSONObject("data")?.optJSONObject("song")?.optJSONArray("list") ?: continue
            val parsed = parseQqSongArray(fbList, 30, defaultAlbum = "QQ音乐")
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseQqSongArray(
        arr: JSONArray,
        limit: Int,
        defaultAlbum: String = "QQ音乐",
    ): List<OnlineTrackItem> {
        val out = mutableListOf<OnlineTrackItem>()
        for (i in 0 until arr.length().coerceAtMost(limit)) {
            val rawObj = arr.optJSONObject(i) ?: continue
            val obj = rawObj.optJSONObject("data") ?: rawObj
            val mid = obj.optString("mid")
                .ifBlank { obj.optString("songmid") }
                .ifBlank { obj.optString("songMid") }
                .ifBlank { continue }
            val title = obj.optString("name")
                .ifBlank { obj.optString("title") }
                .ifBlank { obj.optString("songname") }
                .ifBlank { continue }
            val artist = obj.optString("singerName").ifBlank { joinArrayNames(obj.optJSONArray("singer")) }
            val albumObj = obj.optJSONObject("album")
            val albumMid = obj.optString("albumMid")
                .ifBlank { obj.optString("albummid") }
                .ifBlank { albumObj?.optString("mid").orEmpty() }
            val album = albumObj?.optString("name").orEmpty()
                .ifBlank { obj.optString("albumname") }
                .ifBlank { defaultAlbum }
            val cover = obj.optString("cover").replace("http://", "https://").ifBlank {
                if (albumMid.isNotBlank()) {
                    "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg"
                } else {
                    ""
                }
            }
            val durationMs = (obj.optLong("interval", 180L).coerceAtLeast(30L)) * 1000L
            out.add(
                OnlineTrackItem(
                    id = mid,
                    platform = MusicPlatform.QQ_MUSIC,
                    title = title,
                    artist = artist,
                    album = album,
                    coverUrl = cover.ifBlank { null },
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
        val uin = extractQqUin(session.authCookieOrToken, session.accountUid)
        if (uin.isBlank() || uin == "0") return emptyList()
        val gtk = computeQqGtk(session.authCookieOrToken)
        val req = Request.Builder()
            .url("https://c.y.qq.com/rsc/fcgi-bin/fcg_user_created_diss?hostuin=$uin&size=20&format=json&g_tk=$gtk")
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
        if (dissId == "qq_hot_26") return fetchQqHotChart(40, topId = 26)
        if (dissId.startsWith("qq_top_") || dissId.startsWith("discover_qq_")) {
            val topId = dissId.substringAfterLast('_').toIntOrNull() ?: 26
            return fetchQqHotChart(40, topId = topId)
        }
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
            val midUrlObj = data.optJSONArray("midurlinfo")?.optJSONObject(0) ?: continue
            val purl = midUrlObj.optString("purl").orEmpty()
            if (purl.isBlank()) continue
            val sip = data.optJSONArray("sip")?.optString(0).orEmpty()
                .ifBlank { "https://ws.stream.qqmusic.qq.com/" }
                .replace("http://", "https://")
            val isTrial = purl.contains("RS02", ignoreCase = true) ||
                purl.contains("try", ignoreCase = true) ||
                midUrlObj.optInt("auth_switch", 0) == 2
            val (qualityLabel, codec, br) = PlatformStreamQualityParser.parseQqPurl(purl)
            return ResolvedStreamInfo(
                url = "$sip$purl",
                qualityLabel = if (isTrial) "$qualityLabel (试听)" else qualityLabel,
                codecFormat = codec,
                bitrateBps = br,
                isTrialPreview = isTrial,
                trialReason = if (isTrial) "QQ音乐仅提供无会员试听片段" else null,
            )
        }
        return null
    }

    // ==================== 酷狗音乐 Kugou ====================

    private data class KugouRankMeta(
        val rankId: Int,
        val title: String,
        val subtitle: String,
        val coverUrl: String? = null,
    )

    private fun fetchKugouRankDirectory(): List<KugouRankMeta> {
        val defaults = listOf(
            KugouRankMeta(8888, "酷狗 TOP500", "酷狗全网实测热度榜"),
            KugouRankMeta(6666, "酷狗飙升榜", "酷狗播放热度飙升单曲"),
            KugouRankMeta(52144, "抖音热歌榜", "抖音热门BGM精选排行"),
            KugouRankMeta(31308, "华语新歌榜", "华语最新热歌风向标"),
            KugouRankMeta(31313, "粤语金曲榜", "精选粤语经典与流行"),
            KugouRankMeta(31310, "欧美金曲榜", "欧美热播流行金曲"),
            KugouRankMeta(31311, "韩国新歌榜", "K-Pop 韩语热门榜单"),
            KugouRankMeta(31312, "日本新歌榜", "J-Pop 与动漫热曲"),
            KugouRankMeta(33160, "DJ热歌榜", "高能电音与派对热歌"),
            KugouRankMeta(23784, "网络红歌榜", "全网高人气传唱金曲"),
        )

        val liveList = mutableListOf<KugouRankMeta>()
        val mobileReq = Request.Builder()
            .url("https://m.kugou.com/rank/list&json=true")
            .header("Referer", "https://m.kugou.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val mobileJson = executeJson(mobileReq)
        val mobileArr = mobileJson?.optJSONObject("rank")?.optJSONArray("list")
        if (mobileArr != null && mobileArr.length() > 0) {
            for (i in 0 until mobileArr.length()) {
                val obj = mobileArr.optJSONObject(i) ?: continue
                val rankId = obj.optInt("rankid", 0)
                if (rankId <= 0) continue
                val name = obj.optString("rankname").ifBlank { continue }
                val sub = obj.optString("update_frequency")
                    .ifBlank { obj.optString("intro") }
                    .ifBlank { "酷狗官方榜单" }
                val cover = obj.optString("imgurl")
                    .ifBlank { obj.optString("banner7url") }
                    .replace("{size}", "400")
                    .replace("http://", "https://")
                    .ifBlank { null }
                liveList.add(KugouRankMeta(rankId, name, sub, cover))
            }
        } else {
            val v3Req = Request.Builder()
                .url("https://mobilecdn.kugou.com/api/v3/rank/list?format=json&plat=0&version=9108")
                .header("Referer", "https://www.kugou.com/")
                .header("User-Agent", DESKTOP_UA)
                .build()
            val v3Arr = executeJson(v3Req)?.optJSONObject("data")?.optJSONArray("info")
            if (v3Arr != null) {
                for (i in 0 until v3Arr.length()) {
                    val obj = v3Arr.optJSONObject(i) ?: continue
                    val rankId = obj.optInt("rankid", 0)
                    if (rankId <= 0) continue
                    val name = obj.optString("rankname").ifBlank { continue }
                    val sub = obj.optString("update_frequency")
                        .ifBlank { obj.optString("intro") }
                        .ifBlank { "酷狗官方榜单" }
                    val cover = obj.optString("imgurl")
                        .ifBlank { obj.optString("banner7url") }
                        .replace("{size}", "400")
                        .replace("http://", "https://")
                        .ifBlank { null }
                    liveList.add(KugouRankMeta(rankId, name, sub, cover))
                }
            }
        }

        val liveById = liveList.associateBy { it.rankId }
        val mergedDefaults = defaults.map { def ->
            val live = liveById[def.rankId]
            if (live != null) {
                def.copy(
                    title = live.title.ifBlank { def.title },
                    subtitle = live.subtitle.ifBlank { def.subtitle },
                    coverUrl = live.coverUrl ?: def.coverUrl,
                )
            } else {
                def
            }
        }
        val defaultIds = defaults.map { it.rankId }.toSet()
        val extraLive = liveList.filter { it.rankId !in defaultIds }
        return (mergedDefaults + extraLive).distinctBy { it.rankId }
    }

    private fun fetchKugouChart(limit: Int, page: Int = 1, rankId: Int = 8888): List<OnlineTrackItem> {
        val v3Urls = listOf(
            "https://mobilecdnbj.kugou.com/api/v3/rank/song?format=json&version=9108&ranktype=1&rankid=$rankId&page=$page&pagesize=$limit&plat=0",
            "https://mobilecdn.kugou.com/api/v3/rank/song?format=json&version=9108&ranktype=1&rankid=$rankId&page=$page&pagesize=$limit&plat=0",
        )
        for (url in v3Urls) {
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://www.kugou.com/")
                .header("User-Agent", DESKTOP_UA)
                .build()
            val arr = executeJson(req)?.optJSONObject("data")?.optJSONArray("info")
            if (arr != null && arr.length() > 0) {
                val parsed = parseKugouSongArray(arr, limit)
                if (parsed.isNotEmpty()) return parsed
            }
        }

        val mReq = Request.Builder()
            .url("https://m.kugou.com/rank/info/?rankid=$rankId&page=$page&json=true")
            .header("Referer", "https://m.kugou.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val mArr = executeJson(mReq)?.optJSONObject("songs")?.optJSONArray("list") ?: return emptyList()
        return parseKugouSongArray(mArr, limit)
    }

    private fun searchKugou(query: String): List<OnlineTrackItem> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val v2Req = Request.Builder()
            .url("https://songsearch.kugou.com/song_search_v2?keyword=$encoded&page=1&pagesize=30&userid=0&clientver=&platform=WebFilter&filter=2&iscorrection=1&privilege_filter=0")
            .header("Referer", "https://www.kugou.com/")
            .header("User-Agent", DESKTOP_UA)
            .build()
        val v2Arr = executeJson(v2Req)?.optJSONObject("data")?.optJSONArray("lists")
        if (v2Arr != null && v2Arr.length() > 0) {
            val parsed = parseKugouSongArray(v2Arr, 30)
            if (parsed.isNotEmpty()) return parsed
        }

        val v3Urls = listOf(
            "https://mobilecdn.kugou.com/api/v3/search/song?format=json&keyword=$encoded&page=1&pagesize=30&showtype=1",
            "https://msearchcdn.kugou.com/api/v3/search/song?format=json&keyword=$encoded&page=1&pagesize=30&showtype=1",
            "https://mobilecdnbj.kugou.com/api/v3/search/song?format=json&version=9108&plat=0&pagesize=30&showtype=1&keyword=$encoded",
        )
        for (url in v3Urls) {
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://www.kugou.com/")
                .header("User-Agent", DESKTOP_UA)
                .build()
            val arr = executeJson(req)?.optJSONObject("data")?.optJSONArray("info") ?: continue
            val parsed = parseKugouSongArray(arr, 30)
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseKugouSongArray(arr: JSONArray, limit: Int): List<OnlineTrackItem> {
        val out = mutableListOf<OnlineTrackItem>()
        val emRegex = Regex("</?em[^>]*>", RegexOption.IGNORE_CASE)
        for (i in 0 until arr.length().coerceAtMost(limit)) {
            val obj = arr.optJSONObject(i) ?: continue
            val hash = obj.optString("hash")
                .ifBlank { obj.optString("FileHash") }
                .ifBlank { continue }
            val filename = obj.optString("filename")
                .ifBlank { obj.optString("FileName") }
                .replace(emRegex, "")
            val songName = obj.optString("songname")
                .ifBlank { obj.optString("SongName") }
                .replace(emRegex, "")
                .ifBlank { filename.substringAfter(" - ", filename) }
                .ifBlank { continue }
            val singer = obj.optString("singername")
                .ifBlank { obj.optString("SingerName") }
                .replace(emRegex, "")
                .ifBlank {
                    if (filename.contains(" - ")) filename.substringBefore(" - ") else "未知艺术家"
                }
            val album = obj.optString("album_name")
                .ifBlank { obj.optString("AlbumName") }
                .replace(emRegex, "")
                .ifBlank { "酷狗音乐" }
            val albumId = obj.optString("album_id").ifBlank { obj.optString("AlbumID") }
            val hash320 = obj.optString("320hash")
                .ifBlank { obj.optString("hash_320") }
                .ifBlank { obj.optString("HQFileHash") }
            val hashSq = obj.optString("sqhash")
                .ifBlank { obj.optString("hash_flac") }
                .ifBlank { obj.optString("SQFileHash") }
            val durationSec = obj.optLong("duration", obj.optLong("Duration", 180L))
            val durationMs = (if (durationSec > 10_000L) durationSec else durationSec * 1000L).coerceAtLeast(30_000L)
            val rawCover = obj.optString("album_sizable_cover")
                .ifBlank { obj.optString("cover") }
                .ifBlank { obj.optString("Image") }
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
        expectedDurationMs: Long = 0L,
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

        var trialFallback: ResolvedStreamInfo? = null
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
            val isFreePart = data.optInt("is_free_part", 0) == 1
            val failProcess = data.optInt("fail_process", 0)
            val timelengthMs = data.optLong("timelength", 0L)
            val looksClippedByDuration = expectedDurationMs > 95_000L &&
                timelengthMs in 15_000L..65_000L &&
                timelengthMs + 25_000L < expectedDurationMs
            val isTrial = isFreePart || failProcess == 4 || looksClippedByDuration
            val bitrateKbps = data.optInt("bitrate", 0)
            val extName = data.optString("extName").ifBlank { playUrl.substringAfterLast('.', "mp3").substringBefore('?') }
            val (qualityLabel, codec) = PlatformStreamQualityParser.parseKugou(bitrateKbps, extName)
            val info = ResolvedStreamInfo(
                url = playUrl,
                qualityLabel = if (isTrial) "$qualityLabel (试听)" else qualityLabel,
                codecFormat = codec,
                bitrateBps = bitrateKbps * 1000,
                isTrialPreview = isTrial,
                trialReason = if (isTrial) "酷狗音乐仅提供试听片段" else null,
            )
            if (!isTrial) return info
            if (trialFallback == null) trialFallback = info
        }
        return trialFallback
    }

    // ==================== 汽水音乐 Soda Music (支持 libresoda 协议服务) ====================

    data class LibresodaQrSession(
        val token: String,
        val qrImageBase64OrUrl: String,
        val rawServerBaseUrl: String,
    )

    suspend fun requestLibresodaQrCode(serverBaseUrl: String): Result<LibresodaQrSession> = withContext(Dispatchers.IO) {
        runCatching {
            val base = serverBaseUrl.trim().trimEnd('/')
            require(base.startsWith("http://") || base.startsWith("https://")) {
                "请输入有效的 libresoda 服务地址，例如 http://192.168.1.10:3000"
            }
            val endpoints = listOf(
                "$base/api/auth/qrcode",
                "$base/auth/qrcode",
                "$base/api/qr/create",
                "$base/qr/create",
                "$base/login/qr/create",
            )
            var qrJson: JSONObject? = null
            for (ep in endpoints) {
                qrJson = executeJson(Request.Builder().url(ep).header("User-Agent", DESKTOP_UA).build())
                if (qrJson != null) break
            }
            val obj = qrJson?.optJSONObject("data") ?: qrJson
                ?: error("无法连接 libresoda 服务，请检查地址及 libmssdk 签名服务状态")
            val token = obj.optString("token")
                .ifBlank { obj.optString("qrcode_token") }
                .ifBlank { obj.optString("key") }
                .ifBlank { obj.optString("session_id") }
                .ifBlank { error("libresoda 未返回有效的扫码凭证") }
            val qrUrl = obj.optString("qrcode_index_url")
                .ifBlank { obj.optString("qrcode_url") }
                .ifBlank { obj.optString("qr_url") }
                .ifBlank { obj.optString("qrcode") }
                .ifBlank { obj.optString("qrimg") }
                .ifBlank { obj.optString("url") }
                .ifBlank { error("libresoda 未返回二维码图像或链接数据") }
            LibresodaQrSession(token = token, qrImageBase64OrUrl = qrUrl, rawServerBaseUrl = base)
        }
    }

    suspend fun checkLibresodaQrStatus(qrSession: LibresodaQrSession): Result<PlatformAccountSession?> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = qrSession.rawServerBaseUrl
                val enc = URLEncoder.encode(qrSession.token, "UTF-8")
                val endpoints = listOf(
                    "$base/api/auth/qrcode/check?token=$enc",
                    "$base/auth/qrcode/check?token=$enc",
                    "$base/api/qr/check?key=$enc",
                    "$base/qr/check?key=$enc",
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
                val rawCredential = data.optString("cookie")
                    .ifBlank { data.optString("sessionid") }
                    .ifBlank { data.optString("token") }
                val confirmed = status == "confirmed" ||
                    status == "success" ||
                    status == "logged_in" ||
                    code == 803 ||
                    (code == 0 && rawCredential.isNotBlank())
                if (!confirmed) return@runCatching null

                val cookie = rawCredential.ifBlank { error("扫码已确认，但未从 libresoda 获取到登录凭证") }
                var meJson: JSONObject? = null
                for (meEp in listOf("$base/luna/pc/me", "$base/api/me", "$base/me")) {
                    val res = executeJson(
                        Request.Builder()
                            .url(meEp)
                            .header("Cookie", cookie)
                            .header("Authorization", "Bearer $cookie")
                            .header("User-Agent", DESKTOP_UA)
                            .build(),
                    )
                    meJson = res?.optJSONObject("data") ?: res
                    if (meJson != null && (meJson.has("nickname") || meJson.has("uid"))) break
                }
                val (parsedVip, parsedNick, parsedAvatar) = parseLibresodaVipInfo(meJson)
                val nickname = parsedNick
                    ?: meJson?.optString("nickname")?.ifBlank { null }
                    ?: meJson?.optString("name")?.ifBlank { null }
                    ?: "汽水音乐用户"
                val uid = meJson?.optString("uid")?.ifBlank { null }
                    ?: meJson?.optString("user_id")?.ifBlank { null }
                    ?: ""
                val avatar = parsedAvatar
                    ?: meJson?.optString("avatar_url")?.ifBlank { null }
                    ?: meJson?.optString("avatar")?.ifBlank { null }
                val session = PlatformAccountSession(
                    platform = MusicPlatform.SODA,
                    isLoggedIn = true,
                    displayName = nickname,
                    accountUid = uid,
                    avatarUrl = avatar,
                    authCookieOrToken = cookie,
                    refreshToken = base,
                    lastSyncedAtMs = System.currentTimeMillis(),
                    isVip = parsedVip.isVip,
                    vipLevelLabel = parsedVip.vipLevelLabel,
                    vipCheckedAtMs = System.currentTimeMillis(),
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

    private fun resolveLibresodaStreamInfo(
        baseUrl: String,
        trackId: String,
        cookie: String,
        qualityPreference: PlaybackQualityPreference = PlaybackQualityPreference.AUTO,
    ): ResolvedStreamInfo? {
        val enc = URLEncoder.encode(trackId, "UTF-8")
        val qParam = "&quality=${qualityPreference.neteaseLevel}&br=${qualityPreference.neteaseBr}"
        val endpoints = listOf(
            "$baseUrl/api/audio/info?id=$enc$qParam",
            "$baseUrl/audio/info?id=$enc$qParam",
            "$baseUrl/luna/pc/track_v2?id=$enc$qParam",
            "$baseUrl/track/detail?id=$enc$qParam",
        )
        for (ep in endpoints) {
            val reqBuilder = Request.Builder()
                .url(ep)
                .header("User-Agent", DESKTOP_UA)
            if (cookie.isNotBlank()) {
                reqBuilder.header("Cookie", cookie)
                reqBuilder.header("Authorization", "Bearer $cookie")
            }
            val json = executeJson(reqBuilder.build()) ?: continue
            val data = json.optJSONObject("data") ?: json
            val bitInfo = data.optJSONObject("bit_info")
            val url = data.optString("url")
                .ifBlank { data.optString("play_url") }
                .ifBlank { data.optString("main_url") }
                .ifBlank { data.optJSONObject("audio")?.optString("url").orEmpty() }
                .ifBlank { bitInfo?.optString("main_url").orEmpty() }
                .replace("http://", "https://")
            if (url.startsWith("http")) {
                val codec = data.optString("codec")
                    .ifBlank { data.optString("ext", "M4A") }
                    .uppercase()
                val brRaw = data.optInt("bitrate", 256_000)
                val brBps = if (brRaw in 1..2000) brRaw * 1000 else brRaw
                val kbps = (brBps / 1000).coerceAtLeast(0)
                val label = when {
                    codec == "FLAC" -> "汽水音乐 · 无损 FLAC" + if (kbps > 0) " ${kbps}kbps" else ""
                    kbps > 0 -> "汽水音乐 · $codec ${kbps}kbps"
                    else -> "汽水音乐 · libresoda ${qualityPreference.shortBadge}"
                }
                val isTrial = data.optBoolean("is_trial", false) ||
                    data.optBoolean("is_preview", false) ||
                    data.optString("type").equals("preview", ignoreCase = true)
                return ResolvedStreamInfo(
                    url = url,
                    qualityLabel = if (isTrial) "$label (试听)" else label,
                    codecFormat = codec,
                    bitrateBps = brBps,
                    isTrialPreview = isTrial,
                    trialReason = if (isTrial) "汽水音乐仅提供试听片段" else null,
                )
            }
        }
        return null
    }

    private fun fetchLibresodaUserPlaylists(
        baseUrl: String,
        cookie: String,
    ): List<PlatformQuickPlaylist> {
        val endpoints = listOf(
            "$baseUrl/api/user/playlists",
            "$baseUrl/user/playlists",
            "$baseUrl/luna/pc/user/playlists",
        )
        var json: JSONObject? = null
        for (ep in endpoints) {
            json = executeJson(
                Request.Builder()
                    .url(ep)
                    .header("Cookie", cookie)
                    .header("Authorization", "Bearer $cookie")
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

    private fun fetchLibresodaPlaylistTracks(
        baseUrl: String,
        playlistId: String,
        cookie: String,
    ): List<OnlineTrackItem> {
        val enc = URLEncoder.encode(playlistId, "UTF-8")
        val endpoints = listOf(
            "$baseUrl/api/playlist/detail?id=$enc",
            "$baseUrl/playlist/detail?id=$enc",
            "$baseUrl/luna/pc/playlist/detail?id=$enc",
        )
        var json: JSONObject? = null
        for (ep in endpoints) {
            json = executeJson(
                Request.Builder()
                    .url(ep)
                    .header("Cookie", cookie)
                    .header("Authorization", "Bearer $cookie")
                    .header("User-Agent", DESKTOP_UA)
                    .build(),
            )
            if (json != null) break
        }
        val arr = json?.optJSONArray("tracks")
            ?: json?.optJSONObject("data")?.optJSONArray("tracks")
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
                val raw = resp.body?.string()?.trim().orEmpty().trimStart('\uFEFF')
                if (!resp.isSuccessful || raw.isEmpty()) return@use code to null
                val clean = if (raw.startsWith("{")) {
                    raw
                } else {
                    val startIdx = raw.indexOf('{')
                    val endIdx = raw.lastIndexOf('}')
                    if (startIdx >= 0 && endIdx > startIdx) {
                        raw.substring(startIdx, endIdx + 1)
                    } else {
                        raw
                    }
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

        data class AppleWebAuthPayload(
            val developerToken: String,
            val userToken: String,
            val storefrontCode: String,
            val rawCookies: String,
        )

        fun parseAppleWebAuthPayloadWithStorefront(raw: String): AppleWebAuthPayload {
            val trimmed = raw.trim()
            if (trimmed.startsWith("APPLE_WEB_TEMP_V2:::")) {
                val parts = trimmed.split(":::", limit = 5)
                val devTok = parts.getOrNull(1).orEmpty().trim()
                val directUser = parts.getOrNull(2).orEmpty().trim()
                val sf = parts.getOrNull(3).orEmpty().trim()
                val rawCookies = parts.getOrNull(4).orEmpty().trim()
                val userTok = directUser.ifBlank {
                    extractCookieValue(rawCookies, "media-user-token").orEmpty()
                }
                return AppleWebAuthPayload(
                    developerToken = devTok,
                    userToken = userTok,
                    storefrontCode = AppleMusicWebViewConfig.normalizeStorefront(sf),
                    rawCookies = rawCookies,
                )
            }
            if (trimmed.startsWith("APPLE_WEB_TEMP:::")) {
                val parts = trimmed.split(":::", limit = 4)
                val devTok = parts.getOrNull(1).orEmpty().trim()
                val directUser = parts.getOrNull(2).orEmpty().trim()
                val rawCookies = parts.getOrNull(3).orEmpty().trim()
                val userTok = directUser.ifBlank {
                    extractCookieValue(rawCookies, "media-user-token").orEmpty()
                }
                return AppleWebAuthPayload(
                    developerToken = devTok,
                    userToken = userTok,
                    storefrontCode = "cn",
                    rawCookies = rawCookies,
                )
            }
            if (trimmed.startsWith("MUSICKIT_AUTH:::")) {
                val parts = trimmed.split(":::", limit = 3)
                return AppleWebAuthPayload(
                    developerToken = parts.getOrNull(1).orEmpty().trim(),
                    userToken = parts.getOrNull(2).orEmpty().trim(),
                    storefrontCode = "cn",
                    rawCookies = "",
                )
            }
            val userFromCookie = extractCookieValue(trimmed, "media-user-token").orEmpty()
            return AppleWebAuthPayload(
                developerToken = "",
                userToken = userFromCookie.ifBlank { trimmed },
                storefrontCode = "cn",
                rawCookies = trimmed,
            )
        }

        fun parseAppleWebAuthPayload(raw: String): Triple<String, String, String> {
            val parsed = parseAppleWebAuthPayloadWithStorefront(raw)
            return Triple(parsed.developerToken, parsed.userToken, parsed.rawCookies)
        }

        fun parseNeteaseVipInfo(
            vipInfoJson: JSONObject?,
            accountJson: JSONObject?,
            nowMs: Long = System.currentTimeMillis(),
        ): PlatformVipInfo {
            val data = vipInfoJson?.optJSONObject("data")
            if (data != null) {
                val effectiveNow = data.optLong("now", 0L).takeIf { it > 0L } ?: nowMs
                val redVipLevel = data.optInt("redVipLevel", 0)
                val associator = data.optJSONObject("associator")
                val musicPackage = data.optJSONObject("musicPackage")
                val redplus = data.optJSONObject("redplus")
                val redplusExpire = redplus?.optLong("expireTime", 0L) ?: 0L
                val assocExpire = associator?.optLong("expireTime", 0L) ?: 0L
                val assocCode = associator?.optInt("vipCode", 0) ?: 0
                val assocActive = (assocExpire > effectiveNow) || (assocExpire == 0L && assocCode > 0)
                val redplusActive = (redplusExpire > effectiveNow) ||
                    (redplusExpire == 0L && (redplus?.optInt("vipCode", 0) ?: 0) > 0)
                val pkgExpire = musicPackage?.optLong("expireTime", 0L) ?: 0L
                val pkgCode = musicPackage?.optInt("vipCode", 0) ?: 0
                val pkgActive = (pkgExpire > effectiveNow) || (pkgExpire == 0L && pkgCode > 0)

                val svipByLevelName = data.optString("vipLevelName").contains("SVIP", ignoreCase = true) ||
                    data.optInt("associatorType", 0) == 2
                val levelSuffix = if (redVipLevel > 0) " V$redVipLevel" else ""

                if (redplusActive || (assocActive && svipByLevelName)) {
                    return PlatformVipInfo(true, "黑胶SVIP${levelSuffix}会员")
                }
                if (assocActive) {
                    return PlatformVipInfo(true, "黑胶VIP${levelSuffix}会员")
                }
                if (pkgActive) {
                    return PlatformVipInfo(true, "音乐包会员")
                }
            }

            val accVipType = accountJson?.optJSONObject("account")?.optInt("vipType", 0) ?: 0
            val profileVipType = accountJson?.optJSONObject("profile")?.optInt("vipType", 0) ?: 0
            val vipType = maxOf(accVipType, profileVipType)
            return when {
                vipType >= 100 -> PlatformVipInfo(true, "黑胶SVIP会员")
                vipType > 0 -> PlatformVipInfo(true, "黑胶VIP会员")
                else -> PlatformVipInfo(false, "")
            }
        }

        fun extractQqUin(cookieHeader: String, fallbackUid: String = ""): String {
            val raw = listOf("uin", "p_uin", "wxuin", "o_uin", "luin")
                .firstNotNullOfOrNull { extractCookieValue(cookieHeader, it) }
                ?: fallbackUid
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return ""
            val noPrefix = if (trimmed.startsWith("o") && trimmed.drop(1).all { it.isDigit() }) {
                trimmed.drop(1).trimStart('0').ifBlank { "0" }
            } else if (trimmed.all { it.isDigit() }) {
                trimmed.trimStart('0').ifBlank { "0" }
            } else {
                trimmed
            }
            return noPrefix
        }

        fun extractQqKey(cookieHeader: String): String {
            return listOf("qqmusic_key", "qm_keyst", "musickey", "p_skey", "skey", "psrf_qqaccess_token")
                .firstNotNullOfOrNull { extractCookieValue(cookieHeader, it) }
                .orEmpty()
        }

        fun computeQqGtk(cookieHeader: String): Int {
            val key = extractQqKey(cookieHeader)
            if (key.isBlank()) return 5381
            var hash = 5381
            for (ch in key) {
                hash += (hash shl 5) + ch.code
            }
            return hash and 0x7fffffff
        }

        private fun readIntOrBoolFlag(obj: JSONObject?, key: String): Int {
            if (obj == null || !obj.has(key) || obj.isNull(key)) return 0
            val raw = obj.opt(key) ?: return 0
            return when (raw) {
                is Boolean -> if (raw) 1 else 0
                is Number -> raw.toInt()
                is String -> when (raw.trim().lowercase()) {
                    "true", "yes", "y" -> 1
                    "false", "no", "n", "" -> 0
                    else -> raw.trim().toIntOrNull() ?: 0
                }
                else -> 0
            }
        }

        fun parseQqVipInfo(
            musicuJson: JSONObject?,
            portalJson: JSONObject?,
            homepageJson: JSONObject? = null,
        ): Pair<PlatformVipInfo, String?> {
            val vipData = musicuJson?.optJSONObject("vip")?.optJSONObject("data")
            val vipCenterData = musicuJson?.optJSONObject("vipCenter")?.optJSONObject("data")
            val userData = musicuJson?.optJSONObject("user")?.optJSONObject("data")
            val baseData = musicuJson?.optJSONObject("base")?.optJSONObject("data")
            val baseMap = baseData?.optJSONObject("map_userinfo")
            val firstBaseUser = baseMap?.keys()?.asSequence()?.firstOrNull()?.let { baseMap.optJSONObject(it) }
            val portalData = portalJson?.optJSONObject("data") ?: portalJson
            val creatorData = homepageJson?.optJSONObject("data")?.optJSONObject("creator")

            val objectsToScan = buildList {
                vipData?.let {
                    add(it)
                    it.optJSONObject("vipinfo")?.let(::add)
                    it.optJSONObject("vip_info")?.let(::add)
                    it.optJSONObject("vip")?.let(::add)
                }
                vipCenterData?.let {
                    add(it)
                    it.optJSONObject("vipinfo")?.let(::add)
                    it.optJSONObject("vip_info")?.let(::add)
                }
                userData?.let {
                    add(it)
                    it.optJSONObject("vipinfo")?.let(::add)
                    it.optJSONObject("vip_info")?.let(::add)
                    it.optJSONObject("vip")?.let(::add)
                    it.optJSONObject("base")?.let(::add)
                }
                baseData?.let {
                    add(it)
                    it.optJSONObject("vipinfo")?.let(::add)
                    it.optJSONObject("vip_info")?.let(::add)
                    it.optJSONObject("vip")?.let(::add)
                }
                firstBaseUser?.let {
                    add(it)
                    it.optJSONObject("vipinfo")?.let(::add)
                    it.optJSONObject("vip_info")?.let(::add)
                    it.optJSONObject("vip")?.let(::add)
                }
                portalData?.let {
                    add(it)
                    it.optJSONObject("vipinfo")?.let(::add)
                    it.optJSONObject("vip_info")?.let(::add)
                    it.optJSONObject("vip")?.let(::add)
                    it.optJSONObject("userInfo")?.let(::add)
                }
                creatorData?.let {
                    add(it)
                    it.optJSONObject("vipinfo")?.let(::add)
                    it.optJSONObject("vip_info")?.let(::add)
                }
            }

            val nickname = listOfNotNull(
                userData?.optString("nickname")?.ifBlank { null },
                userData?.optString("nick")?.ifBlank { null },
                firstBaseUser?.optString("nick")?.ifBlank { null },
                baseData?.optString("nick")?.ifBlank { null },
                baseData?.optString("nickname")?.ifBlank { null },
                portalData?.optString("nick")?.ifBlank { null },
                portalData?.optString("nickname")?.ifBlank { null },
                portalData?.optJSONObject("userInfo")?.optString("nick")?.ifBlank { null },
                creatorData?.optString("nick")?.ifBlank { null },
            ).firstOrNull()

            var svipFlag = 0
            var greenFlag = 0
            var musicPackFlag = 0
            var vipLevel = 0

            val svipKeys = listOf(
                "is_svip", "svip", "svip_flag", "supergreen", "supergreenvip",
                "super_green", "big_vip", "is_big_vip", "svip_level", "supergreen_level",
            )
            val greenKeys = listOf(
                "is_vip", "vip_flag", "greenvip", "green_vip", "green",
                "vip", "vipflag", "year_vip", "luxury_vip", "green_level",
            )
            val musicPackKeys = listOf(
                "music_pack", "pay_music", "musicpack", "paymusicvip", "paymusic", "paid_music", "listen_vip",
            )
            val levelKeys = listOf(
                "vip_level", "viplevel", "green_level", "supergreen_level", "svip_level", "level",
            )

            for (obj in objectsToScan) {
                for (k in svipKeys) {
                    svipFlag = maxOf(svipFlag, readIntOrBoolFlag(obj, k))
                }
                for (k in greenKeys) {
                    greenFlag = maxOf(greenFlag, readIntOrBoolFlag(obj, k))
                }
                for (k in musicPackKeys) {
                    musicPackFlag = maxOf(musicPackFlag, readIntOrBoolFlag(obj, k))
                }
                for (k in levelKeys) {
                    vipLevel = maxOf(vipLevel, readIntOrBoolFlag(obj, k))
                }
                val vipTypeStr = obj.optString("vip_name")
                    .ifBlank { obj.optString("identity") }
                    .ifBlank { obj.optString("vip_type") }
                if (vipTypeStr.contains("svip", ignoreCase = true) || vipTypeStr.contains("超级")) {
                    svipFlag = maxOf(svipFlag, 1)
                } else if (vipTypeStr.contains("绿钻") || vipTypeStr.contains("vip", ignoreCase = true)) {
                    greenFlag = maxOf(greenFlag, 1)
                }
            }

            // lvinfo icon array on creator homepage (e.g. type/jumpurl containing green/svip)
            val lvInfo = creatorData?.optJSONArray("lvinfo")
            if (lvInfo != null) {
                for (i in 0 until lvInfo.length()) {
                    val lv = lvInfo.optJSONObject(i) ?: continue
                    val lvUrl = lv.optString("iconurl") + " " + lv.optString("jumpurl")
                    if (lvUrl.contains("svip", ignoreCase = true)) {
                        svipFlag = maxOf(svipFlag, 1)
                    } else if (lvUrl.contains("green", ignoreCase = true) || lvUrl.contains("vip", ignoreCase = true)) {
                        greenFlag = maxOf(greenFlag, 1)
                    }
                }
            }

            if (vipLevel > 0 && svipFlag == 0 && greenFlag == 0 && musicPackFlag == 0) {
                greenFlag = 1
            }

            val levelSuffix = if (vipLevel > 0) " V$vipLevel" else ""
            val info = when {
                svipFlag > 0 -> PlatformVipInfo(true, "超级SVIP${levelSuffix}会员")
                greenFlag > 0 -> PlatformVipInfo(true, "绿钻豪华版${levelSuffix}会员")
                musicPackFlag > 0 -> PlatformVipInfo(true, "付费音乐包会员")
                else -> PlatformVipInfo(false, "")
            }
            return info to nickname
        }

        fun parseKugouVipInfo(
            userInfoJson: JSONObject?,
            vipInfoJson: JSONObject?,
        ): Triple<PlatformVipInfo, String?, String?> {
            val uData = userInfoJson?.optJSONObject("data") ?: userInfoJson
            val vData = vipInfoJson?.optJSONObject("data") ?: vipInfoJson

            val nickname = uData?.optString("nickname")?.ifBlank { null }
                ?: uData?.optString("username")?.ifBlank { null }
            val avatar = (uData?.optString("pic")?.ifBlank { null }
                ?: uData?.optString("avatar")?.ifBlank { null })
                ?.replace("http://", "https://")

            val svipLevel = maxOf(
                uData?.optInt("svip_level", 0) ?: 0,
                vData?.optInt("svip_level", 0) ?: 0,
            )
            val vipLevel = maxOf(
                uData?.optInt("vip_level", 0) ?: 0,
                vData?.optInt("vip_level", 0) ?: 0,
            )
            val vipType = maxOf(
                uData?.optInt("vip_type", 0) ?: 0,
                vData?.optInt("vip_type", 0) ?: 0,
            )
            val isVip = maxOf(
                uData?.optInt("is_vip", 0) ?: 0,
                vData?.optInt("is_vip", 0) ?: 0,
            )
            val mType = maxOf(
                uData?.optInt("m_type", 0) ?: 0,
                vData?.optInt("m_type", 0) ?: 0,
            )

            val levelSuffix = if (vipLevel > 0) " V$vipLevel" else ""
            val info = when {
                svipLevel > 0 || vipType == 6 -> {
                    val svipSuffix = if (svipLevel > 0) " V$svipLevel" else levelSuffix
                    PlatformVipInfo(true, "超级VIP${svipSuffix}会员")
                }
                isVip == 1 || vipType > 0 || vipLevel > 0 -> {
                    PlatformVipInfo(true, "豪华VIP${levelSuffix}会员")
                }
                mType > 0 -> PlatformVipInfo(true, "概念VIP会员")
                else -> PlatformVipInfo(false, "")
            }
            return Triple(info, nickname, avatar)
        }

        fun parseAppleVipInfo(accountJson: JSONObject?): PlatformVipInfo {
            if (accountJson == null) return PlatformVipInfo(false, "")
            val subMeta = accountJson.optJSONObject("meta")?.optJSONObject("subscription")
            val activeFromMeta = subMeta?.optBoolean("active", false) == true
            val attrActive = accountJson.optJSONArray("data")
                ?.optJSONObject(0)
                ?.optJSONObject("attributes")
                ?.optBoolean("active", false) == true
            return if (activeFromMeta || attrActive) {
                PlatformVipInfo(true, "Apple Music会员")
            } else {
                PlatformVipInfo(false, "")
            }
        }

        fun parseLibresodaVipInfo(meJson: JSONObject?): Triple<PlatformVipInfo, String?, String?> {
            if (meJson == null) return Triple(PlatformVipInfo(false, ""), null, null)
            val data = meJson.optJSONObject("data") ?: meJson
            val nickname = data.optString("nickname").ifBlank { null }
                ?: data.optString("name").ifBlank { null }
            val avatar = (data.optString("avatar_url").ifBlank { null }
                ?: data.optString("avatar").ifBlank { null })
                ?.replace("http://", "https://")
            val commerce = data.optJSONObject("commerce_info")
            val sub = data.optJSONObject("subscription")

            val vipLevel = maxOf(
                data.optInt("vip_level", 0),
                commerce?.optInt("vip_level", 0) ?: 0,
            )
            val vipTypeStr = data.optString("vip_type")
                .ifBlank { sub?.optString("tier").orEmpty() }
                .lowercase()
            val isSvip = data.optBoolean("is_svip", false) ||
                vipTypeStr.contains("svip") ||
                data.optInt("vip_type", 0) == 2
            val isVip = isSvip ||
                data.optBoolean("is_vip", false) ||
                data.optInt("is_vip", 0) == 1 ||
                data.optInt("vip_status", 0) == 1 ||
                data.optString("vip_status").equals("active", ignoreCase = true) ||
                commerce?.optBoolean("is_vip", false) == true ||
                sub?.optBoolean("active", false) == true ||
                sub?.optBoolean("is_vip", false) == true ||
                data.optInt("vip_type", 0) > 0

            val suffix = if (vipLevel > 0) " V$vipLevel" else ""
            val vip = when {
                isSvip -> PlatformVipInfo(true, "汽水SVIP${suffix}会员")
                isVip -> PlatformVipInfo(true, "汽水VIP${suffix}会员")
                else -> PlatformVipInfo(false, "")
            }
            return Triple(vip, nickname, avatar)
        }

        private const val MIN_MATCH_SCORE_THRESHOLD = 60

        private val ACCOMPANIMENT_TAGS = listOf(
            "伴奏", "instrumental", "off vocal", "karaoke", "ktv", "纯伴奏", "消音", "backing track",
        )
        private val DERIVATIVE_REMIX_COVER_TAGS = listOf(
            "翻唱", "cover", "女生版", "男生版", "戏腔版", "烟嗓版", "弹唱",
            "吉他版", "钢琴版", "古风版", "尤克里里", "改编", "二创",
            "remix", "dj版", "dj", "电音", "mashup", "串烧", "rework", "舞曲", "慢摇",
            "0.8x", "0.9x", "1.1x", "1.2x", "1.5x", "降速", "加速", "slowed", "sped up", "nightcore",
            "铃声", "片段", "试听",
        )
        private val LIVE_TAGS = listOf(
            "live", "现场", "演唱会", "巡演", "音乐节", "unplugged", "不插电",
        )
        private val GENERIC_ALBUM_NAMES = setOf(
            "", "qq音乐", "网易云音乐", "酷狗音乐", "apple music", "apple", "汽水音乐", "未知专辑", "unknown", "unknownalbum",
        )

        fun cleanTitleForSearchQuery(rawTitle: String): String {
            return rawTitle
                .replace(Regex("""[（(【\[][^）)】\]]*[）)】\]]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .ifBlank { rawTitle.trim() }
        }

        fun cleanPrimaryArtistForSearch(rawArtist: String): String {
            val trimmed = rawArtist.trim()
            if (trimmed.isBlank() || trimmed == "未知艺术家") return ""
            return trimmed
                .split('/', ',', '、', '&', ';')
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()
        }

        fun candidateDurationDeltaMs(targetDurationMs: Long, candidateDurationMs: Long): Long {
            if (targetDurationMs <= 35_000L || candidateDurationMs <= 0L) return 30_000L
            return kotlin.math.abs(targetDurationMs - candidateDurationMs)
        }

        fun scoreTrackMatch(
            target: DsfTrackEntity,
            candidate: OnlineTrackItem,
        ): Int = scoreTrackMatch(
            targetTitle = target.title,
            targetArtist = target.artist,
            targetAlbum = target.album,
            targetDurationMs = target.durationMs,
            candidate = candidate,
        )

        fun scoreTrackMatch(
            targetTitle: String,
            targetArtist: String,
            candidate: OnlineTrackItem,
        ): Int = scoreTrackMatch(
            targetTitle = targetTitle,
            targetArtist = targetArtist,
            targetAlbum = "",
            targetDurationMs = 0L,
            candidate = candidate,
        )

        fun scoreTrackMatch(
            targetTitle: String,
            targetArtist: String,
            targetAlbum: String,
            targetDurationMs: Long,
            candidate: OnlineTrackItem,
        ): Int {
            val normTargetBase = normalizeSearchToken(targetTitle, stripBrackets = true)
            val normCandBase = normalizeSearchToken(candidate.title, stripBrackets = true)
            if (normTargetBase.isBlank() || normCandBase.isBlank()) return 0

            val targetHasAccomp = ACCOMPANIMENT_TAGS.any { targetTitle.contains(it, ignoreCase = true) }
            val candHasAccomp = ACCOMPANIMENT_TAGS.any { candidate.title.contains(it, ignoreCase = true) }
            if (!targetHasAccomp && candHasAccomp) return 0

            val normTargetFull = normalizeSearchToken(targetTitle, stripBrackets = false)
            val normCandFull = normalizeSearchToken(candidate.title, stripBrackets = false)

            var score = when {
                normCandBase == normTargetBase -> {
                    if (normCandFull == normTargetFull) 75 else 70
                }
                normCandBase.contains(normTargetBase) || normTargetBase.contains(normCandBase) -> {
                    val minLen = minOf(normCandBase.length, normTargetBase.length).toDouble()
                    val maxLen = maxOf(normCandBase.length, normTargetBase.length).toDouble().coerceAtLeast(1.0)
                    val ratio = minLen / maxLen
                    if (ratio >= 0.50) {
                        (34.0 + 30.0 * ratio).toInt()
                    } else {
                        val sim = maxOf(bigramDiceSimilarity(normTargetBase, normCandBase), levenshteinSimilarity(normTargetBase, normCandBase))
                        if (sim >= 0.62) (sim * 55.0).toInt() else 0
                    }
                }
                else -> {
                    val sim = maxOf(bigramDiceSimilarity(normTargetBase, normCandBase), levenshteinSimilarity(normTargetBase, normCandBase))
                    if (sim >= 0.62) (sim * 55.0).toInt() else 0
                }
            }
            if (score == 0) return 0

            // Variant qualifier accuracy (Cover/Remix/DJ/Speed/Live)
            val targetDerivative = DERIVATIVE_REMIX_COVER_TAGS.filter { targetTitle.contains(it, ignoreCase = true) }
            val candDerivative = DERIVATIVE_REMIX_COVER_TAGS.filter { candidate.title.contains(it, ignoreCase = true) }
            if (targetDerivative.isEmpty() && candDerivative.isNotEmpty()) {
                score -= 65
            } else if (targetDerivative.isNotEmpty() && candDerivative.any { it in targetDerivative }) {
                score += 12
            }

            val targetLive = LIVE_TAGS.any {
                targetTitle.contains(it, ignoreCase = true) || targetAlbum.contains(it, ignoreCase = true)
            }
            val candLive = LIVE_TAGS.any {
                candidate.title.contains(it, ignoreCase = true) || candidate.album.contains(it, ignoreCase = true)
            }
            when {
                !targetLive && candLive -> score -= 32
                targetLive && candLive -> score += 12
                targetLive && !candLive -> score -= 18
            }

            // Artist similarity + mismatch penalty
            val normTargetArtist = normalizeSearchToken(targetArtist, stripBrackets = true)
            val normCandArtist = normalizeSearchToken(candidate.artist, stripBrackets = true)
            if (normTargetArtist.isNotBlank() &&
                normCandArtist.isNotBlank() &&
                normTargetArtist != "未知艺术家" &&
                normCandArtist != "未知艺术家"
            ) {
                val targetArtists = splitArtistTokens(targetArtist)
                val candArtists = splitArtistTokens(candidate.artist)
                if (normCandArtist == normTargetArtist) {
                    score += 35
                } else {
                    val matchedCount = targetArtists.count { t ->
                        candArtists.any { c ->
                            c == t || (minOf(c.length, t.length) >= 2 && (c.contains(t) || t.contains(c)))
                        }
                    }
                    val unionCount = maxOf(targetArtists.size, candArtists.size).coerceAtLeast(1)
                    if (matchedCount > 0) {
                        score += when {
                            matchedCount == unionCount -> 33
                            matchedCount.toDouble() / unionCount >= 0.5 -> 26
                            else -> 18
                        }
                    } else {
                        val artistSim = maxOf(
                            bigramDiceSimilarity(normTargetArtist, normCandArtist),
                            levenshteinSimilarity(normTargetArtist, normCandArtist),
                        )
                        if (artistSim >= 0.72) {
                            score += 18
                        } else {
                            score -= 55
                        }
                    }
                }
            } else {
                score += 10
            }

            // Duration proximity when original track duration is reliable (> 35s)
            if (targetDurationMs > 35_000L && candidate.durationMs > 0L) {
                if (candidate.durationMs < 35_000L) {
                    score -= 45
                } else {
                    val diffMs = kotlin.math.abs(targetDurationMs - candidate.durationMs)
                    val ratio = minOf(targetDurationMs, candidate.durationMs).toDouble() /
                        maxOf(targetDurationMs, candidate.durationMs).toDouble().coerceAtLeast(1.0)
                    score += when {
                        diffMs <= 3_000L -> 25
                        diffMs <= 8_000L -> 18
                        diffMs <= 15_000L -> 10
                        diffMs <= 28_000L -> 0
                        diffMs > 45_000L || ratio < 0.60 -> -35
                        else -> -12
                    }
                }
            }

            // Album similarity bonus
            val normTargetAlbum = normalizeSearchToken(targetAlbum, stripBrackets = true)
            val normCandAlbum = normalizeSearchToken(candidate.album, stripBrackets = true)
            if (normTargetAlbum.isNotBlank() &&
                normCandAlbum.isNotBlank() &&
                normTargetAlbum !in GENERIC_ALBUM_NAMES &&
                normCandAlbum !in GENERIC_ALBUM_NAMES
            ) {
                if (normCandAlbum == normTargetAlbum) {
                    score += 15
                } else {
                    val minLen = minOf(normCandAlbum.length, normTargetAlbum.length).toDouble()
                    val maxLen = maxOf(normCandAlbum.length, normTargetAlbum.length).toDouble().coerceAtLeast(1.0)
                    val albumContain = (normCandAlbum.contains(normTargetAlbum) || normTargetAlbum.contains(normCandAlbum)) &&
                        (minLen / maxLen >= 0.5)
                    val albumSim = bigramDiceSimilarity(normTargetAlbum, normCandAlbum)
                    if (albumContain || albumSim >= 0.72) {
                        score += 9
                    }
                }
            }

            return score.coerceAtLeast(0)
        }

        private fun splitArtistTokens(raw: String): List<String> {
            return raw
                .replace(Regex("""\b(?:feat\.?|ft\.?|with)\b""", RegexOption.IGNORE_CASE), "/")
                .split('/', ',', '、', '&', ';', '×')
                .map { normalizeSearchToken(it, stripBrackets = true) }
                .filter { it.isNotBlank() && it != "未知艺术家" }
                .distinct()
        }

        private fun bigramDiceSimilarity(a: String, b: String): Double {
            if (a == b) return 1.0
            if (a.isEmpty() || b.isEmpty()) return 0.0
            if (a.length == 1 || b.length == 1) {
                val common = a.toSet().intersect(b.toSet()).size
                return (2.0 * common) / (a.length + b.length)
            }
            val aBigrams = HashMap<String, Int>()
            for (i in 0 until a.length - 1) {
                val bg = a.substring(i, i + 2)
                aBigrams[bg] = (aBigrams[bg] ?: 0) + 1
            }
            var intersection = 0
            for (i in 0 until b.length - 1) {
                val bg = b.substring(i, i + 2)
                val count = aBigrams[bg] ?: 0
                if (count > 0) {
                    intersection++
                    aBigrams[bg] = count - 1
                }
            }
            val total = (a.length - 1) + (b.length - 1)
            return if (total <= 0) 0.0 else (2.0 * intersection) / total
        }

        private fun levenshteinSimilarity(a: String, b: String): Double {
            if (a == b) return 1.0
            val maxLen = maxOf(a.length, b.length)
            if (maxLen == 0) return 1.0
            var prev = IntArray(b.length + 1) { it }
            var curr = IntArray(b.length + 1)
            for (i in 1..a.length) {
                curr[0] = i
                for (j in 1..b.length) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    curr[j] = minOf(
                        curr[j - 1] + 1,
                        prev[j] + 1,
                        prev[j - 1] + cost,
                    )
                }
                val tmp = prev
                prev = curr
                curr = tmp
            }
            return 1.0 - (prev[b.length].toDouble() / maxLen)
        }

        private fun normalizeSearchToken(raw: String, stripBrackets: Boolean = true): String {
            var cleaned = raw
                .replace(Regex("""\b(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), "")
            if (stripBrackets) {
                cleaned = cleaned.replace(Regex("""[（(【\[][^）)】\]]*[）)】\]]"""), "")
            }
            return cleaned
                .replace(Regex("""[\s\-_·.,!?'"`~:：;；/\\&+()\[\]【】（）]"""), "")
                .lowercase()
                .trim()
        }

        internal fun buildLikedFavoriteEntities(
            items: List<OnlineTrackItem>,
            baseTimestampMs: Long = System.currentTimeMillis(),
        ): List<PlatformFavoriteEntity> {
            return items
                .filter { it.id.isNotBlank() && it.title.isNotBlank() }
                .distinctBy { "${it.platform.name}:${it.id}" }
                .mapIndexed { index, item ->
                    PlatformFavoriteEntity(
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
                        // Preserve platform order (index 0 newest)
                        addedAtMs = (baseTimestampMs - index).coerceAtLeast(1L),
                    )
                }
        }
    }
}
