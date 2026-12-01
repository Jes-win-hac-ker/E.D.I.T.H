package com.nexwork.edith.ui.input

import kotlin.math.hypot

/**
 * Allocation-free ring-buffer velocity estimator and 1-frame-capped fallback predictor.
 *
 * Mitigates the three classic motion-prediction failure modes:
 * 1. Low-speed jitter: dead-zones velocity below [minSpeedPxPerSec] (~40 px/s).
 * 2. Direction-reversal overshoot: zeroes lead for one frame when the velocity vector flips
 *    against the previous direction (`dot <= 0f`).
 * 3. Low-FPS over-prediction: caps lookahead time at `min(framePeriodNs, 16_000_000L)` (~1 frame)
 *    and clamps total lead magnitude to [maxLeadPx].
 */
class VelocityExtrapolator(
  capacity: Int = 8,
  private val minSpeedPxPerSec: Float = DEFAULT_MIN_SPEED_PX_PER_SEC,
  private val maxLeadPx: Float = DEFAULT_MAX_LEAD_PX,
) {
  private val xs = FloatArray(capacity)
  private val ys = FloatArray(capacity)
  private val ts = LongArray(capacity)
  private var count = 0
  private var head = 0

  private var prevVx = 0f
  private var prevVy = 0f
  private var hasPrevVelocity = false

  var lastLeadX: Float = 0f
    private set
  var lastLeadY: Float = 0f
    private set
  var wasClampedOrRejected: Boolean = false
    private set

  fun clear() {
    count = 0
    head = 0
    prevVx = 0f
    prevVy = 0f
    hasPrevVelocity = false
    lastLeadX = 0f
    lastLeadY = 0f
    wasClampedOrRejected = false
  }

  fun push(x: Float, y: Float, timeNs: Long) {
    val cap = xs.size
    if (count > 0) {
      val prevIdx = (head - 1 + cap) % cap
      if (timeNs <= ts[prevIdx]) {
        xs[prevIdx] = x
        ys[prevIdx] = y
        return
      }
    }
    xs[head] = x
    ys[head] = y
    ts[head] = timeNs
    head = (head + 1) % cap
    if (count < cap) count++
  }

  /**
   * Computes a clamped 1-frame lead offset `(leadX, leadY)` from the most recent samples.
   * Returns packed floats (`unpackFirstFloat` / `unpackSecondFloat`) to avoid heap allocations.
   */
  fun predictLead(framePeriodNs: Long, maxLeadOverridePx: Float = maxLeadPx): Long {
    wasClampedOrRejected = false
    if (count < 2) {
      lastLeadX = 0f
      lastLeadY = 0f
      return packFloats(0f, 0f)
    }

    val cap = xs.size
    val latestIdx = (head - 1 + cap) % cap
    val latestT = ts[latestIdx]
    val latestX = xs[latestIdx]
    val latestY = ys[latestIdx]

    // Pick a sample roughly 16-32ms back (or oldest available) for stable velocity differentiation.
    var anchorIdx = (head - count + cap) % cap
    for (i in 1 until count) {
      val idx = (head - 1 - i + cap) % cap
      val ageNs = latestT - ts[idx]
      anchorIdx = idx
      if (ageNs >= VELOCITY_WINDOW_NS) break
    }

    val dtNs = latestT - ts[anchorIdx]
    if (dtNs <= 1_000_000L) {
      lastLeadX = 0f
      lastLeadY = 0f
      return packFloats(0f, 0f)
    }

    val dtSec = dtNs / 1_000_000_000f
    val vx = (latestX - xs[anchorIdx]) / dtSec
    val vy = (latestY - ys[anchorIdx]) / dtSec
    val speed = hypot(vx, vy)

    // Failure mode 2: zero prediction on sharp direction reversal (either window or immediate delta)
    val prevSampleIdx = (latestIdx - 1 + cap) % cap
    val instDx = latestX - xs[prevSampleIdx]
    val instDy = latestY - ys[prevSampleIdx]
    val windowReversed = hasPrevVelocity && (vx * prevVx + vy * prevVy) < 0f
    val instantReversed = hasPrevVelocity && (instDx * prevVx + instDy * prevVy) < 0f
    if (windowReversed || instantReversed) {
      prevVx = vx
      prevVy = vy
      wasClampedOrRejected = true
      lastLeadX = 0f
      lastLeadY = 0f
      return packFloats(0f, 0f)
    }

    // Failure mode 1: kill low-speed jitter / stationary shimmer
    if (speed < minSpeedPxPerSec) {
      prevVx = 0f
      prevVy = 0f
      hasPrevVelocity = false
      lastLeadX = 0f
      lastLeadY = 0f
      return packFloats(0f, 0f)
    }

    prevVx = vx
    prevVy = vy
    hasPrevVelocity = true

    // Failure mode 3: cap lookahead to <= 1 frame (8-16ms) and clamp distance
    val cappedLeadSec = minOf(framePeriodNs.coerceAtLeast(4_000_000L), MAX_LOOKAHEAD_NS) / 1_000_000_000f
    var leadX = vx * cappedLeadSec
    var leadY = vy * cappedLeadSec
    val mag = hypot(leadX, leadY)
    val limit = maxLeadOverridePx.coerceAtLeast(1f)
    if (mag > limit) {
      val scale = limit / mag
      leadX *= scale
      leadY *= scale
      wasClampedOrRejected = true
    }

    lastLeadX = leadX
    lastLeadY = leadY
    return packFloats(leadX, leadY)
  }

  companion object {
    const val DEFAULT_MIN_SPEED_PX_PER_SEC = 40f
    const val DEFAULT_MAX_LEAD_PX = 96f
    const val MAX_LOOKAHEAD_NS = 16_000_000L
    private const val VELOCITY_WINDOW_NS = 12_000_000L
  }
}
