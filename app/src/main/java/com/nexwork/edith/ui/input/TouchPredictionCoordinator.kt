package com.nexwork.edith.ui.input

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.input.motionprediction.MotionEventPredictor
import kotlin.math.hypot

/**
 * Shared touch-motion prediction coordinator for E.D.I.T.H's Compose launcher gestures
 * (card deck scroll/swipe, home globe rotation, and drawer drags).
 *
 * Pipeline:
 * 1. Requests unbuffered touch dispatch on the host view (`SOURCE_CLASS_POINTER`).
 * 2. Unpacks every `PointerInputChange.historical` sample + current sample.
 * 3. Smooths sensor noise via [OneEuroFilter2D] (single tunable [minCutoffHz]).
 * 4. Predicts up to 1 frame ahead (`min(framePeriodNs, 16ms)`) using Jetpack
 *    [MotionEventPredictor] when fed raw [MotionEvent]s, falling back to
 *    [VelocityExtrapolator] with direction-reversal & low-speed guards.
 * 5. Tracks true release velocity with [VelocityTracker] for interruptible spring handoffs.
 */
class TouchPredictionCoordinator(
  hostView: View,
  minCutoffHz: Float = OneEuroFilter.DEFAULT_MIN_CUTOFF_HZ,
  maxLeadPx: Float = VelocityExtrapolator.DEFAULT_MAX_LEAD_PX,
) {
  private val jetpackPredictor: MotionEventPredictor? = runCatching {
    MotionEventPredictor.newInstance(hostView)
  }.getOrNull()

  private val filter2D = OneEuroFilter2D(minCutoffHz = minCutoffHz)
  private val extrapolator = VelocityExtrapolator(maxLeadPx = maxLeadPx)
  private val velocityTracker = VelocityTracker()

  @Volatile
  var framePeriodNs: Long = resolveDisplayFramePeriodNs(hostView.context)

  var minCutoffHz: Float
    get() = filter2D.minCutoffHz
    set(value) {
      filter2D.minCutoffHz = value
    }

  var rawX: Float = 0f
    private set
  var rawY: Float = 0f
    private set
  var trueX: Float = 0f
    private set
  var trueY: Float = 0f
    private set
  var predictedX: Float = 0f
    private set
  var predictedY: Float = 0f
    private set
  var leadX: Float = 0f
    private set
  var leadY: Float = 0f
    private set
  var isDragging: Boolean = false
    private set
  var lastPredictionClamped: Boolean = false
    private set

  // Revision counter for optional debug overlay redraws (stays untouched when debug is off).
  var debugEnabled: Boolean = false
  var debugRevision by mutableLongStateOf(0L)
    private set

  fun onGestureStart(x: Float, y: Float, uptimeMs: Long) {
    val tNs = uptimeMs * 1_000_000L
    filter2D.reset()
    extrapolator.clear()
    velocityTracker.resetTracking()

    rawX = x
    rawY = y
    filter2D.filter(x, y, tNs)
    trueX = filter2D.lastX
    trueY = filter2D.lastY
    predictedX = trueX
    predictedY = trueY
    leadX = 0f
    leadY = 0f
    lastPredictionClamped = false
    isDragging = true
    velocityTracker.addPosition(uptimeMs, Offset(trueX, trueY))
    extrapolator.push(trueX, trueY, tNs)
    if (debugEnabled) debugRevision++
  }

  fun onMotionEventForPredictor(event: MotionEvent) {
    jetpackPredictor?.record(event)
  }

  /**
   * Ingests all historical samples in [change] followed by the current pointer sample,
   * returning the packed delta `(filteredDx, filteredDy)` from the previous true position.
   */
  fun ingestPointerChange(change: PointerInputChange): Long {
    val prevTrueX = trueX
    val prevTrueY = trueY

    val history = change.historical
    for (i in 0 until history.size) {
      val h = history[i]
      ingestSample(h.position.x, h.position.y, h.uptimeMillis)
    }
    ingestSample(change.position.x, change.position.y, change.uptimeMillis)

    // Compute 1-frame lead from the latest true filtered position (never accumulated).
    val packedLead = predictNextLead()
    leadX = unpackFirstFloat(packedLead)
    leadY = unpackSecondFloat(packedLead)
    predictedX = trueX + leadX
    predictedY = trueY + leadY

    if (debugEnabled) debugRevision++
    return packFloats(trueX - prevTrueX, trueY - prevTrueY)
  }

  private fun ingestSample(x: Float, y: Float, uptimeMs: Long) {
    val tNs = uptimeMs * 1_000_000L
    rawX = x
    rawY = y
    filter2D.filter(x, y, tNs)
    trueX = filter2D.lastX
    trueY = filter2D.lastY
    velocityTracker.addPosition(uptimeMs, Offset(trueX, trueY))
    extrapolator.push(trueX, trueY, tNs)
  }

  private fun predictNextLead(): Long {
    val predictedEvent = jetpackPredictor?.predict()
    if (predictedEvent != null) {
      val dx = predictedEvent.x - trueX
      val dy = predictedEvent.y - trueY
      predictedEvent.recycle()
      val mag = hypot(dx, dy)
      if (mag <= VelocityExtrapolator.DEFAULT_MAX_LEAD_PX) {
        lastPredictionClamped = false
        return packFloats(dx, dy)
      }
      lastPredictionClamped = true
    }

    val lead = extrapolator.predictLead(framePeriodNs)
    lastPredictionClamped = extrapolator.wasClampedOrRejected
    return lead
  }

  /**
   * Ends the active drag, snaps prediction lead back to zero, and returns packed release
   * velocity `(vx, vy)` in px/s from [VelocityTracker].
   */
  fun onGestureEnd(): Long {
    isDragging = false
    leadX = 0f
    leadY = 0f
    predictedX = trueX
    predictedY = trueY
    val vel = velocityTracker.calculateVelocity()
    if (debugEnabled) debugRevision++
    return packFloats(vel.x, vel.y)
  }

  fun onGestureCancel() {
    isDragging = false
    leadX = 0f
    leadY = 0f
    predictedX = trueX
    predictedY = trueY
    velocityTracker.resetTracking()
    extrapolator.clear()
    if (debugEnabled) debugRevision++
  }

  companion object {
    fun requestUnbufferedTouch(view: View) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching { view.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_POINTER) }
      }
    }

    fun resolveDisplayFramePeriodNs(context: Context): Long {
      val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
      val hz = dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: 60f
      val safeHz = hz.coerceIn(60f, 144f)
      return (1_000_000_000f / safeHz).toLong()
    }
  }
}

@Composable
fun rememberTouchPredictionCoordinator(
  minCutoffHz: Float = OneEuroFilter.DEFAULT_MIN_CUTOFF_HZ,
): TouchPredictionCoordinator {
  val view = LocalView.current
  val context = LocalContext.current
  val coordinator = remember(view) {
    TouchPredictionCoordinator(hostView = view, minCutoffHz = minCutoffHz)
  }

  DisposableEffect(view, context) {
    TouchPredictionCoordinator.requestUnbufferedTouch(view)
    coordinator.framePeriodNs = TouchPredictionCoordinator.resolveDisplayFramePeriodNs(context)
    val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    val listener = object : DisplayManager.DisplayListener {
      override fun onDisplayAdded(displayId: Int) {}
      override fun onDisplayRemoved(displayId: Int) {}
      override fun onDisplayChanged(displayId: Int) {
        if (displayId == Display.DEFAULT_DISPLAY) {
          coordinator.framePeriodNs = TouchPredictionCoordinator.resolveDisplayFramePeriodNs(context)
        }
      }
    }
    dm?.registerDisplayListener(listener, null)
    onDispose {
      dm?.unregisterDisplayListener(listener)
    }
  }

  return coordinator
}

/**
 * Optional Stark-HUD diagnostic overlay plotting raw sample, 1-Euro filtered true point,
 * and 1-frame predicted lead vector (amber when active, crimson when clamped/rejected).
 */
@Composable
fun PredictionDebugOverlay(
  coordinator: TouchPredictionCoordinator,
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  coordinator.debugEnabled = visible
  if (!visible) return

  val rev = coordinator.debugRevision
  Canvas(modifier = modifier.fillMaxSize()) {
    // Read rev to subscribe to pointer updates only while overlay is visible.
    if (rev >= 0L && coordinator.isDragging) {
      val raw = Offset(coordinator.rawX, coordinator.rawY)
      val filtered = Offset(coordinator.trueX, coordinator.trueY)
      val predicted = Offset(coordinator.predictedX, coordinator.predictedY)

      drawCircle(
        color = Color(0xFF38BDF8),
        radius = 4.dp.toPx(),
        center = raw,
        style = Stroke(width = 1.5.dp.toPx()),
      )
      drawCircle(
        color = Color(0xFF22C55E),
        radius = 4.5.dp.toPx(),
        center = filtered,
      )
      drawLine(
        color = if (coordinator.lastPredictionClamped) Color(0xFFFF4D5E) else Color(0xFFFBBF24),
        start = filtered,
        end = predicted,
        strokeWidth = 2.dp.toPx(),
      )
      drawCircle(
        color = if (coordinator.lastPredictionClamped) Color(0xFFFF4D5E) else Color(0xFFFBBF24),
        radius = 3.dp.toPx(),
        center = predicted,
      )
    }
  }
}
