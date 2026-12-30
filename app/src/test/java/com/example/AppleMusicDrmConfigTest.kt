package com.example

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Looper
import android.view.View
import android.webkit.PermissionRequest
import android.webkit.WebView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.MusicPlatform
import com.example.data.PlatformAccountSession
import com.example.data.StreamingPlatformRepository
import com.example.player.AppleMusicWebViewConfig
import com.example.player.ApplePlaybackFailureType
import com.example.ui.LibresodaLoginUiState
import com.example.ui.components.PlatformLoginScreen
import com.example.ui.screens.PlatformsScreen
import com.example.ui.theme.PureDsfTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-420dpi")
class AppleMusicDrmConfigTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `storefront normalization and url helpers handle region alignment`() {
        assertEquals("us", AppleMusicWebViewConfig.normalizeStorefront("US"))
        assertEquals("gb", AppleMusicWebViewConfig.normalizeStorefront("uk"))
        assertEquals("cn", AppleMusicWebViewConfig.normalizeStorefront("invalid", fallback = "cn"))

        assertEquals("us", AppleMusicWebViewConfig.extractStorefrontFromUrl("https://music.apple.com/us/browse"))
        assertEquals("cn", AppleMusicWebViewConfig.extractStorefrontFromUrl("https://music.apple.com/cn/song/123"))
        assertNull(AppleMusicWebViewConfig.extractStorefrontFromUrl("https://music.apple.com/library/songs"))

        assertEquals("https://music.apple.com/us/", AppleMusicWebViewConfig.buildStorefrontUrl("us"))
        assertEquals("https://music.apple.com/cn/", AppleMusicWebViewConfig.buildStorefrontUrl(""))
    }

    @Test
    fun `configureDrmWebView enables hardware layer and disables media gesture lock`() {
        val context = ApplicationProvider.getApplicationContext<PureDsfApplication>()
        val webView = WebView(context)
        try {
            AppleMusicWebViewConfig.configureDrmWebView(webView, desktopMode = true)
            assertEquals(View.LAYER_TYPE_HARDWARE, webView.layerType)
            assertFalse(webView.settings.mediaPlaybackRequiresUserGesture)
            assertTrue(webView.settings.javaScriptEnabled)
            assertTrue(webView.settings.domStorageEnabled)
            assertEquals(AppleMusicWebViewConfig.DESKTOP_CHROME_UA, webView.settings.userAgentString)
        } finally {
            webView.destroy()
        }
    }

    @Test
    fun `handlePermissionRequest grants RESOURCE_PROTECTED_MEDIA_ID only for apple origins`() {
        var granted: Array<String>? = null
        var denied = false
        val appleRequest = object : PermissionRequest() {
            override fun getOrigin(): Uri = Uri.parse("https://music.apple.com/us/")
            override fun getResources(): Array<String> = arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)
            override fun grant(resources: Array<out String>?) {
                granted = resources?.map { it }?.toTypedArray()
            }
            override fun deny() {
                denied = true
            }
        }

        val handledApple = AppleMusicWebViewConfig.handlePermissionRequest(appleRequest, hostWebView = null)
        assertTrue(handledApple)
        assertFalse(denied)
        assertArrayEquals(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID), granted)

        var unknownGranted = false
        var unknownDenied = false
        val unknownRequest = object : PermissionRequest() {
            override fun getOrigin(): Uri = Uri.parse("https://evil.example.org/")
            override fun getResources(): Array<String> = arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)
            override fun grant(resources: Array<out String>?) {
                unknownGranted = true
            }
            override fun deny() {
                unknownDenied = true
            }
        }

        val handledUnknown = AppleMusicWebViewConfig.handlePermissionRequest(unknownRequest, hostWebView = null)
        assertTrue(handledUnknown)
        assertFalse(unknownGranted)
        assertTrue(unknownDenied)

        val audioRequest = object : PermissionRequest() {
            override fun getOrigin(): Uri = Uri.parse("https://music.apple.com/cn/")
            override fun getResources(): Array<String> = arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
            override fun grant(resources: Array<out String>?) {}
            override fun deny() {}
        }
        assertFalse(AppleMusicWebViewConfig.handlePermissionRequest(audioRequest, hostWebView = null))
    }

    @Test
    fun `apple web auth payload parser preserves storefront in V2 and keeps V1 compatibility`() {
        val v2 = StreamingPlatformRepository.parseAppleWebAuthPayloadWithStorefront(
            "APPLE_WEB_TEMP_V2:::eyJdev:::usr_us_123:::us:::media-user-token=tok_abc",
        )
        assertEquals("eyJdev", v2.developerToken)
        assertEquals("usr_us_123", v2.userToken)
        assertEquals("us", v2.storefrontCode)
        assertTrue(v2.rawCookies.contains("tok_abc"))

        val v1 = StreamingPlatformRepository.parseAppleWebAuthPayload(
            "APPLE_WEB_TEMP:::eyJdev:::usr_cn_456:::media-user-token=tok_cn",
        )
        assertEquals("eyJdev", v1.first)
        assertEquals("usr_cn_456", v1.second)
    }

    @Test
    fun `manifest declares hardware acceleration on application and MainActivity`() {
        val context = ApplicationProvider.getApplicationContext<PureDsfApplication>()
        val appInfo = context.packageManager.getApplicationInfo(context.packageName, 0)
        assertTrue(
            "Application must declare android:hardwareAccelerated=true",
            (appInfo.flags and ApplicationInfo.FLAG_HARDWARE_ACCELERATED) != 0,
        )
        val actInfo = context.packageManager.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            0,
        )
        assertTrue(
            "MainActivity must declare android:hardwareAccelerated=true",
            (actInfo.flags and ActivityInfo.FLAG_HARDWARE_ACCELERATED) != 0,
        )
    }

    @Test
    fun `platforms screen shows apple storefront badge and triggers region change`() {
        var changedStorefront: String? = null
        val sessions = mapOf(
            MusicPlatform.APPLE_MUSIC to PlatformAccountSession(
                platform = MusicPlatform.APPLE_MUSIC,
                isLoggedIn = true,
                displayName = "Apple Music (US)",
                isVip = true,
                vipLevelLabel = "Apple Music会员",
                storefrontCode = "us",
            ),
        )
        composeRule.setContent {
            PureDsfTheme(darkTheme = false) {
                PlatformsScreen(
                    accountSessions = sessions,
                    enabledPlatforms = MusicPlatform.entries.toSet(),
                    onLoginPlatform = {},
                    onSyncPlatform = {},
                    onLogoutPlatform = {},
                    onChangeAppleStorefront = { changedStorefront = it },
                )
            }
        }
        composeRule.waitForIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        composeRule.onNodeWithTag("apple_storefront_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("美区 US", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("apple_storefront_badge", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Apple Music 订阅地区").assertIsDisplayed()
        composeRule.onNodeWithText("中国大陆 (CN)").performClick()
        assertEquals("cn", changedStorefront)
    }

    @Test
    fun `apple auth domains include all required subdomains`() {
        val expected = setOf(
            ".apple.com",
            ".music.apple.com",
            ".authorize.music.apple.com",
            ".mediaauth.apple.com",
            "appleid.apple.com",
            "idmsa.apple.com",
        )
        assertEquals(expected, AppleMusicWebViewConfig.APPLE_AUTH_DOMAINS.toSet())
    }

    @Test
    fun `buildSyncedAppleCookieEntries prioritizes authorize and mediaauth cookies into root domains`() {
        val sources = mapOf(
            "https://music.apple.com/" to "media-user-token=old_mut; itre=old_itre; other=ignored",
            "https://mediaauth.apple.com/" to "itspod=pod_99; itua=ua_1; pldfltcid=cid_1",
            "https://authorize.music.apple.com/" to "media-user-token=fresh_mut; itre=fresh_itre; pltvcid=tvcid_7",
        )
        val synced = AppleMusicWebViewConfig.buildSyncedAppleCookieEntries(sources)
        assertEquals(12, synced.size)

        val appleRoot = synced.filter { it.first == "https://apple.com/" }.map { it.second }
        val musicRoot = synced.filter { it.first == "https://music.apple.com/" }.map { it.second }
        assertEquals(6, appleRoot.size)
        assertEquals(6, musicRoot.size)

        assertTrue(appleRoot.any { it.startsWith("media-user-token=fresh_mut;") && it.contains("Domain=.apple.com") })
        assertTrue(appleRoot.any { it.startsWith("itre=fresh_itre;") && it.contains("Domain=.apple.com") })
        assertTrue(appleRoot.any { it.startsWith("itspod=pod_99;") && it.contains("Domain=.apple.com") })
        assertTrue(appleRoot.any { it.startsWith("itua=ua_1;") && it.contains("Domain=.apple.com") })
        assertTrue(appleRoot.any { it.startsWith("pldfltcid=cid_1;") && it.contains("Domain=.apple.com") })
        assertTrue(appleRoot.any { it.startsWith("pltvcid=tvcid_7;") && it.contains("Domain=.apple.com") })
        assertTrue(appleRoot.none { it.contains("other=ignored") })

        assertTrue(musicRoot.any { it.startsWith("media-user-token=fresh_mut;") && it.contains("Domain=.music.apple.com") })
        assertTrue(musicRoot.any { it.startsWith("pltvcid=tvcid_7;") && it.contains("Domain=.music.apple.com") })
    }

    @Test
    fun `isAppleLoginPageUrl accurately identifies Apple authentication pages`() {
        assertTrue(AppleMusicWebViewConfig.isAppleLoginPageUrl("https://idmsa.apple.com/appleauth/auth/signin"))
        assertTrue(AppleMusicWebViewConfig.isAppleLoginPageUrl("https://appleid.apple.com/auth/authorize"))
        assertTrue(AppleMusicWebViewConfig.isAppleLoginPageUrl("https://authorize.music.apple.com/woa/wa/authorize"))
        assertFalse(AppleMusicWebViewConfig.isAppleLoginPageUrl("https://music.apple.com/us/browse"))
        assertFalse(AppleMusicWebViewConfig.isAppleLoginPageUrl("https://music.apple.com/cn/song/123456"))
    }

    @Test
    fun `configureDrmWebView mobile mode uses MOBILE_CHROME_UA and disables multiple windows`() {
        val context = ApplicationProvider.getApplicationContext<PureDsfApplication>()
        val webView = WebView(context)
        try {
            AppleMusicWebViewConfig.configureDrmWebView(webView, desktopMode = false)
            assertEquals(AppleMusicWebViewConfig.MOBILE_CHROME_UA, webView.settings.userAgentString)
            assertFalse(webView.settings.javaScriptCanOpenWindowsAutomatically)
            assertFalse(webView.settings.supportMultipleWindows())
            assertTrue(webView.settings.domStorageEnabled)
            assertEquals(6, ApplePlaybackFailureType.entries.size)
        } finally {
            AppleMusicWebViewConfig.destroyWebViewSafely(webView)
        }
    }

    @Test
    fun `apple music login screen is strictly mobile-only without desktop mode switcher`() {
        composeRule.setContent {
            PureDsfTheme(darkTheme = false) {
                PlatformLoginScreen(
                    platform = MusicPlatform.APPLE_MUSIC,
                    libresodaLoginState = LibresodaLoginUiState(),
                    onRequestLibresodaQr = {},
                    onCheckLibresodaQr = {},
                    onBack = {},
                    onCompleteWithCookies = { _, _ -> },
                    initialAppleStorefront = "us",
                )
            }
        }
        composeRule.waitForIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        composeRule.onNodeWithText("手机版网页登录").assertIsDisplayed()
        composeRule.onNodeWithText("电脑桌面版 (推荐)").assertDoesNotExist()
        composeRule.onNodeWithTag("apple_storefront_chip_us").assertIsDisplayed()
    }

    @Test
    fun `apple music js bridge methods are annotated with JavascriptInterface and kept by proguard`() {
        val bridgeClass = Class.forName("com.example.player.AppleMusicWebPlayer\$JsBridge")
        val annotatedNames = bridgeClass.declaredMethods
            .filter { it.isAnnotationPresent(android.webkit.JavascriptInterface::class.java) }
            .map { it.name }
            .toSet()

        assertTrue("onPlaybackTick must be @JavascriptInterface", "onPlaybackTick" in annotatedNames)
        assertTrue("onPlaybackEnded must be @JavascriptInterface", "onPlaybackEnded" in annotatedNames)
        assertTrue("onPlaybackFailure must be @JavascriptInterface", "onPlaybackFailure" in annotatedNames)
        assertTrue("onPlaybackError must be @JavascriptInterface", "onPlaybackError" in annotatedNames)

        val proguardFile = listOf(
            java.io.File("proguard-rules.pro"),
            java.io.File("app/proguard-rules.pro"),
        ).firstOrNull { it.exists() }
        assertTrue("proguard-rules.pro must exist", proguardFile != null)
        val rules = proguardFile!!.readText()
        assertTrue(rules.lineSequence().any { it.startsWith("-keepattributes") && it.contains("JavascriptInterface") })
        assertTrue(rules.contains("@android.webkit.JavascriptInterface"))
        assertTrue(rules.contains("AppleMusicWebPlayer\$JsBridge"))
    }
}
