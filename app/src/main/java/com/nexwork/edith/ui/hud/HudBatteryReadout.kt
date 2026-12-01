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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.nexwork.edith.theme.Crimson
import com.nexwork.edith.theme.CrimsonBright
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.theme.TextSilver

/**
 * Stark-HUD top-right battery glyph (`0dp` 4-cell tactical battery icon with charging pulse).
 */
@Composable
fun HudBatteryReadout(
  batteryPct: Int,
  isCharging: Boolean,
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val pct = batteryPct.coerceIn(0, 100)
  val isLow = pct <= 15 && !isCharging

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(220)),
    exit = fadeOut(tween(180)),
    modifier = modifier,
  ) {
    val pulseTransition = rememberInfiniteTransition(label = "hudBatteryGlyphPulse")
    val chargeAlpha by pulseTransition.animateFloat(
      initialValue = 0.35f,
      targetValue = 1.0f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 850),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "hudBatteryGlyphAlpha",
    )

    val borderColor = when {
      isLow -> Crimson
      isCharging -> style.accent.copy(alpha = 0.90f)
      else -> TextSilver.copy(alpha = 0.62f)
    }
    val fillColor = when {
      isLow -> CrimsonBright
      isCharging -> style.accent
      else -> style.accent.copy(alpha = 0.85f)
    }
    val activeAlpha = if (isCharging) chargeAlpha else 1f

    Canvas(modifier = Modifier.size(width = 25.dp, height = 11.dp)) {
      val strokePx = 1.dp.toPx()
      val capW = 2.dp.toPx()
      val capGap = 1.dp.toPx()
      val bodyW = size.width - capW - capGap
      val bodyH = size.height

      // Sharp 0dp battery body outline
      drawRect(
        color = borderColor,
        topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
        size = Size(bodyW - strokePx, bodyH - strokePx),
        style = Stroke(width = strokePx),
      )

      // Positive terminal nub on right
      val capH = bodyH * 0.46f
      drawRect(
        color = borderColor,
        topLeft = Offset(bodyW + capGap, (bodyH - capH) * 0.5f),
        size = Size(capW, capH),
      )

      // 4 discrete 0dp charge segments inside
      val pad = strokePx + 1.4.dp.toPx()
      val segGap = 1.2.dp.toPx()
      val innerW = (bodyW - pad * 2f).coerceAtLeast(1f)
      val innerH = (bodyH - pad * 2f).coerceAtLeast(1f)
      val segCount = 4
      val segW = (innerW - segGap * (segCount - 1)) / segCount
      val filledSegments = when {
        pct <= 0 -> 0
        pct >= 88 -> 4
        pct >= 63 -> 3
        pct >= 38 -> 2
        else -> 1
      }

      for (i in 0 until segCount) {
        val x = pad + i * (segW + segGap)
        val active = i < filledSegments
        drawRect(
          color = if (active) fillColor.copy(alpha = activeAlpha) else TextSilver.copy(alpha = 0.14f),
          topLeft = Offset(x, pad),
          size = Size(segW, innerH),
        )
      }
    }
  }
}
