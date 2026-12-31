package com.example

import android.content.Intent
import android.media.AudioManager
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.DsfTrackEntity
import com.example.data.MusicPlatform
import com.example.data.OnlineTrackItem
import com.example.data.PlatformAccountSession
import com.example.data.ResolvedStreamInfo
import com.example.data.StreamingPlatformRepository
import com.example.data.VipSwitchCandidate
import com.example.data.VipSwitchPromptState
import com.example.ui.VipSwitchPromptDialog
import com.example.ui.screens.PlatformsScreen
import com.example.ui.theme.PureDsfTheme
import org.json.JSONObject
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
class VipDetectionAndSwitchTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `vip info parsers extract membership tiers across all five platforms`() {
        val nowMs = 1_800_000_000_000L

        // NetEase Black Vinyl VIP V5
        val neVipJson = JSONObject(
            """
            {
              "data": {
                "now": $nowMs,
                "redVipLevel": 5,
                "associator": { "vipCode": 100, "expireTime": ${nowMs + 86_400_000L} },
                "vipLevelName": "黑胶VIP"
              }
            }
            """.trimIndent(),
        )
        val neInfo = StreamingPlatformRepository.parseNeteaseVipInfo(neVipJson, null, nowMs)
        assertTrue(neInfo.isVip)
        assertEquals("黑胶VIP V5会员", neInfo.vipLevelLabel)

        // Expired NetEase falls back to non-VIP
        val neExpiredJson = JSONObject(
            """
            {
              "data": {
                "now": $nowMs,
                "redVipLevel": 3,
                "associator": { "vipCode": 100, "expireTime": ${nowMs - 10_000L} }
              }
            }
            """.trimIndent(),
        )
        val neExpired = StreamingPlatformRepository.parseNeteaseVipInfo(neExpiredJson, null, nowMs)
        assertFalse(neExpired.isVip)

        // QQ Music Green Diamond V6
        val qqMusicu = JSONObject(
            """
            {
              "vip": { "data": { "is_vip": 1, "greenvip": 1, "vip_level": 6 } },
              "user": { "data": { "nickname": "QQ测试用户" } }
            }
            """.trimIndent(),
        )
        val (qqInfo, qqNick) = StreamingPlatformRepository.parseQqVipInfo(qqMusicu, null)
        assertTrue(qqInfo.isVip)
        assertEquals("绿钻豪华版 V6会员", qqInfo.vipLevelLabel)
        assertEquals("QQ测试用户", qqNick)

        // Kugou Luxury VIP V4
        val kugouJson = JSONObject(
            """
            {
              "data": {
                "nickname": "酷狗乐迷",
                "is_vip": 1,
                "vip_level": 4,
                "pic": "http://imge.kugou.com/avatar.jpg"
              }
            }
            """.trimIndent(),
        )
        val (kgInfo, kgNick, kgAvatar) = StreamingPlatformRepository.parseKugouVipInfo(kugouJson, null)
        assertTrue(kgInfo.isVip)
        assertEquals("豪华VIP V4会员", kgInfo.vipLevelLabel)
        assertEquals("酷狗乐迷", kgNick)
        assertEquals("https://imge.kugou.com/avatar.jpg", kgAvatar)

        // Apple Music active subscription
        val appleJson = JSONObject(
            """
            {
              "meta": { "subscription": { "active": true } }
            }
            """.trimIndent(),
        )
        val appleInfo = StreamingPlatformRepository.parseAppleVipInfo(appleJson)
        assertTrue(appleInfo.isVip)
        assertEquals("Apple Music会员", appleInfo.vipLevelLabel)

        // Soda / Libresoda VIP V2
        val sodaJson = JSONObject(
            """
            {
              "data": {
                "nickname": "汽水听众",
                "is_vip": true,
                "vip_level": 2
              }
            }
            """.trimIndent(),
        )
        val (sodaInfo, sodaNick, _) = StreamingPlatformRepository.parseLibresodaVipInfo(sodaJson)
        assertTrue(sodaInfo.isVip)
        assertEquals("汽水VIP V2会员", sodaInfo.vipLevelLabel)
        assertEquals("汽水听众", sodaNick)

        // Badge formatting normalizes to "已开通**会员"
        val formattedSession = PlatformAccountSession(
            platform = MusicPlatform.NETEASE,
            isLoggedIn = true,
            isVip = true,
            vipLevelLabel = "黑胶VIP V5",
        )
        assertEquals("已开通黑胶VIP V5会员", formattedSession.formatVipBadgeText())

        val nonVipSession = PlatformAccountSession(
            platform = MusicPlatform.QQ_MUSIC,
            isLoggedIn = true,
            isVip = false,
            vipLevelLabel = "",
        )
        assertNull(nonVipSession.formatVipBadgeText())
        assertEquals("未开通会员", nonVipSession.vipStatusSummaryText())
    }

    @Test
    fun `track match scoring accepts cross platform matches and rejects karaoke versions`() {
        val exactMatch = OnlineTrackItem(
            id = "qq_1",
            platform = MusicPlatform.QQ_MUSIC,
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            coverUrl = null,
            durationMs = 269_000L,
            streamUrl = "",
            platformUri = "platform://qq_music/qq_1",
        )
        val karaokeMatch = OnlineTrackItem(
            id = "qq_2",
            platform = MusicPlatform.QQ_MUSIC,
            title = "晴天 (伴奏)",
            artist = "周杰伦",
            album = "叶惠美",
            coverUrl = null,
            durationMs = 269_000L,
            streamUrl = "",
            platformUri = "platform://qq_music/qq_2",
        )
        val unrelatedMatch = OnlineTrackItem(
            id = "qq_3",
            platform = MusicPlatform.QQ_MUSIC,
            title = "七里香",
            artist = "周杰伦",
            album = "七里香",
            coverUrl = null,
            durationMs = 299_000L,
            streamUrl = "",
            platformUri = "platform://qq_music/qq_3",
        )

        val exactScore = StreamingPlatformRepository.scoreTrackMatch("晴天", "周杰伦", exactMatch)
        assertTrue("Expected high score for exact match, got $exactScore", exactScore >= 90)
        assertEquals(0, StreamingPlatformRepository.scoreTrackMatch("晴天", "周杰伦", karaokeMatch))
        assertEquals(0, StreamingPlatformRepository.scoreTrackMatch("晴天", "周杰伦", unrelatedMatch))

        val studioExact = OnlineTrackItem(
            id = "qq_studio",
            platform = MusicPlatform.QQ_MUSIC,
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            coverUrl = null,
            durationMs = 269_000L,
            streamUrl = "",
            platformUri = "platform://qq_music/qq_studio",
        )
        val liveVersion = studioExact.copy(
            id = "qq_live",
            title = "晴天 (Live)",
            album = "地表最强世界巡回演唱会",
            durationMs = 310_000L,
        )
        val coverVersion = studioExact.copy(
            id = "qq_cover",
            title = "晴天 (女生版翻唱)",
            artist = "周杰伦",
            durationMs = 210_000L,
        )
        val wrongArtistSameTitle = studioExact.copy(
            id = "qq_wrong_artist",
            artist = "某翻唱网红",
            album = "翻唱合集",
            durationMs = 220_000L,
        )
        val shortSnippet = studioExact.copy(
            id = "qq_snippet",
            durationMs = 28_000L,
        )
        val diffAlbumSameArtist = studioExact.copy(
            id = "qq_other_album",
            album = "热门精选集",
            durationMs = 268_000L,
        )

        val studioScore = StreamingPlatformRepository.scoreTrackMatch("晴天", "周杰伦", "叶惠美", 269_000L, studioExact)
        val diffAlbumScore = StreamingPlatformRepository.scoreTrackMatch("晴天", "周杰伦", "叶惠美", 269_000L, diffAlbumSameArtist)
        val liveScore = StreamingPlatformRepository.scoreTrackMatch("晴天", "周杰伦", "叶惠美", 269_000L, liveVersion)
        val coverScore = StreamingPlatformRepository.scoreTrackMatch("晴天", "周杰伦", "叶惠美", 269_000L, coverVersion)
        val wrongArtistScore = StreamingPlatformRepository.scoreTrackMatch("晴天", "周杰伦", "叶惠美", 269_000L, wrongArtistSameTitle)
        val snippetScore = StreamingPlatformRepository.scoreTrackMatch("晴天", "周杰伦", "叶惠美", 269_000L, shortSnippet)

        assertTrue("Exact studio + album + duration must beat different album ($studioScore vs $diffAlbumScore)", studioScore > diffAlbumScore)
        assertTrue("Exact studio must beat Live version ($studioScore vs $liveScore)", studioScore > liveScore)
        assertTrue("Studio must heavily beat derivative cover ($studioScore vs $coverScore)", coverScore < 60)
        assertTrue("Same-title different-artist song must be rejected ($wrongArtistScore)", wrongArtistScore < 60)
        assertTrue("Short snippet must score lower than full track ($snippetScore vs $studioScore)", snippetScore < studioScore)
    }

    @Test
    fun `platforms screen renders formatted vip tier badges and non vip labels`() {
        val sessions = mapOf(
            MusicPlatform.NETEASE to PlatformAccountSession(
                platform = MusicPlatform.NETEASE,
                isLoggedIn = true,
                displayName = "黑胶用户",
                isVip = true,
                vipLevelLabel = "黑胶VIP V5会员",
                syncedFavoriteCount = 3,
            ),
            MusicPlatform.QQ_MUSIC to PlatformAccountSession(
                platform = MusicPlatform.QQ_MUSIC,
                isLoggedIn = true,
                displayName = "普通用户",
                isVip = false,
                vipLevelLabel = "",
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
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("已连接 2/5 · 会员 1 · 启用 5/5 音源").assertIsDisplayed()
        composeRule.onNodeWithTag("platform_vip_badge_netease", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("已开通黑胶VIP V5会员", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("platform_vip_badge_qq_music", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("未开通会员", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `vip switch prompt dialog renders candidates countdown and triggers user actions`() {
        val original = OnlineTrackItem(
            id = "123",
            platform = MusicPlatform.NETEASE,
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            coverUrl = null,
            durationMs = 269_000L,
            streamUrl = "",
            platformUri = "platform://netease/123",
        ).toPlayableTrackEntity()
        val cand0 = VipSwitchCandidate(
            track = OnlineTrackItem(
                id = "qq_100",
                platform = MusicPlatform.QQ_MUSIC,
                title = "晴天",
                artist = "周杰伦",
                album = "叶惠美",
                coverUrl = "https://example.com/cover1.jpg",
                durationMs = 269_000L,
                streamUrl = "https://example.com/qq.flac",
                platformUri = "platform://qq_music/qq_100",
            ),
            streamInfo = ResolvedStreamInfo(
                url = "https://example.com/qq.flac",
                qualityLabel = "QQ音乐 · SQ 无损 FLAC",
                sourcePlatform = MusicPlatform.QQ_MUSIC,
            ),
            vipBadgeText = "已开通绿钻豪华版 V6会员",
            qualityLabel = "QQ音乐 · SQ 无损 FLAC",
            matchScore = 100,
        )
        val cand1 = VipSwitchCandidate(
            track = OnlineTrackItem(
                id = "kg_200",
                platform = MusicPlatform.KUGOU,
                title = "晴天",
                artist = "周杰伦",
                album = "叶惠美",
                coverUrl = "https://example.com/cover2.jpg",
                durationMs = 269_000L,
                streamUrl = "https://example.com/kg.mp3",
                platformUri = "platform://kugou/kg_200",
            ),
            streamInfo = ResolvedStreamInfo(
                url = "https://example.com/kg.mp3",
                qualityLabel = "酷狗音乐 · 高品质 MP3 320kbps",
                sourcePlatform = MusicPlatform.KUGOU,
            ),
            vipBadgeText = "已开通豪华VIP V4会员",
            qualityLabel = "酷狗音乐 · 高品质 MP3 320kbps",
            matchScore = 95,
        )

        var selectedIdx = 0
        var confirmedIdx = -1
        var cancelledPlayTrial: Boolean? = null

        val prompt = VipSwitchPromptState(
            promptId = 1L,
            originalTrack = original,
            reasonText = "「晴天」在网易云音乐仅支持 VIP 试听",
            candidates = listOf(cand0, cand1),
            selectedIndex = 0,
            secondsRemaining = 5,
            fallbackTrialStream = ResolvedStreamInfo(url = "https://example.com/trial.mp3", isTrialPreview = true),
        )

        composeRule.setContent {
            PureDsfTheme(darkTheme = false) {
                VipSwitchPromptDialog(
                    prompt = prompt,
                    onSelectCandidate = { selectedIdx = it },
                    onConfirm = { confirmedIdx = it },
                    onCancel = { cancelledPlayTrial = it },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("vip_switch_prompt_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("5秒后自动切换").assertIsDisplayed()
        composeRule.onNodeWithText("已开通绿钻豪华版 V6会员").assertIsDisplayed()
        composeRule.onNodeWithText("已开通豪华VIP V4会员").assertIsDisplayed()
        composeRule.onNodeWithTag("vip_switch_candidate_0").assertIsSelected()

        composeRule.onNodeWithTag("vip_switch_candidate_1").performClick()
        assertEquals(1, selectedIdx)

        composeRule.onNodeWithTag("vip_switch_confirm_button").performClick()
        assertEquals(0, confirmedIdx)

        composeRule.onNodeWithTag("vip_switch_trial_button").performClick()
        assertEquals(true, cancelledPlayTrial)

        composeRule.onNodeWithTag("vip_switch_cancel_button").performClick()
        assertEquals(false, cancelledPlayTrial)
    }

    @Test
    fun `qq music enhanced parser extracts nested vipinfo homepage lvinfo uin and gtk`() {
        val cookie = "p_uin=o0123456789; qm_keyst=Q_H_L_63k3N7xyz; ptcz=abc"
        assertEquals("123456789", StreamingPlatformRepository.extractQqUin(cookie))
        assertEquals(
            "987654321",
            StreamingPlatformRepository.extractQqUin("wxuin=o0987654321; musickey=abc"),
        )
        val gtk = StreamingPlatformRepository.computeQqGtk(cookie)
        assertTrue("Expected computed g_tk hash to differ from default 5381", gtk != 5381 && gtk >= 0)

        val nestedMusicu = JSONObject(
            """
            {
              "base": {
                "data": {
                  "vipinfo": {
                    "vip": true,
                    "greenvip": "1",
                    "green_level": 7
                  },
                  "nick": "绿钻嵌套用户"
                }
              }
            }
            """.trimIndent(),
        )
        val (nestedVip, nestedNick) = StreamingPlatformRepository.parseQqVipInfo(nestedMusicu, null)
        assertTrue(nestedVip.isVip)
        assertEquals("绿钻豪华版 V7会员", nestedVip.vipLevelLabel)
        assertEquals("绿钻嵌套用户", nestedNick)

        val homepageJson = JSONObject(
            """
            {
              "data": {
                "creator": {
                  "nick": "主页歌手",
                  "headpic": "http://y.qq.com/avatar.jpg",
                  "lvinfo": [
                    { "iconurl": "https://y.qq.com/mediastyle/y/img/svip_v8.png" }
                  ]
                }
              }
            }
            """.trimIndent(),
        )
        val (homepageVip, homepageNick) = StreamingPlatformRepository.parseQqVipInfo(null, null, homepageJson)
        assertTrue(homepageVip.isVip)
        assertTrue(homepageVip.vipLevelLabel.contains("超级会员") || homepageVip.vipLevelLabel.contains("VIP"))
        assertEquals("主页歌手", homepageNick)
    }

    @Test
    fun `becoming noisy broadcast immediately pauses active playback engine`() {
        val app = ApplicationProvider.getApplicationContext<PureDsfApplication>()
        val engine = app.container.playerEngine

        // Simulate playing state on engine internals to verify broadcast/handler path
        val stateField = engine::class.java.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val mutableState = stateField.get(engine) as kotlinx.coroutines.flow.MutableStateFlow<com.example.player.PlayerUiState>
        val pausedField = engine::class.java.getDeclaredField("isPausedFlag").apply { isAccessible = true }
        val pausedFlag = pausedField.get(engine) as java.util.concurrent.atomic.AtomicBoolean

        val track = OnlineTrackItem(
            id = "qq_test_1",
            platform = MusicPlatform.QQ_MUSIC,
            title = "测试暂停曲目",
            artist = "测试歌手",
            album = "测试专辑",
            coverUrl = null,
            durationMs = 180_000L,
            streamUrl = "https://example.com/test.mp3",
            platformUri = "platform://qq_music/qq_test_1",
        ).toPlayableTrackEntity()

        pausedFlag.set(false)
        mutableState.value = mutableState.value.copy(
            queue = listOf(track),
            currentIndex = 0,
            currentTrack = track,
            isPlaying = true,
        )
        assertTrue(engine.state.value.isPlaying)

        app.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        assertFalse("Playback must pause immediately on ACTION_AUDIO_BECOMING_NOISY", engine.state.value.isPlaying)
        assertTrue("Internal pause flag must be set immediately", pausedFlag.get())
    }

    @Test
    fun `qq music parser rejects non vip expired and gray icon false positives`() {
        val nowSec = 1_800_000_000L

        // Historical level / vip_name with explicit inactive flags must NOT show as VIP
        val nonVipHistorical = JSONObject(
            """
            {
              "vip": {
                "code": 0,
                "data": {
                  "is_vip": 0,
                  "greenvip": 0,
                  "green_level": 3,
                  "level": 7,
                  "vip_name": "绿钻豪华版"
                }
              }
            }
            """.trimIndent(),
        )
        val (nonVipInfo, _) = StreamingPlatformRepository.parseQqVipInfo(nonVipHistorical, null, null, nowSec)
        assertFalse("Non-VIP user with historical green_level and vip_name must not be VIP", nonVipInfo.isVip)

        // Active flag with expired end timestamp must NOT show as VIP
        val expiredVip = JSONObject(
            """
            {
              "vip": {
                "code": 0,
                "data": {
                  "is_vip": 1,
                  "greenvip": 1,
                  "vip_level": 5,
                  "end_time": ${nowSec - 3600L}
                }
              }
            }
            """.trimIndent(),
        )
        val (expiredInfo, _) = StreamingPlatformRepository.parseQqVipInfo(expiredVip, null, null, nowSec)
        assertFalse("Expired QQ VIP must not be marked active", expiredInfo.isVip)

        // Free user with only account level must NOT show as VIP
        val freeAccount = JSONObject(
            """
            {
              "user": {
                "code": 0,
                "data": {
                  "level": 5,
                  "nickname": "普通听众"
                }
              }
            }
            """.trimIndent(),
        )
        val (freeInfo, freeNick) = StreamingPlatformRepository.parseQqVipInfo(freeAccount, null, null, nowSec)
        assertFalse("Free user with only account level must not be VIP", freeInfo.isVip)
        assertEquals("普通听众", freeNick)

        // Gray/unlit lvinfo icon URL must NOT show as VIP
        val grayIconHomepage = JSONObject(
            """
            {
              "data": {
                "creator": {
                  "nick": "未开通用户",
                  "lvinfo": [
                    { "iconurl": "https://y.qq.com/mediastyle/y/img/svip_gray_v5.png" }
                  ]
                }
              }
            }
            """.trimIndent(),
        )
        val (grayIconInfo, _) = StreamingPlatformRepository.parseQqVipInfo(null, null, grayIconHomepage, nowSec)
        assertFalse("Gray/unlit lvinfo icon must not be treated as active VIP", grayIconInfo.isVip)

        // Non-zero sub-response code must be ignored
        val errorSub = JSONObject(
            """
            {
              "vip": {
                "code": 1000,
                "data": { "is_vip": 1, "greenvip": 1, "vip_level": 8 }
              }
            }
            """.trimIndent(),
        )
        val (errorInfo, _) = StreamingPlatformRepository.parseQqVipInfo(errorSub, null, null, nowSec)
        assertFalse("Sub-response with non-zero code must be ignored", errorInfo.isVip)
    }

    @Test
    fun `online search ui state defaults support infinite pagination`() {
        val state = com.example.ui.OnlineSearchUiState()
        assertEquals(1, state.currentPage)
        assertFalse(state.isLoadingMore)
        assertTrue(state.hasMoreResults)
        assertEquals("netease_cloud_disk", com.example.ui.PureDsfViewModel.NETEASE_CLOUD_CARD_ID)
    }
}

