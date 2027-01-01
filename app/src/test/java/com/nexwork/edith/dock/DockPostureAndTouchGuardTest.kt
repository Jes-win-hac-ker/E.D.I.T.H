package com.nexwork.edith.dock

import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockPostureAndTouchGuardTest {

  @Test
  fun classify_detectsFlatPhone() {
    val result = DockPostureDetector.classify(0.1f, 0.2f, 9.8f, DockPosture.UPRIGHT)
    assertEquals(DockPosture.FLAT, result)
  }

  @Test
  fun classify_detectsNegativeFlatFaceDown() {
    val result = DockPostureDetector.classify(0.0f, 0.0f, -9.8f, DockPosture.UPRIGHT)
    assertEquals(DockPosture.FLAT, result)
  }

  @Test
  fun classify_detectsUprightLandscapeStand() {
    val result = DockPostureDetector.classify(9.8f, 0.1f, 0.5f, DockPosture.FLAT)
    assertEquals(DockPosture.UPRIGHT, result)
  }

  @Test
  fun classify_detectsUprightPortraitAndTiltedStand() {
    assertEquals(
      DockPosture.UPRIGHT,
      DockPostureDetector.classify(0.0f, 9.8f, 0.2f, DockPosture.FLAT),
    )
    // 45° stand -> |gz|/mag ≈ 0.707 <= 0.72 -> UPRIGHT
    assertEquals(
      DockPosture.UPRIGHT,
      DockPostureDetector.classify(6.93f, 0.0f, 6.93f, DockPosture.FLAT),
    )
  }

  @Test
  fun classify_retainsPreviousStateInsideHysteresisBand() {
    // |gz|/mag = 0.78 lies between 0.72 and 0.85
    assertEquals(
      DockPosture.FLAT,
      DockPostureDetector.classify(6.25f, 0.0f, 7.80f, DockPosture.FLAT),
    )
    assertEquals(
      DockPosture.UPRIGHT,
      DockPostureDetector.classify(6.25f, 0.0f, 7.80f, DockPosture.UPRIGHT),
    )
  }

  @Test
  fun classify_ignoresNearZeroGravity() {
    assertEquals(
      DockPosture.FLAT,
      DockPostureDetector.classify(0.0f, 0.0f, 0.0f, DockPosture.FLAT),
    )
    assertEquals(
      DockPosture.UPRIGHT,
      DockPostureDetector.classify(0.1f, 0.1f, 0.1f, DockPosture.UPRIGHT),
    )
  }

  @Test
  fun targetBrightness_respectsPostureTouchAndManualOverrides() {
    assertEquals(
      DockPostureDetector.FLAT_DIM_BRIGHTNESS,
      DockPostureDetector.targetBrightness(DockPosture.FLAT, manualDimOverride = null, touchUnlocked = false),
      0.0001f,
    )
    assertEquals(
      DockPostureDetector.FLAT_INTERACTIVE_BRIGHTNESS,
      DockPostureDetector.targetBrightness(DockPosture.FLAT, manualDimOverride = null, touchUnlocked = true),
      0.0001f,
    )
    assertEquals(
      WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
      DockPostureDetector.targetBrightness(DockPosture.UPRIGHT, manualDimOverride = null, touchUnlocked = false),
      0.0001f,
    )
    assertEquals(
      DockPostureDetector.FLAT_DIM_BRIGHTNESS,
      DockPostureDetector.targetBrightness(DockPosture.UPRIGHT, manualDimOverride = true, touchUnlocked = true),
      0.0001f,
    )
    assertEquals(
      WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE,
      DockPostureDetector.targetBrightness(DockPosture.FLAT, manualDimOverride = false, touchUnlocked = false),
      0.0001f,
    )
  }

  @Test
  fun touchGuard_doubleTapUnlocksExtendsExpiresAndLocks() {
    val guard = DockTouchGuard(unlockDurationMs = 15_000L)
    assertFalse(guard.isUnlocked(1_000L))

    assertTrue(guard.onDoubleTap(1_000L))
    assertTrue(guard.isUnlocked(1_000L))
    assertTrue(guard.isUnlocked(15_999L))
    assertFalse(guard.isUnlocked(16_000L))

    // Interaction extends deadline while unlocked.
    guard.onDoubleTap(20_000L)
    guard.onUserInteraction(30_000L)
    assertTrue(guard.isUnlocked(44_999L))
    assertFalse(guard.isUnlocked(45_000L))

    // Explicit lock re-arms immediately.
    guard.onDoubleTap(50_000L)
    assertTrue(guard.isUnlocked(51_000L))
    guard.lock()
    assertFalse(guard.isUnlocked(51_001L))
  }

  @Test
  fun buildBrailleRow_padsEmptyBaselineAndRendersFullPeak() {
    val cols = 6
    val emptyTop = buildBrailleRow(emptyList(), maxCols = cols, rowIdx = 0, totalRows = 2)
    val emptyBottom = buildBrailleRow(emptyList(), maxCols = cols, rowIdx = 1, totalRows = 2)
    assertEquals(cols, emptyTop.length)
    assertEquals(cols, emptyBottom.length)
    assertEquals("\u2800".repeat(cols), emptyTop)
    assertEquals("\u28C0".repeat(cols), emptyBottom)

    val full = List(cols * 2) { 100 }
    val fullTop = buildBrailleRow(full, maxCols = cols, rowIdx = 0, totalRows = 2)
    val fullBottom = buildBrailleRow(full, maxCols = cols, rowIdx = 1, totalRows = 2)
    assertEquals("\u28FF".repeat(cols), fullTop)
    assertEquals("\u28FF".repeat(cols), fullBottom)
  }

  @Test
  fun fmtTokensAndUsd_formatsCleanly() {
    assertEquals("42", fmtTokens(42L))
    assertEquals("18.6K", fmtTokens(18_600L))
    assertEquals("1.2M", fmtTokens(1_240_000L))
    assertEquals("1.0B", fmtTokens(1_020_000_000L))
    assertEquals("$0.00", fmtUsd(0.0))
    assertEquals("$4.35", fmtUsd(4.352))
  }

  @Test
  fun isLikelyAdMedia_detectsAdsAndIgnoresRegularMusic() {
    assertFalse(isLikelyAdMedia(null))
    assertFalse(
      isLikelyAdMedia(
        DockMediaInfo(
          status = "Playing",
          title = "Paparazzi (Dubstep)",
          artist = "Alximo - Topic",
          lengthSecs = 221.0,
          isAd = false,
        ),
      ),
    )
    assertTrue(
      isLikelyAdMedia(
        DockMediaInfo(
          status = "Playing",
          title = "Advertisement",
          artist = "",
          lengthSecs = 15.0,
          isAd = true,
        ),
      ),
    )
    assertTrue(
      isLikelyAdMedia(
        DockMediaInfo(
          status = "Playing",
          title = "YouTube",
          artist = "",
          lengthSecs = 15.0,
          isAd = false,
        ),
      ),
    )
    assertFalse(
      isLikelyAdMedia(
        DockMediaInfo(
          status = "Stopped",
          title = "Ad",
          isAd = true,
        ),
      ),
    )
  }
}
