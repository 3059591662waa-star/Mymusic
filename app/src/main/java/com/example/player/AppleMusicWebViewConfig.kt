package com.example.player

import android.annotation.SuppressLint
import android.view.View
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.WebSettings
import android.webkit.WebView
import java.net.URI

data class AppleStorefrontOption(
    val code: String,
    val label: String,
)

object AppleMusicWebViewConfig {
    const val DESKTOP_CHROME_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    const val MOBILE_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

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

    @SuppressLint("SetJavaScriptEnabled")
    fun configureDrmWebView(
        webView: WebView,
        desktopMode: Boolean = true,
    ) {
        // 强制开启硬件渲染层以支持 Widevine/Protected Media 播放
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)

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
            enableProtectedMediaIdentifier(this)
        }
    }

    /**
     * Safely persists WebView cookies (including Apple Music auth cookies) to disk.
     * Guarded so Robolectric or devices without a WebView provider do not throw.
     */
    fun flushCookies() {
        runCatching {
            CookieManager.getInstance().flush()
        }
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
