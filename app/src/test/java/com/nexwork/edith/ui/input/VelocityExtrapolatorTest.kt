package com.nexwork.edith.ui.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VelocityExtrapolatorTest {

  @Test
  fun lowSpeedMovement_isDeadZonedToZeroLead() {
    val predictor = VelocityExtrapolator()
    predictor.push(100f, 100f, 0L)
    predictor.push(100.2f, 100.1f, 20_000_000L) // ~11 px/s < 40 px/s
    val lead = predictor.predictLead(framePeriodNs = 8_333_333L)
    assertEquals(0f, unpackFirstFloat(lead), 0.001f)
    assertEquals(0f, unpackSecondFloat(lead), 0.001f)
  }

  @Test
  fun directionReversal_zeroesLeadToPreventOvershoot() {
    val predictor = VelocityExtrapolator()
    predictor.push(0f, 0f, 0L)
    predictor.push(20f, 0f, 10_000_000L)
    predictor.push(40f, 0f, 20_000_000L)
    val forward = predictor.predictLead(framePeriodNs = 8_333_333L)
    assertTrue(unpackFirstFloat(forward) > 5f)

    // Sharp reversal
    predictor.push(35f, 0f, 24_000_000L)
    predictor.push(20f, 0f, 30_000_000L)
    val reversed = predictor.predictLead(framePeriodNs = 8_333_333L)
    assertEquals(0f, unpackFirstFloat(reversed), 0.001f)
    assertTrue(predictor.wasClampedOrRejected)
  }

  @Test
  fun lowFps_capsLookaheadAtSixteenMsAndMaxLead() {
    val predictor = VelocityExtrapolator(maxLeadPx = 50f)
    predictor.push(0f, 0f, 0L)
    predictor.push(100f, 0f, 20_000_000L) // 5000 px/s -> 16ms = 80px -> clamped to 50px
    val lead = predictor.predictLead(framePeriodNs = 33_333_333L) // 30 FPS jank
    assertEquals(50f, unpackFirstFloat(lead), 0.001f)
    assertTrue(predictor.wasClampedOrRejected)
  }
}
