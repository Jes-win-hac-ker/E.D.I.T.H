package com.nexwork.edith.ui.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdithMotionTest {
  @Test
  fun reducedMotionHonorsDisabledAnimatorScale() {
    assertTrue(EdithMotion.isReducedMotion(0f))
    assertTrue(EdithMotion.isReducedMotion(0.01f))
    assertFalse(EdithMotion.isReducedMotion(0.5f))
    assertFalse(EdithMotion.isReducedMotion(1f))
  }

  @Test
  fun pressScaleAppliesOnlyWhenPressedEnabledAndMotionAllowed() {
    assertEquals(EdithMotion.PRESS_SCALE, EdithMotion.pressTargetScale(pressed = true, enabled = true, reducedMotion = false), 0f)
    assertEquals(1f, EdithMotion.pressTargetScale(pressed = false, enabled = true, reducedMotion = false), 0f)
    assertEquals(1f, EdithMotion.pressTargetScale(pressed = true, enabled = false, reducedMotion = false), 0f)
    assertEquals(1f, EdithMotion.pressTargetScale(pressed = true, enabled = true, reducedMotion = true), 0f)
  }

  @Test
  fun sharpOutDeceleratesAndHitsEndpoints() {
    assertEquals(0f, EdithMotion.SharpOut.transform(0f), 0f)
    assertEquals(1f, EdithMotion.SharpOut.transform(1f), 0f)
    val mid = EdithMotion.SharpOut.transform(0.5f)
    assertTrue(mid > 0.5f)
    assertEquals(0.875f, mid, 0.0001f)
  }

  @Test
  fun motionBudgetStaysOrderedAndInRange() {
    assertTrue(EdithMotion.PRESS_DURATION_MS < EdithMotion.STATE_CHANGE_MS)
    assertTrue(EdithMotion.STATE_CHANGE_MS < EdithMotion.MENU_MS)
    assertTrue(EdithMotion.MENU_MS < EdithMotion.SCREEN_MS)
    assertTrue(EdithMotion.PRESS_SCALE in 0.97f..0.98f)
  }
}
