package com.nexwork.edith.ui.main

import org.junit.Assert.assertEquals
import org.junit.Test

class LandscapeOrientationFilterTest {

  @Test
  fun flatSurfaceWithSlightSidewaysTilt_neverEntersLandscape() {
    val filter = LandscapeOrientationFilter()
    // Nearly flat on desk (gz dominant, slight sideways tilt on gx)
    assertEquals(0f, filter.onGravitySample(2.2f, 0.3f, 9.5f, 0L))
    assertEquals(0f, filter.onGravitySample(2.2f, 0.3f, 9.5f, 1000L))
    assertEquals(0f, filter.onGravitySample(2.2f, 0.3f, 9.5f, 5000L))
  }

  @Test
  fun briefSidewaysTiltWhileSettingDown_isDebounced() {
    val filter = LandscapeOrientationFilter(enterLandscapeHoldMs = 450L)
    // Brief upright sideways tilt for 300ms
    assertEquals(0f, filter.onGravitySample(9.2f, 0.5f, 3.0f, 100L))
    assertEquals(0f, filter.onGravitySample(9.2f, 0.5f, 3.0f, 400L))
    // Phone lands flat on table
    assertEquals(0f, filter.onGravitySample(0.4f, 0.2f, 9.8f, 450L))
    assertEquals(0f, filter.onGravitySample(0.4f, 0.2f, 9.8f, 2000L))
  }

  @Test
  fun sustainedUprightLandscape_activatesAndFlatReturnsToPortrait() {
    val filter = LandscapeOrientationFilter(enterLandscapeHoldMs = 450L, flatReturnHoldMs = 600L)
    // Hold upright landscape left (+gx)
    assertEquals(0f, filter.onGravitySample(9.5f, 0.4f, 2.0f, 0L))
    assertEquals(0f, filter.onGravitySample(9.5f, 0.4f, 2.0f, 449L))
    assertEquals(90f, filter.onGravitySample(9.5f, 0.4f, 2.0f, 450L))

    // Lay flat on desk -> returns to portrait after 600ms
    assertEquals(90f, filter.onGravitySample(0.3f, 0.2f, 9.8f, 1000L))
    assertEquals(90f, filter.onGravitySample(0.3f, 0.2f, 9.8f, 1599L))
    assertEquals(0f, filter.onGravitySample(0.3f, 0.2f, 9.8f, 1600L))
  }

  @Test
  fun uprightLandscapeRight_returnsNegative90() {
    val filter = LandscapeOrientationFilter(enterLandscapeHoldMs = 450L)
    assertEquals(0f, filter.onGravitySample(-9.5f, 0.2f, 2.0f, 0L))
    assertEquals(-90f, filter.onGravitySample(-9.5f, 0.2f, 2.0f, 500L))
  }
}
