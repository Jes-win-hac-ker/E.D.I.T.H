package com.nexwork.edith.ui.hud

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsCardInteractionTest {
  @get:Rule val composeRule = createComposeRule()

  @Test
  fun labeledCardClickInvokesCallback() {
    var clicks = 0
    composeRule.setContent {
      CompactHudCard(
        title = "ACCENT",
        eyebrow = "NODE",
        badge = "ACTIVE",
        reveal = { 1f },
        accent = Color.Cyan,
        modifier = Modifier.size(320.dp, 44.dp),
        onClick = { clicks++ },
      )
    }
    val card = composeRule.onNodeWithContentDescription("NODE, ACCENT, ACTIVE")
    card.assertIsDisplayed()
    card.performClick()
    composeRule.runOnIdle { assertEquals(1, clicks) }
  }

  @Test
  fun disabledCardAnnouncesStateAndBlocksClick() {
    var clicks = 0
    composeRule.setContent {
      CompactHudCard(
        title = "MONET",
        reveal = { 1f },
        accent = Color.Cyan,
        enabled = false,
        modifier = Modifier.size(320.dp, 44.dp),
        onClick = { clicks++ },
      )
    }
    val card = composeRule.onNodeWithContentDescription("MONET")
    card.assertIsDisplayed()
    card.assertIsNotEnabled()
    card.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Disabled"))
    card.performClick()
    composeRule.runOnIdle { assertEquals(0, clicks) }
  }

  @Test
  fun focusedCardAnnouncesSelected() {
    composeRule.setContent {
      CompactHudCard(
        title = "ICE CYAN",
        reveal = { 1f },
        accent = Color.Cyan,
        focused = true,
        modifier = Modifier.size(320.dp, 44.dp),
        onClick = {},
      )
    }
    composeRule.onNodeWithContentDescription("ICE CYAN")
      .assertIsDisplayed()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected"))
  }
}
