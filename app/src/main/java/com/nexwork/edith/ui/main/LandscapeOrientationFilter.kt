package com.nexwork.edith.ui.main

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 3D gravity-based orientation gate that prevents accidental landscape activation when placing
 * the phone on a flat surface, requires a deliberate hold before entering landscape, and
 * automatically returns to portrait if laid flat.
 */
internal class LandscapeOrientationFilter(
  private val enterLandscapeHoldMs: Long = 450L,
  private val exitToPortraitHoldMs: Long = 250L,
  private val flatReturnHoldMs: Long = 600L,
) {
  var currentRotationDeg: Float = 0f
    private set

  private var pendingTargetDeg: Float? = null
  private var pendingSinceMs: Long = 0L
  private var pendingRequiredMs: Long = 0L

  fun reset() {
    currentRotationDeg = 0f
    pendingTargetDeg = null
    pendingSinceMs = 0L
    pendingRequiredMs = 0L
  }

  /**
   * Feeds a gravity/accelerometer reading `(gx, gy, gz)` in m/s² at [nowMs] and returns
   * the debounced landscape rotation (`0f`, `90f`, or `-90f`).
   */
  fun onGravitySample(gx: Float, gy: Float, gz: Float, nowMs: Long): Float {
    val mag = sqrt(gx * gx + gy * gy + gz * gz)
    if (mag < 1f) return currentRotationDeg

    val zNorm = abs(gz) / mag
    val absX = abs(gx)
    val absY = abs(gy)

    val candidate: Float?
    val requiredMs: Long

    when {
      // Resting flat on a table/surface (< ~25.8 deg from horizontal): never enter landscape;
      // if currently in landscape, return to portrait after flatReturnHoldMs.
      zNorm > 0.90f -> {
        candidate = 0f
        requiredMs = flatReturnHoldMs
      }

      // Held clearly upright (>= ~40.5 deg from horizontal) and rotated sideways.
      zNorm < 0.76f && absX > absY * 1.45f -> {
        candidate = if (gx > 0f) 90f else -90f
        requiredMs = enterLandscapeHoldMs
      }

      // Held upright in portrait.
      zNorm < 0.85f && gy > 0f && absY > absX * 1.35f -> {
        candidate = 0f
        requiredMs = exitToPortraitHoldMs
      }

      // Hysteresis deadzone: preserve current state and clear pending timer.
      else -> {
        pendingTargetDeg = null
        return currentRotationDeg
      }
    }

    if (candidate == currentRotationDeg) {
      pendingTargetDeg = null
      return currentRotationDeg
    }

    if (pendingTargetDeg != candidate || pendingRequiredMs != requiredMs) {
      pendingTargetDeg = candidate
      pendingSinceMs = nowMs
      pendingRequiredMs = requiredMs
      return currentRotationDeg
    }

    if (nowMs - pendingSinceMs >= requiredMs) {
      currentRotationDeg = candidate
      pendingTargetDeg = null
    }
    return currentRotationDeg
  }
}
