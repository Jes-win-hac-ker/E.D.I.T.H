package com.nexwork.edith.ui.hud

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class HudRenderSmokeTest {
  @get:Rule val composeRule = createComposeRule()

  @Test
  fun compactHudCardDrawsOpaquePlatePixels() {
    composeRule.setContent {
      CompactHudCard(
        title = "RENDER",
        reveal = { 1f },
        accent = Color.Cyan,
        modifier = Modifier.size(320.dp, 44.dp),
      )
    }
    composeRule.waitForIdle()

    val image = composeRule.onNodeWithContentDescription("RENDER").captureToImage()
    assertTrue(image.width > 0 && image.height > 0)
    val pixels = image.toPixelMap()
    val center = pixels[image.width / 2, image.height / 2]
    assertTrue(center.alpha > 0f)
  }
}
