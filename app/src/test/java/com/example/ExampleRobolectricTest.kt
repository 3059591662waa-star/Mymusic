package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-420dpi")
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("我的音乐", appName)
  }

  @Test
  fun `main shell layout keeps content above mini player and bottom nav`() {
    composeTestRule.waitForIdle()

    val heroNode = composeTestRule.onNodeWithTag("hero_daily_recommend")
    val miniPlayerNode = composeTestRule.onNodeWithTag("mini_player_bar")
    val navHomeNode = composeTestRule.onNodeWithTag("nav_home")
    val navSearchNode = composeTestRule.onNodeWithTag("nav_search")
    val navMineNode = composeTestRule.onNodeWithTag("nav_mine")

    heroNode.assertIsDisplayed()
    miniPlayerNode.assertIsDisplayed()
    navHomeNode.assertIsDisplayed()
    navSearchNode.assertIsDisplayed()
    navMineNode.assertIsDisplayed()

    val heroBounds = heroNode.getUnclippedBoundsInRoot()
    val miniBounds = miniPlayerNode.getUnclippedBoundsInRoot()
    val navHomeBounds = navHomeNode.getUnclippedBoundsInRoot()

    assertTrue(
      "Expected hero card (${heroBounds.bottom}) to sit above mini player (${miniBounds.top})",
      heroBounds.bottom <= miniBounds.top,
    )
    assertTrue(
      "Expected mini player (${miniBounds.bottom}) to sit above bottom nav (${navHomeBounds.top})",
      miniBounds.bottom <= navHomeBounds.top,
    )
    assertTrue(
      "Expected bottom nav tab height (${navHomeBounds.bottom - navHomeBounds.top}) to stay compact",
      (navHomeBounds.bottom - navHomeBounds.top) < 120.dp,
    )

    navSearchNode.performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("search_query_input").assertIsDisplayed()

    navMineNode.performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mine_open_settings").assertIsDisplayed()
  }

  @Test
  fun `github update json parser and about screen work`() {
    val githubJson = """
      [
        {
          "tag_name": "v1.0.2",
          "published_at": "2026-12-01T10:00:00Z",
          "assets": [
            {
              "name": "Mymusic-v1.0.2-release.apk",
              "browser_download_url": "https://github.com/3059591662waa-star/Mymusic/releases/download/v1.0.2/Mymusic-v1.0.2-release.apk",
              "size": 12345678
            }
          ]
        },
        {
          "tag_name": "v1.2.0",
          "published_at": "2026-12-18T10:00:00Z",
          "assets": [
            {
              "name": "Mymusic-v1.2.0-debug.apk",
              "browser_download_url": "https://github.com/3059591662waa-star/Mymusic/releases/download/v1.2.0/Mymusic-v1.2.0-debug.apk",
              "size": 15000000
            },
            {
              "name": "Mymusic-v1.2.0-universal-release.apk",
              "browser_download_url": "https://github.com/3059591662waa-star/Mymusic/releases/download/v1.2.0/Mymusic-v1.2.0-universal-release.apk",
              "size": 14000000
            }
          ]
        }
      ]
    """.trimIndent()
    val bestGh = com.example.update.AppUpdateVersionUtils.parseGithubReleasesJson(githubJson)
    assertEquals("1.2.0", bestGh?.versionName)
    assertEquals("Mymusic-v1.2.0-universal-release.apk", bestGh?.fileName)

    val context = ApplicationProvider.getApplicationContext<Context>()
    val pkgVersion = com.example.update.AppUpdateManager(context).getInstalledPackageVersion()
    assertTrue(pkgVersion.versionName.isNotBlank())

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_mine").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mine_open_settings").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_lazy_list")
      .performScrollToNode(hasTestTag("settings_about_entry"))
    composeTestRule.onNodeWithTag("settings_about_entry").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("about_current_version_row").assertIsDisplayed()
    composeTestRule.onNodeWithTag("about_contact_us_row").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("about_contact_github_row").assertIsDisplayed()
    composeTestRule.onNodeWithText("Github项目:Mymusic").assertIsDisplayed()
    composeTestRule.onNodeWithTag("about_contact_qq_row").assertDoesNotExist()
    composeTestRule.onNodeWithText("QQ账号:3059591662").assertDoesNotExist()
    composeTestRule.onNodeWithTag("about_contact_close_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("about_version_update_row").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun `folded settings navigate to unified eq audio desktop lyrics color and cache screens`() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_mine").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("mine_open_settings").performClick()
    composeTestRule.waitForIdle()

    // 1. Unified Equalizer screen with collapsible groups
    composeTestRule.onNodeWithTag("settings_eoco_eq_entry").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("eoco_eq_master_switch").assertIsDisplayed()
    composeTestRule.onNodeWithTag("eoco_eq_reset_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("eoco_eq_presets_header").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("eoco_eq_preset_vocal_crystal").assertIsDisplayed()
    composeTestRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    composeTestRule.waitForIdle()

    // 2. Unified Audio settings screen with pure numeric controls & secondary DSD settings screen
    composeTestRule.onNodeWithTag("settings_audio_entry").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_reset_dsp").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_stereo_mode_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_buffer_mode_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_preamp_decrease").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_preamp_numeric_value").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_preamp_increase").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("audio_balance_numeric_value").assertIsDisplayed()
    composeTestRule.onNodeWithTag("audio_open_dsd_settings").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    // 2b. Dedicated un-collapsed DSD settings sub-screen with extended options
    composeTestRule.onNodeWithTag("dsd_target_sample_rate_section").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dsd_sample_rate_pcm_352_8").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dsd_lpf_cutoff_section").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dsd_fir_window_section").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dsd_fir_order_section").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dsd_fir_order_ultra").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("dsd_dc_blocker_switch").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dsd_de_emphasis_switch").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dsd_phase_invert_switch").assertIsDisplayed()
    composeTestRule.onNodeWithTag("dsd_settings_back_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("audio_settings_back_button").performClick()
    composeTestRule.waitForIdle()

    // 3. Hardware settings collapsible AudioFocus
    composeTestRule.onNodeWithTag("settings_hardware_entry").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_audio_focus_header").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_audio_focus_none").assertIsDisplayed()
    composeTestRule.onNodeWithTag("hardware_settings_back_button").performClick()
    composeTestRule.waitForIdle()

    // 4. Desktop lyrics folded sub-screen & custom color controls
    composeTestRule.onNodeWithTag("settings_desktop_lyrics_entry").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("desktop_lyrics_color_preview").assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_desktop_lyrics_color_section").assertIsDisplayed()
    composeTestRule.onNodeWithTag("desktop_lyrics_color_preset_青瓷").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("desktop_lyrics_settings_back_button").performClick()
    composeTestRule.waitForIdle()

    // 5. Appearance settings with custom RGB/HEX color controls
    composeTestRule.onNodeWithTag("settings_appearance_entry").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("appearance_bg_color_section").assertIsDisplayed()
    composeTestRule.onNodeWithTag("appearance_bg_hex_input").assertIsDisplayed()
    composeTestRule.onNodeWithTag("appearance_bg_hex_apply").assertIsDisplayed()
    composeTestRule.onNodeWithTag("appearance_settings_back_button").performClick()
    composeTestRule.waitForIdle()

    // 6. Selective cache management folded sub-screen
    composeTestRule.onNodeWithTag("settings_cache_entry").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("cache_category_audio_stream").assertIsDisplayed()
    composeTestRule.onNodeWithTag("cache_category_image_artwork").assertIsDisplayed()
    composeTestRule.onNodeWithTag("cache_category_lyrics_db").assertIsDisplayed()
    composeTestRule.onNodeWithTag("cache_category_update_packages").assertIsDisplayed()
    composeTestRule.onNodeWithTag("cache_category_other_temp").assertIsDisplayed()
    composeTestRule.onNodeWithTag("cache_clear_selected_button").assertIsDisplayed()
  }
}
