package com.nexwork.edith.ui.hud

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HudDeckEmptyStateTest {
  @get:Rule val composeRule = createComposeRule()

  @Test
  fun emptyQueryShowsNoMatchPlate() {
    composeRule.setContent {
      HudCardDeck(
        isOpen = true,
        searchQuery = "zzzz",
        onDismiss = {},
        apps = emptyList(),
        onLaunchApp = {},
      )
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithContentDescription("NO MATCH", substring = true)
      .assertIsDisplayed()
  }

  @Test
  fun emptyBrowseGroupShowsNoAppsPlate() {
    composeRule.setContent {
      HudCardDeck(
        isOpen = true,
        searchQuery = "",
        onDismiss = {},
        apps = emptyList(),
        onLaunchApp = {},
        browse = true,
        browseGroup = "Media",
      )
    }
    composeRule.waitForIdle()
    composeRule.onNodeWithContentDescription("NO APPS", substring = true)
      .assertIsDisplayed()
  }
}
