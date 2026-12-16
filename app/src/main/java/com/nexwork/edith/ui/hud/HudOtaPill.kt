package com.nexwork.edith.ui.hud

import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexwork.edith.data.OtaState
import com.nexwork.edith.theme.Crimson
import com.nexwork.edith.theme.CrimsonBright
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.ui.motion.EdithMotion
import com.nexwork.edith.ui.motion.LocalHudReduceMotion
import com.nexwork.edith.ui.motion.hudPressable
import com.nexwork.edith.theme.TextPureWhite
import kotlin.math.roundToInt

private data class OtaHudCopy(
  val eyebrow: String,
  val label: String,
  val badge: String?,
  val dismissible: Boolean,
  val isError: Boolean = false,
  val isScanning: Boolean = false,
)

private fun OtaState.toHudCopy(): OtaHudCopy = when (this) {
  OtaState.Idle -> OtaHudCopy("", "", null, dismissible = false)
  OtaState.Checking -> OtaHudCopy(
    eyebrow = "OTA.LINK // TELEMETRY",
    label = "SCANNING RELEASE",
    badge = "SCAN",
    dismissible = false,
    isScanning = true,
  )
  is OtaState.Available -> OtaHudCopy(
    eyebrow = "OTA.LINK // v${release.versionName} (${release.versionCode})",
    label = "UPDATE AVAILABLE — TAP",
    badge = "TAP",
    dismissible = true,
  )
  is OtaState.Downloading -> OtaHudCopy(
    eyebrow = "OTA.LINK // v${release.versionName}",
    label = "SYNCING PACKAGE",
    badge = "${progress}%",
    dismissible = true,
  )
  is OtaState.ReadyToInstall -> OtaHudCopy(
    eyebrow = "OTA.LINK // v${release.versionName}",
    label = "READY TO INSTALL — TAP",
    badge = "TAP",
    dismissible = true,
  )
  is OtaState.Installing -> OtaHudCopy(
    eyebrow = "OTA.LINK // v${release.versionName}",
    label = "APPLYING UPDATE...",
    badge = "APPLY",
    dismissible = false,
    isScanning = true,
  )
  is OtaState.Installed -> OtaHudCopy(
    eyebrow = "OTA.LINK // v${release.versionName}",
    label = "UPDATE INSTALLED",
    badge = "OK",
    dismissible = false,
  )
  OtaState.UpToDate -> OtaHudCopy(
    eyebrow = "OTA.LINK // SYSTEM",
    label = "SYSTEM CURRENT",
    badge = "SYNC",
    dismissible = true,
  )
  is OtaState.Error -> OtaHudCopy(
    eyebrow = "OTA.LINK // FAULT",
    label = message.uppercase(),
    badge = "ERR",
    dismissible = true,
    isError = true,
  )
}

/**
 * Frameless orbital OTA telemetry rail anchored directly above [HudClock].
 * Matches the current horizon clock language: `OrbitalSlate` / `Crimson` laser-traced
 * baseline, center zenith pip, `drawDecrypt` monospace decode, and left-to-right
 * crimson laser progress without legacy box borders or corner brackets.
 */
@Composable
fun HudOtaPill(
  otaState: OtaState,
  onClick: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  hidden: Boolean = false,
  onMountedChange: (Boolean) -> Unit = {},
) {
  val shouldShow = !hidden && otaState !is OtaState.Idle
  var lastNonIdleState by remember { mutableStateOf<OtaState>(OtaState.Idle) }
  if (otaState !is OtaState.Idle) {
    lastNonIdleState = otaState
  }
  val renderState = if (otaState !is OtaState.Idle) otaState else lastNonIdleState
  val copy = renderState.toHudCopy()

  HudTelemetryRail(
    visible = shouldShow && renderState !is OtaState.Idle,
    eyebrow = copy.eyebrow,
    label = copy.label,
    badge = copy.badge,
    dismissible = copy.dismissible,
    clickEnabled = renderState is OtaState.Available || renderState is OtaState.ReadyToInstall,
    isError = copy.isError,
    isScanning = copy.isScanning,
    progressFraction = if (renderState is OtaState.Downloading) renderState.progress / 100f else null,
    onClick = onClick,
    onDismiss = onDismiss,
    onMountedChange = onMountedChange,
    modifier = modifier,
  )
}

/**
 * Shared frameless Stark HUD orbital telemetry rail matching [HudClock] horizon geometry:
 * center-out laser-traced baseline, zenith pip, `drawDecrypt` monospace decode, optional
 * progress/sweep bar, bold accent action badge, and `×` dismiss.
 */
@Composable
fun HudTelemetryRail(
  visible: Boolean,
  eyebrow: String,
  label: String,
  badge: String?,
  dismissible: Boolean,
  onClick: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  clickEnabled: Boolean = true,
  isError: Boolean = false,
  isScanning: Boolean = false,
  progressFraction: Float? = null,
  onMountedChange: (Boolean) -> Unit = {},
) {
  val revealAnim = remember { Animatable(0f) }
  var mounted by remember { mutableStateOf(visible) }
  var isDismissing by remember { mutableStateOf(false) }
  val currentOnMountedChange = rememberUpdatedState(onMountedChange)

  LaunchedEffect(mounted) {
    currentOnMountedChange.value(mounted)
  }

  LaunchedEffect(visible) {
    if (visible) {
      isDismissing = false
      mounted = true
      val showMs = ((1f - revealAnim.value).coerceIn(0f, 1f) * 420f).roundToInt().coerceAtLeast(1)
      revealAnim.animateTo(1f, tween(showMs, easing = LinearEasing))
    } else if (mounted) {
      isDismissing = true
      val hideMs = (revealAnim.value.coerceIn(0f, 1f) * 300f).roundToInt().coerceAtLeast(1)
      revealAnim.animateTo(0f, tween(hideMs, easing = LinearEasing))
      mounted = false
      isDismissing = false
    }
  }

  if (!mounted) return

  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current
  val launcherStyle = LocalLauncherStyle.current
  val styleState = rememberUpdatedState(launcherStyle)
  val accentColor = rememberUpdatedState(launcherStyle.accent)

  val reduceMotion = LocalHudReduceMotion.current
  val animatedProgressState = animateFloatAsState(
    targetValue = (progressFraction ?: 0f).coerceIn(0f, 1f),
    animationSpec = EdithMotion.stateSpec(reduceMotion, EdithMotion.PROGRESS_MS),
    label = "hudRailProgress",
  )

  val sweepPhaseState = if (isScanning && progressFraction == null && !reduceMotion) {
    val sweepTransition = rememberInfiniteTransition(label = "hudRailSweep")
    sweepTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "hudRailSweepPhase",
    )
  } else {
    null
  }

  val eyebrowPaint = remember(density, launcherStyle.telemetryTypeface, launcherStyle.fontScale) {
    monoPaint(density, 7.5f, 1.1f, Paint.Align.LEFT, 180, launcherStyle.telemetryTypeface, launcherStyle.fontScale)
  }
  val labelPaint = remember(density, launcherStyle.canvasBoldTypeface, launcherStyle.fontScale) {
    TextPaint(monoPaint(density, 10.5f, 0.9f, Paint.Align.LEFT, 255, launcherStyle.canvasBoldTypeface, launcherStyle.fontScale))
  }
  val rowInteraction = remember { MutableInteractionSource() }
  val dismissInteraction = remember { MutableInteractionSource() }

  val reveal = revealAnim.value
  val contentAlpha = if (isDismissing) {
    val d = (1f - reveal).coerceIn(0f, 1f)
    1f - hudEaseInCubic(phase(d, 0.00f, 0.48f))
  } else {
    hudEaseOutCubic(phase(reveal, 0.28f, 0.72f))
  }
  val rightSlidePx = with(density) {
    if (isDismissing) {
      (1f - contentAlpha) * 4.dp.toPx()
    } else {
      (1f - hudEaseOutCubic(phase(reveal, 0.34f, 0.96f))) * 6.dp.toPx()
    }
  }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .height(44.dp)
      .graphicsLayer { alpha = if (reveal <= 0.001f) 0f else 1f }
      .hudPressable(
        interactionSource = rowInteraction,
        enabled = !isDismissing && clickEnabled,
        contentDescription = listOfNotNull(eyebrow, label, badge).joinToString(", "),
        stateDescription = if (!clickEnabled) label else null,
        onClickLabel = if (clickEnabled) "Open update action" else null,
      ) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
      }
      .drawBehind {
        if (reveal <= 0.001f) return@drawBehind
        val cx = size.width * 0.5f
        val baselineY = size.height - 4.dp.toPx()
        val halfSpan = cx
        val strokeBase = 1.dp.toPx()
        val strokeFill = 1.6.dp.toPx()

        val trace: Float
        val lineAlpha: Float
        val sparkAlpha: Float
        val decryptP: Float
        val textAlpha: Float
        val textSlideY: Float

        if (isDismissing) {
          val d = (1f - reveal).coerceIn(0f, 1f)
          textAlpha = 1f - hudEaseInCubic(phase(d, 0.00f, 0.48f))
          decryptP = 1f
          textSlideY = (1f - textAlpha) * 3.dp.toPx()
          trace = 1f - hudEaseInCubic(phase(d, 0.36f, 0.94f))
          lineAlpha = (trace * 4.5f).coerceIn(0f, 1f)
          sparkAlpha = if (d >= 0.86f) 1f - phase(d, 0.88f, 1.00f) else 0f
        } else {
          trace = hudEaseOutCubic(phase(reveal, 0.00f, 0.52f))
          lineAlpha = 1f
          sparkAlpha = if (reveal < 0.22f) 1f - phase(reveal, 0.08f, 0.22f) else 0f
          decryptP = phase(reveal, 0.28f, 0.92f)
          textAlpha = hudEaseOutCubic(phase(reveal, 0.28f, 0.72f))
          textSlideY = (1f - textAlpha) * 4.dp.toPx()
        }

        // 1. Center-out traced orbital baseline + laser tips / zenith spark
        val activeStyle = styleState.value
        val activeAccent = accentColor.value
        val activeStrokeAccent = if (isError) activeStyle.semanticDangerGraphic else activeStyle.graphicAccent
        val activeDim = activeStrokeAccent.copy(alpha = activeStyle.railAlpha * 0.58f)
        if (trace > 0.01f) {
          val leftX = cx - halfSpan * trace
          val rightX = cx + halfSpan * trace
          val baseColor = activeStrokeAccent.copy(alpha = activeStyle.railAlpha * lineAlpha)
          drawLine(
            color = baseColor,
            start = Offset(leftX, baselineY),
            end = Offset(rightX, baselineY),
            strokeWidth = strokeBase,
            cap = StrokeCap.Round,
          )

          if (trace in 0.02f..0.985f) {
            drawCircle(activeAccent.copy(alpha = 0.35f * lineAlpha), 4.0f.dp.toPx(), Offset(leftX, baselineY))
            drawCircle(Color.White.copy(alpha = 0.92f * lineAlpha), 1.4f.dp.toPx(), Offset(leftX, baselineY))
            drawCircle(activeAccent.copy(alpha = 0.35f * lineAlpha), 4.0f.dp.toPx(), Offset(rightX, baselineY))
            drawCircle(Color.White.copy(alpha = 0.92f * lineAlpha), 1.4f.dp.toPx(), Offset(rightX, baselineY))
          } else if (progressFraction != null && trace >= 0.985f) {
            // Left-to-right laser progress bar
            val fillX = (size.width * animatedProgressState.value).coerceAtLeast(2.dp.toPx())
            drawLine(
              color = activeAccent.copy(alpha = lineAlpha),
              start = Offset(0f, baselineY),
              end = Offset(fillX, baselineY),
              strokeWidth = strokeFill,
              cap = StrokeCap.Round,
            )
            drawCircle(activeAccent.copy(alpha = 0.38f * lineAlpha), 4.2f.dp.toPx(), Offset(fillX, baselineY))
            drawCircle(TextPureWhite.copy(alpha = 0.95f * lineAlpha), 1.5f.dp.toPx(), Offset(fillX, baselineY))
          } else if (isScanning && trace >= 0.985f) {
            // Sweeping laser pulse along the baseline during scan/apply
            val pulseCenter = size.width * (sweepPhaseState?.value ?: 0f)
            val pulseHalf = size.width * 0.14f
            val pStart = (pulseCenter - pulseHalf).coerceIn(0f, size.width)
            val pEnd = (pulseCenter + pulseHalf).coerceAtInCompat(0f, size.width)
            drawLine(
              color = activeAccent.copy(alpha = 0.9f * lineAlpha),
              start = Offset(pStart, baselineY),
              end = Offset(pEnd, baselineY),
              strokeWidth = strokeFill,
              cap = StrokeCap.Round,
            )
            drawCircle(activeAccent.copy(alpha = 0.35f * lineAlpha), 4.0f.dp.toPx(), Offset(pulseCenter, baselineY))
            drawCircle(TextPureWhite.copy(alpha = 0.92f * lineAlpha), 1.4f.dp.toPx(), Offset(pulseCenter, baselineY))
          } else if (trace >= 0.985f) {
            // Center zenith telemetry pip aligned with HudClock axis
            val pipAlpha = textAlpha * 0.92f
            drawCircle(activeDim.copy(alpha = 0.45f * pipAlpha), 4.0f.dp.toPx(), Offset(cx, baselineY))
            drawCircle(
              color = activeAccent.copy(alpha = pipAlpha),
              radius = 1.8f.dp.toPx(),
              center = Offset(cx, baselineY),
            )
          }
        }

        if (sparkAlpha > 0.01f) {
          drawCircle(activeAccent.copy(alpha = 0.38f * sparkAlpha), 4.6f.dp.toPx(), Offset(cx, baselineY))
          drawCircle(Color.White.copy(alpha = 0.95f * sparkAlpha), 1.6f.dp.toPx(), Offset(cx, baselineY))
        }

        // 2. Left-aligned micro-eyebrow and primary readout matching HudClock monospace style
        if (textAlpha > 0.005f) {
          val rightReserve = when {
            badge != null && dismissible -> 96.dp.toPx()
            badge != null -> 56.dp.toPx()
            dismissible -> 40.dp.toPx()
            else -> 0f
          }
          val availWidth = (size.width - rightReserve).coerceAtLeast(48.dp.toPx())

          eyebrowPaint.color = android.graphics.Color.argb(
            (180f * textAlpha).roundToInt().coerceIn(0, 180),
            203,
            213,
            225,
          )
          val eyebrowBaseline = centerBaseline(eyebrowPaint, 8.dp.toPx()) + textSlideY
          if (isDismissing) {
            drawContext.canvas.nativeCanvas.drawText(eyebrow, 0f, eyebrowBaseline, eyebrowPaint)
          } else {
            drawDecrypt(eyebrow, decryptP, 31, eyebrowPaint, 0f, eyebrowBaseline)
          }

          val fittedLabel = TextUtils.ellipsize(
            label,
            labelPaint,
            availWidth,
            TextUtils.TruncateAt.END,
          ).toString()
          val alphaInt = (255f * textAlpha).roundToInt().coerceIn(0, 255)
          labelPaint.color = if (isError) {
            android.graphics.Color.argb(alphaInt, 255, 77, 94)
          } else {
            android.graphics.Color.argb(alphaInt, 248, 250, 252)
          }
          val labelBaseline = centerBaseline(labelPaint, 24.dp.toPx()) + textSlideY
          if (isDismissing) {
            drawContext.canvas.nativeCanvas.drawText(fittedLabel, 0f, labelBaseline, labelPaint)
          } else {
            drawDecrypt(fittedLabel, decryptP, 47, labelPaint, 0f, labelBaseline)
          }
        }
      },
  ) {
    Row(
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(bottom = 11.dp)
        .graphicsLayer {
          alpha = contentAlpha
          translationX = rightSlidePx
        },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (badge != null) {
        Text(
          text = badge,
          color = if (isError) CrimsonBright else launcherStyle.accent,
          fontFamily = launcherStyle.fontFamily,
          fontSize = (11f * launcherStyle.fontScale).sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = 1.sp,
        )
      }
      if (dismissible) {
        Spacer(Modifier.size(4.dp))
        Box(
          modifier = Modifier
            .requiredSize(44.dp)
            .hudPressable(
              interactionSource = dismissInteraction,
              enabled = !isDismissing,
              contentDescription = "Dismiss update notice",
            ) {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onDismiss()
            },
          contentAlignment = Alignment.CenterEnd,
        ) {
          Text(
            text = "×",
            color = TextPureWhite.copy(alpha = 0.65f),
            fontFamily = launcherStyle.telemetryFontFamily,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
          )
        }
      }
    }
  }
}

private fun Float.coerceAtInCompat(min: Float, max: Float): Float = coerceIn(min, max)
