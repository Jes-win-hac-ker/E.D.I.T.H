package com.nexwork.edith.ui.hud

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.nexwork.edith.theme.CrimsonBright
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.theme.TextSilver
import com.nexwork.edith.ui.motion.EdithMotion
import com.nexwork.edith.ui.motion.LocalHudReduceMotion

/**
 * Stark-HUD top-right circular battery glyph (orbital charge ring + center square core pip,
 * pulsing when charging).
 */
@Composable
fun HudBatteryReadout(
  batteryPct: Int,
  isCharging: Boolean,
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val reduceMotion = LocalHudReduceMotion.current
  val pct = batteryPct.coerceIn(0, 100)
  val isLow = pct <= 15 && !isCharging

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(EdithMotion.SMALL_REVEAL_MS)),
    exit = fadeOut(tween(EdithMotion.STATE_CHANGE_MS)),
    modifier = modifier,
  ) {
    val chargeAlphaState = if (isCharging && !reduceMotion) {
      val pulseTransition = rememberInfiniteTransition(label = "hudBatteryCirclePulse")
      pulseTransition.animateFloat(
        initialValue = 0.32f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
          animation = tween(durationMillis = 850),
          repeatMode = RepeatMode.Reverse,
        ),
        label = "hudBatteryCircleAlpha",
      )
    } else {
      null
    }

    val activeColor = when {
      isLow -> CrimsonBright
      isCharging -> style.accent
      else -> style.accent.copy(alpha = 0.88f)
    }

    Canvas(modifier = Modifier.size(16.dp)) {
      val activeAlpha = chargeAlphaState?.value ?: 1f
      val strokePx = 1.8.dp.toPx()
      val inset = strokePx * 0.5f
      val arcSize = Size(size.width - strokePx, size.height - strokePx)

      // Faint orbital track ring
      drawArc(
        color = TextSilver.copy(alpha = 0.22f),
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(width = strokePx, cap = StrokeCap.Butt),
      )

      // Active charge sweep clockwise from 12 o'clock
      val sweep = (pct / 100f) * 360f
      if (sweep > 0f) {
        drawArc(
          color = activeColor.copy(alpha = activeAlpha),
          startAngle = -90f,
          sweepAngle = sweep,
          useCenter = false,
          topLeft = Offset(inset, inset),
          size = arcSize,
          style = Stroke(width = strokePx, cap = StrokeCap.Butt),
        )
      }

      // Sharp 0dp center core pip (pulses on charge, crimson on low)
      val pipSize = 3.dp.toPx()
      val pipAlpha = when {
        isCharging -> activeAlpha
        isLow -> 0.95f
        else -> 0.45f
      }
      drawRect(
        color = activeColor.copy(alpha = pipAlpha),
        topLeft = Offset((size.width - pipSize) * 0.5f, (size.height - pipSize) * 0.5f),
        size = Size(pipSize, pipSize),
      )
    }
  }
}
