package com.nexwork.edith.dock

import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.sqrt

enum class DockPosture {
  FLAT,
  UPRIGHT,
}

/**
 * Pure, deterministic posture classifier and brightness policy for E.D.I.T.H Tactical Dock.
 *
 * Uses normalized |gz| / |g| with hysteresis so slight stand vibrations never flicker brightness:
 * - Lying flat (|gz| / |g| >= 0.85) -> auto-dim
 * - Upright on a landscape or portrait stand (|gz| / |g| <= 0.72) -> normal system brightness
 */
object DockPostureDetector {
  const val FLAT_ENTER_THRESHOLD = 0.85f
  const val UPRIGHT_ENTER_THRESHOLD = 0.72f
  const val FLAT_DIM_BRIGHTNESS = 0.04f
  const val FLAT_INTERACTIVE_BRIGHTNESS = 0.18f

  fun classify(
    gx: Float,
    gy: Float,
    gz: Float,
    previous: DockPosture,
  ): DockPosture {
    val mag = sqrt(gx * gx + gy * gy + gz * gz)
    if (mag < 1f) return previous
    val zRatio = abs(gz) / mag
    return when {
      zRatio >= FLAT_ENTER_THRESHOLD -> DockPosture.FLAT
      zRatio <= UPRIGHT_ENTER_THRESHOLD -> DockPosture.UPRIGHT
      else -> previous
    }
  }

  fun targetBrightness(
    posture: DockPosture,
    manualDimOverride: Boolean?,
    touchUnlocked: Boolean,
  ): Float {
    if (manualDimOverride == true) return FLAT_DIM_BRIGHTNESS
    if (manualDimOverride == false) return WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    return when (posture) {
      DockPosture.FLAT -> if (touchUnlocked) FLAT_INTERACTIVE_BRIGHTNESS else FLAT_DIM_BRIGHTNESS
      DockPosture.UPRIGHT -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
  }
}

/**
 * Double-tap touch guard for the charging dock.
 *
 * Single taps/brushes are swallowed while locked. Double-tapping anywhere on the dock arms
 * controls for [unlockDurationMs] (default 15s) and auto-relocks after idle.
 */
class DockTouchGuard(
  private val unlockDurationMs: Long = 15_000L,
) {
  private var unlockedUntilMs: Long = Long.MIN_VALUE

  fun isUnlocked(nowMs: Long): Boolean = unlockedUntilMs > nowMs

  fun onDoubleTap(nowMs: Long): Boolean {
    unlockedUntilMs = nowMs + unlockDurationMs
    return true
  }

  fun onUserInteraction(nowMs: Long) {
    if (isUnlocked(nowMs)) {
      unlockedUntilMs = nowMs + unlockDurationMs
    }
  }

  fun lock() {
    unlockedUntilMs = Long.MIN_VALUE
  }
}
