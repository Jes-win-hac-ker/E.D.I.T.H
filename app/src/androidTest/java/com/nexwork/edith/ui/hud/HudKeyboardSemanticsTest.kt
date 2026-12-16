package com.nexwork.edith.ui.hud

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HudKeyboardSemanticsTest {
  @get:Rule val composeRule = createComposeRule()

  private fun setKeyboard(
    query: String = "",
    onAppend: (String) -> Unit = {},
    onBackspace: () -> Unit = {},
    onClearQuery: () -> Unit = {},
  ) {
    composeRule.setContent {
      HudKeyboard(
        visible = true,
        query = query,
        matchCount = 0,
        onAppend = onAppend,
        onBackspace = onBackspace,
        onClearQuery = onClearQuery,
        onCommandChip = {},
        onSubmit = {},
        onHideKeyboard = {},
        onSwitchToSystemIme = {},
      )
    }
    composeRule.waitForIdle()
  }

  @Test
  fun keycapExposesLabelAndTypesCharacter() {
    var appended: String? = null
    setKeyboard(onAppend = { appended = it })

    composeRule.onNodeWithContentDescription("Q")
      .assertExists()
      .performSemanticsAction(SemanticsActions.OnClick)

    composeRule.runOnIdle { assertEquals("q", appended) }
  }

  @Test
  fun backspaceExposesLabelAndDeletesCharacter() {
    var deleted = 0
    setKeyboard(query = "spotify", onBackspace = { deleted++ })

    composeRule.onNodeWithContentDescription("Backspace")
      .assertExists()
      .performSemanticsAction(SemanticsActions.OnClick)

    composeRule.runOnIdle { assertEquals(1, deleted) }
  }
}
