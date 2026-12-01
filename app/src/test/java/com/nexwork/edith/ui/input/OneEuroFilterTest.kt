package com.nexwork.edith.ui.input

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OneEuroFilterTest {

  @Test
  fun stationaryJitter_isAttenuatedMoreAtLowerMinCutoff() {
    val lowCutoff = OneEuroFilter(minCutoffHz = 0.8f)
    val highCutoff = OneEuroFilter(minCutoffHz = 4.0f)

    var minLow = Float.MAX_VALUE
    var maxLow = -Float.MAX_VALUE
    var minHigh = Float.MAX_VALUE
    var maxHigh = -Float.MAX_VALUE
    var tNs = 0L
    for (i in 0 until 60) {
      val noisy = 100f + if (i % 2 == 0) 1.2f else -1.2f
      val outLow = lowCutoff.filter(noisy, tNs)
      val outHigh = highCutoff.filter(noisy, tNs)
      if (i >= 30) {
        minLow = minOf(minLow, outLow)
        maxLow = maxOf(maxLow, outLow)
        minHigh = minOf(minHigh, outHigh)
        maxHigh = maxOf(maxHigh, outHigh)
      }
      tNs += 8_333_333L // 120 Hz
    }

    val swingLow = maxLow - minLow
    val swingHigh = maxHigh - minHigh
    assertTrue("Expected lower minCutoff to smooth more: low=$swingLow high=$swingHigh", swingLow < swingHigh)
    assertTrue("Expected stationary jitter swing below 0.3px, was $swingLow", swingLow < 0.3f)
  }

  @Test
  fun fastMotion_tracksWithMinimalLag() {
    val filter = OneEuroFilter(minCutoffHz = 1.8f)
    var tNs = 0L
    var lastOut = 0f
    var lastRaw = 0f
    for (i in 0 until 20) {
      lastRaw = i * 25f // ~3000 px/s at 120 Hz
      lastOut = filter.filter(lastRaw, tNs)
      tNs += 8_333_333L
    }
    val lag = abs(lastRaw - lastOut)
    assertTrue("Expected fast swipe lag < 12px, was $lag", lag < 12f)
  }

  @Test
  fun reset_clearsHistoryAndStartsCleanly() {
    val filter = OneEuroFilter()
    filter.filter(500f, 1_000_000_000L)
    filter.reset()
    val firstAfterReset = filter.filter(12f, 2_000_000_000L)
    assertEquals(12f, firstAfterReset, 0.001f)
  }
}
