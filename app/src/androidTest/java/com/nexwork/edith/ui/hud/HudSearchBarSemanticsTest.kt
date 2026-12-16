package com.nexwork.edith.ui.hud

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HudSearchBarSemanticsTest {
  @get:Rule val composeRule = createComposeRule()

  @Test
  fun searchFieldAndClearControlAreLabeledAndClearWorks() {
    var latestQuery: String? = null
    composeRule.setContent {
      HudSearchBar(
        isOpen = true,
        searchQuery = "spot",
        onSearchQueryChange = { latestQuery = it },
        onDismiss = {},
        apps = emptyList(),
        onLaunchApp = {},
        useSystemIme = false,
      )
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithContentDescription("Search apps and commands").assertExists()
    composeRule.onNodeWithContentDescription("Clear search")
      .assertExists()
      .performClick()

    composeRule.runOnIdle { assertEquals("", latestQuery) }
  }
}
