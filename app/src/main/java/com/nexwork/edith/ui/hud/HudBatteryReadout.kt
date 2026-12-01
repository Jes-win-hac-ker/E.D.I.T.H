package com.nexwork.edith.ui.hud

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexwork.edith.theme.CrimsonBright
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.theme.TextPureWhite
import com.nexwork.edith.theme.TextSilver

/**
 * Stark-HUD frameless top-right battery micro-readout (`BAT 84%` / `CHG 84%` + 0dp micro-bar).
 * Uses square status pip + explicit prefix for non-color redundancy on low/charging states.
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
    val pulseTransition = rememberInfiniteTransition(label = "hudBatteryChargePulse")
    val chargeAlpha by pulseTransition.animateFloat(
      initialValue = 0.55f,
      targetValue = 1.0f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 900),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "hudBatteryChargeAlpha",
    )

    val labelText = when {
      isCharging -> "CHG $pct%"
      isLow -> "LOW $pct%"
      else -> "BAT $pct%"
    }
    val textColor = when {
      isLow -> CrimsonBright
      isCharging -> style.accent
      else -> TextPureWhite.copy(alpha = 0.88f)
    }
    val barColor = when {
      isLow -> CrimsonBright
      isCharging -> style.accent
      else -> style.accent.copy(alpha = 0.78f)
    }
    val barAlpha = if (isCharging) chargeAlpha else 1f

    Column(
      horizontalAlignment = Alignment.End,
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        if (isCharging || isLow) {
          Box(
            modifier = Modifier
              .size(4.dp)
              .alpha(barAlpha)
              .background(if (isLow) CrimsonBright else style.accent),
          )
        }
        Text(
          text = labelText,
          color = textColor,
          fontFamily = style.telemetryFontFamily,
          fontSize = (9.5f * style.fontScale).sp,
          fontWeight = FontWeight.SemiBold,
          letterSpacing = 1.0.sp,
          maxLines = 1,
        )
      }

      // 0dp razor micro-bar
      Box(
        modifier = Modifier
          .width(42.dp)
          .height(2.dp)
          .background(TextSilver.copy(alpha = 0.18f)),
      ) {
        Box(
          modifier = Modifier
            .fillMaxWidth(pct / 100f)
            .fillMaxHeight()
            .alpha(barAlpha)
            .background(barColor),
        )
      }
    }
  }
}
