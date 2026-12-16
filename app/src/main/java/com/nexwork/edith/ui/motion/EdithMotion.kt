package com.nexwork.edith.ui.motion

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexwork.edith.theme.LocalLauncherStyle

/**
 * Single source of truth for E.D.I.T.H motion timing, easing, press physics and reduced-motion
 * behavior. Tight feedback lands around 100ms, state changes 150ms, menus 250ms, and exits run
 * shorter than entrances.
 */
object EdithMotion {
  const val PRESS_DURATION_MS = 100
  const val PRESS_RELEASE_MS = 180
  const val STATE_CHANGE_MS = 150
  const val SMALL_REVEAL_MS = 200
  const val MENU_MS = 250
  const val DRAWER_MS = 300
  const val SCREEN_MS = 400
  const val PROGRESS_MS = 160

  const val PRESS_SCALE = 0.97f
  const val KEY_PRESS_SCALE = 0.96f

  val SharpOut: Easing = Easing { t ->
    val x = t.coerceIn(0f, 1f)
    1f - (1f - x) * (1f - x) * (1f - x)
  }

  fun isReducedMotion(animatorDurationScale: Float): Boolean =
    animatorDurationScale <= 0.01f

  fun pressTargetScale(pressed: Boolean, enabled: Boolean, reducedMotion: Boolean): Float =
    if (pressed && enabled && !reducedMotion) PRESS_SCALE else 1f

  fun <T> stateSpec(reducedMotion: Boolean, durationMs: Int = STATE_CHANGE_MS): AnimationSpec<T> =
    if (reducedMotion) snap() else tween(durationMillis = durationMs, easing = SharpOut)
}

val LocalHudReduceMotion = compositionLocalOf { false }

fun readAnimatorDurationScale(context: Context): Float = runCatching {
  Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
}.getOrDefault(1f)

@Composable
fun rememberHudReduceMotion(): Boolean {
  val context = LocalContext.current
  var reduced by remember(context) {
    mutableStateOf(EdithMotion.isReducedMotion(readAnimatorDurationScale(context)))
  }
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        reduced = EdithMotion.isReducedMotion(readAnimatorDurationScale(context))
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }
  return reduced
}

/**
 * Clickable with immediate tactile scale compression and no ripple, so HUD surfaces answer the
 * pointer without painting material chrome over the Stark glass plate. Scale collapses to an
 * instant state change when the system removes animations. Because the ripple is gone, keyboard
 * focus gets its own 2dp accent ring drawn over the node, and custom-drawn surfaces can attach
 * spoken labels and state text alongside the standard button role and click action.
 */
@Composable
fun Modifier.hudPressable(
  interactionSource: MutableInteractionSource,
  enabled: Boolean = true,
  pressedScale: Float = EdithMotion.PRESS_SCALE,
  role: Role? = Role.Button,
  contentDescription: String? = null,
  stateDescription: String? = null,
  onClickLabel: String? = null,
  onClick: () -> Unit,
): Modifier {
  val reducedMotion = LocalHudReduceMotion.current
  val pressed by interactionSource.collectIsPressedAsState()
  val focused by interactionSource.collectIsFocusedAsState()
  val accent = LocalLauncherStyle.current.accent
  val scale by animateFloatAsState(
    targetValue = if (pressed && enabled && !reducedMotion) pressedScale else 1f,
    animationSpec = if (reducedMotion) {
      snap()
    } else {
      tween(
        durationMillis = if (pressed) EdithMotion.PRESS_DURATION_MS else EdithMotion.PRESS_RELEASE_MS,
        easing = EdithMotion.SharpOut,
      )
    },
    label = "hudPressScale",
  )
  val withSemantics = if (contentDescription != null || stateDescription != null) {
    Modifier.semantics {
      if (contentDescription != null) this.contentDescription = contentDescription
      if (stateDescription != null) this.stateDescription = stateDescription
    }
  } else {
    Modifier
  }
  return this
    .graphicsLayer {
      scaleX = scale
      scaleY = scale
    }
    .then(withSemantics)
    .clickable(
      interactionSource = interactionSource,
      indication = null,
      enabled = enabled,
      onClickLabel = onClickLabel,
      role = role,
      onClick = onClick,
    )
    .drawWithContent {
      drawContent()
      if (focused && enabled) {
        val stroke = 2.dp.toPx()
        val inset = stroke * 0.5f
        drawRect(
          color = accent,
          topLeft = Offset(inset, inset),
          size = Size((size.width - stroke).coerceAtLeast(1f), (size.height - stroke).coerceAtLeast(1f)),
          style = Stroke(width = stroke),
        )
      }
    }
}
