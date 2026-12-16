package com.nexwork.edith.ui.layout

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherResponsiveTest {
  @Test
  fun gutterAdaptsAcrossWidthClasses() {
    assertEquals(12.dp, LauncherResponsive.horizontalGutter(320.dp))
    assertEquals(12.dp, LauncherResponsive.horizontalGutter(339.dp))
    assertEquals(18.dp, LauncherResponsive.horizontalGutter(360.dp))
    assertEquals(18.dp, LauncherResponsive.horizontalGutter(480.dp))
    assertEquals(32.dp, LauncherResponsive.horizontalGutter(800.dp))
  }

  @Test
  fun contentWidthStaysWithinMaxOnLargeScreens() {
    assertEquals(296.dp, LauncherResponsive.contentWidth(320.dp))
    assertEquals(324.dp, LauncherResponsive.contentWidth(360.dp))
    assertEquals(520.dp, LauncherResponsive.contentWidth(800.dp))
    assertEquals(520.dp, LauncherResponsive.contentWidth(1200.dp))
    assertTrue(LauncherResponsive.contentWidth(320.dp) > 0.dp)
  }

  @Test
  fun verticalPlacementsClampOnShortAndTallScreens() {
    assertEquals(236f, LauncherResponsive.deckTopPadding(800.dp).value, 0.05f)
    assertEquals(236f, LauncherResponsive.deckTopPadding(1440.dp).value, 0.05f)
    assertEquals(188f, LauncherResponsive.deckTopPadding(480.dp).value, 0.05f)
    assertEquals(70f, LauncherResponsive.searchBarTopPadding(800.dp).value, 0.05f)
    assertEquals(56f, LauncherResponsive.searchBarTopPadding(480.dp).value, 0.05f)
    assertEquals(84f, LauncherResponsive.searchBarTopPadding(1200.dp).value, 0.05f)
  }

  @Test
  fun settingsContentWidthCapsOnTablets() {
    assertEquals(332.dp, LauncherResponsive.settingsContentWidth(360.dp, 14.dp))
    assertEquals(520.dp, LauncherResponsive.settingsContentWidth(800.dp, 14.dp))
  }
}
