package com.nexwork.edith.ui.input

import kotlin.math.PI
import kotlin.math.abs

/**
 * Allocation-free 1-Euro adaptive low-pass filter for touch coordinates.
 *
 * Exposes one primary tuning knob ([minCutoffHz]):
 * - Lower values (e.g. 0.8 Hz) eliminate low-speed digitizer jitter at the cost of slight
 *   initial breakaway lag.
 * - Higher values (e.g. 3.0 Hz) respond instantly to micro-movements with slightly less
 *   resting noise suppression.
 */
class OneEuroFilter(
  var minCutoffHz: Float = DEFAULT_MIN_CUTOFF_HZ,
  private val beta: Float = DEFAULT_BETA,
  private val derivativeCutoffHz: Float = DEFAULT_DERIVATIVE_CUTOFF_HZ,
) {
  private var hasPrev = false
  private var prevTimeNs = 0L
  private var prevX = 0f
  private var prevDx = 0f

  fun reset() {
    hasPrev = false
    prevTimeNs = 0L
    prevX = 0f
    prevDx = 0f
  }

  fun filter(value: Float, timestampNs: Long): Float {
    if (!hasPrev) {
      hasPrev = true
      prevTimeNs = timestampNs
      prevX = value
      prevDx = 0f
      return value
    }

    val dtSec = ((timestampNs - prevTimeNs).coerceAtLeast(MIN_DT_NS)) / 1_000_000_000f
    prevTimeNs = timestampNs

    val rawDx = (value - prevX) / dtSec
    val alphaD = alpha(derivativeCutoffHz, dtSec)
    val smoothDx = prevDx + alphaD * (rawDx - prevDx)
    prevDx = smoothDx

    val cutoff = (minCutoffHz.coerceAtLeast(0.1f)) + beta * abs(smoothDx)
    val a = alpha(cutoff, dtSec)
    val filtered = prevX + a * (value - prevX)
    prevX = filtered
    return filtered
  }

  private fun alpha(cutoffHz: Float, dtSec: Float): Float {
    val tau = 1f / (2f * PI.toFloat() * cutoffHz)
    return 1f / (1f + tau / dtSec)
  }

  companion object {
    const val DEFAULT_MIN_CUTOFF_HZ = 1.8f
    const val DEFAULT_BETA = 0.015f
    const val DEFAULT_DERIVATIVE_CUTOFF_HZ = 1.0f
    private const val MIN_DT_NS = 500_000L // 0.5 ms floor against duplicate timestamps
  }
}

/**
 * Paired X/Y 1-Euro filter sharing one [minCutoffHz] knob.
 */
class OneEuroFilter2D(
  minCutoffHz: Float = OneEuroFilter.DEFAULT_MIN_CUTOFF_HZ,
) {
  private val xFilter = OneEuroFilter(minCutoffHz = minCutoffHz)
  private val yFilter = OneEuroFilter(minCutoffHz = minCutoffHz)

  var minCutoffHz: Float
    get() = xFilter.minCutoffHz
    set(value) {
      xFilter.minCutoffHz = value
      yFilter.minCutoffHz = value
    }

  var lastX: Float = 0f
    private set
  var lastY: Float = 0f
    private set

  fun reset() {
    xFilter.reset()
    yFilter.reset()
    lastX = 0f
    lastY = 0f
  }

  fun filter(rawX: Float, rawY: Float, timestampNs: Long): Long {
    lastX = xFilter.filter(rawX, timestampNs)
    lastY = yFilter.filter(rawY, timestampNs)
    return packFloats(lastX, lastY)
  }
}

internal fun packFloats(x: Float, y: Float): Long =
  (x.toRawBits().toLong() shl 32) or (y.toRawBits().toLong() and 0xFFFF_FFFFL)

internal fun unpackFirstFloat(packed: Long): Float =
  Float.fromBits((packed ushr 32).toInt())

internal fun unpackSecondFloat(packed: Long): Float =
  Float.fromBits(packed.toInt())
