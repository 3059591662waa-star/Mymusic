package com.example

import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.DsfTrackEntity
import com.example.data.MusicPlatform
import com.example.data.OnlineTrackItem
import com.example.data.PlaybackQueueStore
import com.example.data.StreamingPlatformRepository
import com.example.player.AppleAutoFillRateLimiter
import com.example.player.AppleLoginPageDetector
import com.example.share.TrackShareHelper
import com.example.ui.AppUpdatePromptDialog
import com.example.ui.theme.PureDsfTheme
import com.example.update.RemoteApkRelease
import com.example.update.UpdateDownloadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-420dpi")
class PersistenceAndShareTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleTrack(
        uriString: String,
        title: String,
        platformSource: String? = null,
        platformTrackId: String? = null,
    ) = DsfTrackEntity(
        uriString = uriString,
        fileName = "$title.flac",
        title = title,
        artist = "周杰伦",
        album = "范特西",
        genre = "Pop",
        year = "2001",
        trackNumber = 1,
        durationMs = 240_000L,
        fileSizeBytes = 10_000_000L,
        dsdRateLabel = "FLAC",
        samplingFrequencyHz = 44_100,
        channelCount = 2,
        channelLabel = "Stereo",
        bitsPerSample = 16,
        blockSizePerChannel = 0,
        sampleCountPerChannel = 0L,
        dataOffset = 0L,
        dataByteSize = 0L,
        id3Version = null,
        artworkPath = null,
        isFavorite = false,
        isDsd = false,
        containerFormat = "FLAC",
        platformSource = platformSource,
        platformTrackId = platformTrackId,
    )

    @Test
    fun `playback queue store persists queue and strips stale apple drm urls`() {
        val context = ApplicationProvider.getApplicationContext<PureDsfApplication>()
        val store = PlaybackQueueStore(context)
        store.clear()

        val appleStale = sampleTrack(
            uriString = "https://audio-ssl.itunes.apple.com/stale-session-token.m4a",
            title = "七里香",
            platformSource = MusicPlatform.APPLE_MUSIC.name,
            platformTrackId = "123456789",
        )
        val localTrack = sampleTrack(
            uriString = "file:///storage/emulated/0/Music/test.flac",
            title = "晴天",
        )
        val neteaseStale = sampleTrack(
            uriString = "applemusic-drm://998877",
            title = "稻香",
            platformSource = MusicPlatform.APPLE_MUSIC.name,
            platformTrackId = "998877",
        )

        store.save(listOf(appleStale, localTrack, neteaseStale), currentIndex = 1, positionMs = 42_500L)
        val restored = store.load()
        assertNotNull(restored)
        assertEquals(3, restored!!.tracks.size)
        assertEquals(1, restored.currentIndex)
        assertEquals(42_500L, restored.positionMs)
        assertEquals("platform://apple/123456789", restored.tracks[0].uriString)
        assertEquals("file:///storage/emulated/0/Music/test.flac", restored.tracks[1].uriString)
        assertEquals("platform://apple/998877", restored.tracks[2].uriString)

        store.clear()
        assertEquals(null, store.load())
    }

    @Test
    fun `apple login detector and rate limiter guard auto fill strictly`() {
        assertTrue(AppleLoginPageDetector.isAppleLoginUrl("https://idmsa.apple.com/appleauth/auth/signin"))
        assertTrue(AppleLoginPageDetector.isAppleLoginUrl("https://music.apple.com/account/sign-in"))
        assertFalse(AppleLoginPageDetector.isAppleLoginUrl("https://music.apple.com/cn/song/12345"))
        assertTrue(AppleLoginPageDetector.isTwoFactorText("请输入双重认证验证码"))
        assertTrue(AppleLoginPageDetector.isOrdinaryPlaybackFailure("Apple Music 仅返回 30 秒试听流"))
        assertFalse(AppleLoginPageDetector.isOrdinaryPlaybackFailure("Unauthorized 401"))

        var now = 1_000L
        val limiter = AppleAutoFillRateLimiter(cooldownMs = 60_000L, maxAttemptsPerSession = 2) { now }
        assertTrue(limiter.tryAcquire())
        assertFalse(limiter.tryAcquire()) // within cooldown
        now += 61_000L
        assertTrue(limiter.tryAcquire())
        now += 61_000L
        assertFalse(limiter.tryAcquire()) // max attempts reached
        limiter.reset()
        assertTrue(limiter.tryAcquire())
    }

    @Test
    fun `buildLikedFavoriteEntities deduplicates and preserves platform order`() {
        val items = listOf(
            OnlineTrackItem(
                id = "101",
                platform = MusicPlatform.NETEASE,
                title = "夜曲",
                artist = "周杰伦",
                album = "十一月的萧邦",
                coverUrl = null,
                durationMs = 226_000L,
                streamUrl = "",
                platformUri = "platform://netease/101",
            ),
            OnlineTrackItem(
                id = "101",
                platform = MusicPlatform.NETEASE,
                title = "夜曲",
                artist = "周杰伦",
                album = "十一月的萧邦",
                coverUrl = null,
                durationMs = 226_000L,
                streamUrl = "",
                platformUri = "platform://netease/101",
            ),
            OnlineTrackItem(
                id = "202",
                platform = MusicPlatform.QQ_MUSIC,
                title = "发如雪",
                artist = "周杰伦",
                album = "十一月的萧邦",
                coverUrl = null,
                durationMs = 299_000L,
                streamUrl = "",
                platformUri = "platform://qq_music/202",
            ),
        )

        val entities = StreamingPlatformRepository.buildLikedFavoriteEntities(items, baseTimestampMs = 10_000L)
        assertEquals(2, entities.size)
        assertEquals("NETEASE:101", entities[0].idKey)
        assertEquals("QQ_MUSIC:202", entities[1].idKey)
        assertTrue(entities[0].addedAtMs > entities[1].addedAtMs)
    }

    @Test
    fun `share intent attaches audio uri, text, clipData, and read permission flag`() {
        val uri = Uri.parse("content://com.example.fileprovider/shared_audio_cache/song.flac")
        val intent = TrackShareHelper.buildShareAudioIntent(
            audioUri = uri,
            mimeType = "audio/flac",
            subject = "分享歌曲：夜曲",
            shareText = "我在「我的音乐」正在收听：夜曲 - 周杰伦",
            targetPackage = "com.tencent.mm",
        )
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("audio/flac", intent.type)
        assertEquals(uri, intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals("我在「我的音乐」正在收听：夜曲 - 周杰伦", intent.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("com.tencent.mm", intent.`package`)
        assertNotNull(intent.clipData)
        assertEquals(uri, intent.clipData!!.getItemAt(0).uri)
        assertTrue((intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
    }

    @Test
    fun `app update prompt dialog displays release details and triggers confirm or dismiss`() {
        var confirmed = false
        var dismissed = false
        val release = RemoteApkRelease(
            versionName = "2.5.0",
            fileName = "app-release-v2.5.0.apk",
            downloadUrl = "https://github.com/example/repo/releases/download/v2.5.0/app-release.apk",
            releaseNotes = "新增播放队列持久化与音频分享功能",
        )
        composeRule.setContent {
            PureDsfTheme(darkTheme = false) {
                AppUpdatePromptDialog(
                    currentVersion = "2.4.0",
                    remoteRelease = release,
                    downloadState = UpdateDownloadState.Idle,
                    onConfirmUpdate = { confirmed = true },
                    onRetryInstall = {},
                    onOpenUnknownSourceSettings = {},
                    onDismiss = { dismissed = true },
                )
            }
        }
        composeRule.waitForIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        composeRule.onNodeWithTag("app_update_prompt_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("发现新版本 v2.5.0").assertIsDisplayed()
        composeRule.onNodeWithTag("app_update_confirm_button").performClick()
        assertTrue(confirmed)

        composeRule.onNodeWithTag("app_update_dismiss_button").performClick()
        assertTrue(dismissed)
    }
}
