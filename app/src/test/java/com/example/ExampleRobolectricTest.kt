package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
}
