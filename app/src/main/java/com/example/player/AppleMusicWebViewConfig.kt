package com.example.player

import android.annotation.SuppressLint
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import java.net.URI

data class AppleStorefrontOption(
    val code: String,
    val label: String,
)

enum class ApplePlaybackFailureType {
    PREVIEW_DOWNGRADE,
    AUTH_EXPIRED,
    REGION_OR_VPN_MISMATCH,
    NO_SUBSCRIPTION,
    NETWORK_ERROR,
    GENERAL_ERROR,
}

object AppleMusicWebViewConfig {
    @Volatile
    private var webViewCookieStoreUsed: Boolean = false

    fun markWebViewCookieStoreUsed() {
        webViewCookieStoreUsed = true
    }

    const val DESKTOP_CHROME_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    const val MOBILE_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    val APPLE_AUTH_DOMAINS = listOf(
        ".apple.com",
        ".music.apple.com",
        ".authorize.music.apple.com",
        ".mediaauth.apple.com",
        "appleid.apple.com",
        "idmsa.apple.com",
    )

    val APPLE_AUTH_COOKIE_KEYS = listOf(
        "media-user-token",
        "itre",
        "itspod",
        "itua",
        "pldfltcid",
        "pltvcid",
    )

    val APPLE_SYNC_SOURCE_URLS = listOf(
        "https://authorize.music.apple.com/",
        "https://mediaauth.apple.com/",
        "https://music.apple.com/",
        "https://apple.com/",
    )

    val APPLE_SYNC_TARGET_DOMAINS = listOf(
        ".apple.com",
        ".music.apple.com",
    )

    val STOREFRONT_OPTIONS = listOf(
        AppleStorefrontOption("cn", "中国大陆 (CN)"),
        AppleStorefrontOption("us", "美国 (US)"),
        AppleStorefrontOption("hk", "中国香港 (HK)"),
        AppleStorefrontOption("tw", "中国台湾 (TW)"),
        AppleStorefrontOption("jp", "日本 (JP)"),
        AppleStorefrontOption("gb", "英国 (UK)"),
        AppleStorefrontOption("kr", "韩国 (KR)"),
        AppleStorefrontOption("sg", "新加坡 (SG)"),
    )

    private val NON_STOREFRONT_PATHS = setOf(
        "account", "assets", "library", "listen-now", "browse", "radio", "search",
        "login", "auth", "song", "album", "playlist", "artist", "WebObjects",
    )

    fun normalizeStorefront(raw: String?, fallback: String = "cn"): String {
        val cleaned = raw.orEmpty().trim().lowercase()
        if (cleaned == "uk") return "gb"
        if (cleaned.length == 2 && cleaned.all { it in 'a'..'z' }) {
            return cleaned
        }
        val mapped = when (cleaned) {
            "china", "zh-cn", "zh_cn" -> "cn"
            "usa", "en-us", "en_us" -> "us"
            "hongkong", "zh-hk", "zh_hk" -> "hk"
            "taiwan", "zh-tw", "zh_tw" -> "tw"
            "japan", "ja-jp", "ja_jp" -> "jp"
            else -> ""
        }
        if (mapped.isNotBlank()) return mapped
        return fallback.lowercase().takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } } ?: "cn"
    }

    fun extractStorefrontFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val path = runCatching { URI(url).path }.getOrNull().orEmpty()
        val firstSeg = path.trim('/').substringBefore('/').lowercase()
        if (firstSeg.length == 2 && firstSeg.all { it in 'a'..'z' } && firstSeg !in NON_STOREFRONT_PATHS) {
            return firstSeg
        }
        return null
    }

    fun buildStorefrontUrl(storefront: String?): String {
        val code = normalizeStorefront(storefront)
        return "https://music.apple.com/$code/"
    }

    fun displayNameForStorefront(storefront: String?): String {
        val code = normalizeStorefront(storefront)
        return STOREFRONT_OPTIONS.firstOrNull { it.code == code }?.label
            ?: "${code.uppercase()} 区"
    }

    fun parseCookieMap(rawCookies: String?): Map<String, String> {
        if (rawCookies.isNullOrBlank()) return emptyMap()
        val out = linkedMapOf<String, String>()
        rawCookies.split(";").forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                val key = part.substring(0, eq).trim()
                val value = part.substring(eq + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    out[key] = value
                }
            }
        }
        return out
    }

    /**
     * Collects Apple Music auth cookies prioritizing .authorize.music.apple.com and
     * .mediaauth.apple.com, and prepares Set-Cookie strings targeting .apple.com and .music.apple.com.
     */
    fun buildSyncedAppleCookieEntries(
        sourceCookiesByUrl: Map<String, String>,
        targetDomains: List<String> = APPLE_SYNC_TARGET_DOMAINS,
    ): List<Pair<String, String>> {
        val selectedValues = linkedMapOf<String, String>()
        // Reverse iterate so authorize/mediaauth values overwrite lower-priority entries
        val orderedEntries = sourceCookiesByUrl.entries.sortedBy { (url, _) ->
            val lower = url.lowercase()
            when {
                "authorize.music.apple.com" in lower -> 3
                "mediaauth.apple.com" in lower -> 2
                "music.apple.com" in lower -> 1
                else -> 0
            }
        }
        for ((_, rawCookie) in orderedEntries) {
            val map = parseCookieMap(rawCookie)
            for (targetKey in APPLE_AUTH_COOKIE_KEYS) {
                val matched = map.entries.firstOrNull { it.key.equals(targetKey, ignoreCase = true) }
                if (matched != null && matched.value.isNotBlank()) {
                    selectedValues[targetKey] = matched.value
                }
            }
        }
        if (selectedValues.isEmpty()) return emptyList()

        val result = mutableListOf<Pair<String, String>>()
        for (domain in targetDomains) {
            val hostUrl = if (domain.contains("music.apple.com")) {
                "https://music.apple.com/"
            } else {
                "https://apple.com/"
            }
            for ((k, v) in selectedValues) {
                result.add(hostUrl to "$k=$v; Domain=$domain; Path=/; Secure")
            }
        }
        return result
    }

    /**
     * Syncs media-user-token, itre, itspod, itua, pldfltcid, pltvcid from
     * .authorize.music.apple.com / .mediaauth.apple.com to .apple.com and .music.apple.com,
     * then flushes CookieManager.
     */
    fun syncAppleAuthCookiesToRootDomains(storefront: String? = null): Int {
        return runCatching {
            webViewCookieStoreUsed = true
            val cm = CookieManager.getInstance()
            val urls = buildList {
                addAll(APPLE_SYNC_SOURCE_URLS)
                if (!storefront.isNullOrBlank()) {
                    add(buildStorefrontUrl(storefront))
                }
            }
            val map = linkedMapOf<String, String>()
            for (u in urls) {
                val c = cm.getCookie(u)
                if (!c.isNullOrBlank()) map[u] = c
            }
            val entries = buildSyncedAppleCookieEntries(map)
            entries.forEach { (url, cookieValue) ->
                cm.setCookie(url, cookieValue)
            }
            if (!storefront.isNullOrBlank()) {
                val sfUrl = buildStorefrontUrl(storefront)
                entries.filter { it.first.contains("music.apple.com") }.forEach { (_, cookieValue) ->
                    cm.setCookie(sfUrl, cookieValue)
                }
            }
            cm.flush()
            entries.size
        }.getOrDefault(0)
    }

    fun mergeCookiesForAppleSync(storefront: String, currentUrl: String = ""): String {
        return runCatching {
            val cm = CookieManager.getInstance()
            val normalizedSf = normalizeStorefront(storefront)
            val urls = buildList {
                if (currentUrl.isNotBlank()) add(currentUrl)
                add(buildStorefrontUrl(normalizedSf))
                addAll(APPLE_SYNC_SOURCE_URLS)
            }.distinct()
            val merged = linkedMapOf<String, String>()
            for (url in urls) {
                parseCookieMap(cm.getCookie(url)).forEach { (k, v) ->
                    if (v.isNotBlank()) merged[k] = v
                }
            }
            merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
        }.getOrDefault("")
    }

    /**
     * Clears cookies, WebStorage, cache, and history strictly for Apple Music auth domains
     * without affecting other music platforms' cookies or app playlists/settings.
     */
    fun clearAppleAuthData(
        webView: WebView? = null,
        onComplete: () -> Unit = {},
    ) {
        runCatching {
            webViewCookieStoreUsed = true
            val cm = CookieManager.getInstance()
            for (domain in APPLE_AUTH_DOMAINS) {
                val host = domain.trimStart('.')
                val url = "https://$host/"
                val existing = cm.getCookie(url)
                val cookieNames = (parseCookieMap(existing).keys + APPLE_AUTH_COOKIE_KEYS).toSet()
                for (name in cookieNames) {
                    cm.setCookie(url, "$name=; Domain=$domain; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT")
                    cm.setCookie(url, "$name=; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT")
                }
            }
            cm.flush()
        }

        runCatching {
            val storage = WebStorage.getInstance()
            storage.getOrigins { origins ->
                runCatching {
                    origins?.keys?.forEach { origin ->
                        val lower = origin.toString().lowercase()
                        if ("apple.com" in lower) {
                            storage.deleteOrigin(origin.toString())
                        }
                    }
                }
            }
        }

        if (webView != null) {
            runCatching {
                webView.stopLoading()
                webView.evaluateJavascript(
                    "try{window.localStorage&&window.localStorage.clear();window.sessionStorage&&window.sessionStorage.clear();}catch(e){}",
                    null,
                )
                webView.clearCache(true)
                webView.clearHistory()
                webView.clearFormData()
            }
        }

        flushCookies()
        onComplete()
    }

    fun destroyWebViewSafely(webView: WebView?) {
        if (webView == null) return
        runCatching {
            webView.stopLoading()
            webView.onPause()
            webView.clearHistory()
            webView.clearFormData()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.removeAllViews()
            webView.destroy()
        }
    }

    fun isAppleLoginPageUrl(url: String?): Boolean {
        val lower = url.orEmpty().lowercase()
        return "idmsa.apple.com" in lower ||
            "appleid.apple.com" in lower ||
            "authorize.music.apple.com" in lower
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureDrmWebView(
        webView: WebView,
        desktopMode: Boolean = true,
    ) {
        // 强制开启硬件渲染层以支持 Widevine/Protected Media 播放
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)

        webViewCookieStoreUsed = true
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            @Suppress("DEPRECATION")
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = if (desktopMode) DESKTOP_CHROME_UA else MOBILE_CHROME_UA
            useWideViewPort = desktopMode
            loadWithOverviewMode = desktopMode
            layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            enableProtectedMediaIdentifier(this)
        }
    }

    /**
     * Safely persists WebView cookies (including Apple Music auth cookies) to disk.
     * Guarded so Robolectric or devices without a WebView provider do not throw.
     */
    fun flushCookies() {
        runCatching {
            webViewCookieStoreUsed = true
            CookieManager.getInstance().flush()
        }
    }

    /**
     * Flushes cookies only when WebView/CookieManager has already been initialized in this process.
     * Prevents unnecessary Chromium startup and emulator DRM HAL probes during MainActivity.onPause().
     */
    fun flushCookiesIfInitialized() {
        if (!webViewCookieStoreUsed) return
        flushCookies()
    }

    /**
     * Explicit reflective invocation of `WebSettings.setProtectedMediaIdentifierEnabled(true)`
     * so devices / custom WebView engines exposing this API enable protected media identifiers,
     * while remaining binary-compatible on compileSdk 36 where it is hidden.
     */
    fun enableProtectedMediaIdentifier(settings: WebSettings): Boolean {
        return runCatching {
            val method = settings.javaClass.methods.firstOrNull {
                it.name == "setProtectedMediaIdentifierEnabled" &&
                    it.parameterTypes.size == 1 &&
                    (it.parameterTypes[0] == Boolean::class.javaPrimitiveType || it.parameterTypes[0] == Boolean::class.java)
            } ?: settings.javaClass.getMethod(
                "setProtectedMediaIdentifierEnabled",
                Boolean::class.javaPrimitiveType,
            )
            method.invoke(settings, true)
            true
        }.getOrDefault(false)
    }

    /**
     * Grants [PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID] for Apple Music DRM playback.
     */
    fun handlePermissionRequest(
        request: PermissionRequest?,
        hostWebView: WebView? = null,
    ): Boolean {
        if (request == null) return false
        val resources = request.resources ?: return false
        val hasProtectedMedia = resources.any { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
        if (!hasProtectedMedia) return false

        val originHost = request.origin?.host.orEmpty().lowercase()
        val allowedOrigin = originHost.isBlank() ||
            originHost == "music.apple.com" ||
            originHost.endsWith(".apple.com") ||
            originHost.endsWith(".mzstatic.com")

        if (!allowedOrigin) {
            runCatching { request.deny() }
            return true
        }

        val toGrant = resources
            .filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
            .toTypedArray()

        val grantAction = Runnable {
            runCatching { request.grant(toGrant) }
        }
        if (hostWebView != null) {
            hostWebView.post(grantAction)
        } else {
            grantAction.run()
        }
        return true
    }
}
