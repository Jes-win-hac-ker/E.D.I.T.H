package com.nexwork.edith.ui.hud

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.theme.TextSilver
import kotlin.math.roundToInt

/**
 * Compact HUD card primitive inheriting `HudAppCard`'s visual and kinetic DNA:
 * flat sharp dark-glass gradient fill wiped behind the trace, clockwise `drawTracedRect` perimeter
 * with laser head, scaled asymmetric `drawHudCornerBrackets` snapping onto the 4 corners via
 * `cornerAt`, and `monoPaint` + `drawDecrypt` cipher noise text reveal.
 */
@Composable
internal fun CompactHudCard(
  title: String,
  reveal: () -> Float,
  accent: Color,
  modifier: Modifier = Modifier,
  eyebrow: String? = null,
  badge: String? = null,
  swatchColor: Color? = null,
  pipColor: Color? = null,
  focused: Boolean = false,
  centerText: Boolean = false,
  titleSizeSp: Float = 11.2f,
  titleTypefaceOverride: Typeface? = null,
  enabled: Boolean = true,
  onClick: (() -> Unit)? = null,
) {
  val density = LocalDensity.current
  val style = LocalLauncherStyle.current
  val curStyle = rememberUpdatedState(style)
  val curAccent = rememberUpdatedState(accent)
  val curFocused = rememberUpdatedState(focused)
  val curSwatch = rememberUpdatedState(swatchColor)
  val curPip = rememberUpdatedState(pipColor)
  val curTitle = rememberUpdatedState(title)
  val curEyebrow = rememberUpdatedState(eyebrow)
  val curBadge = rememberUpdatedState(badge)
  val curCenter = rememberUpdatedState(centerText)
  val curTitleOverride = rememberUpdatedState(titleTypefaceOverride)

  val resolvedTitleTf = titleTypefaceOverride ?: style.canvasBoldTypeface
  val eyebrowPaint = remember(density, style.telemetryTypeface, style.fontScale) {
    monoPaint(density, 7.8f, 0.9f, Paint.Align.LEFT, 165, style.telemetryTypeface, style.fontScale)
  }
  val titlePaint = remember(density, titleSizeSp, resolvedTitleTf, style.fontScale) {
    monoPaint(density, titleSizeSp, 0.9f, Paint.Align.LEFT, 255, resolvedTitleTf, style.fontScale)
  }
  val badgePaint = remember(density, style.telemetryTypeface, style.fontScale) {
    monoPaint(density, 8.2f, 0.8f, Paint.Align.LEFT, 220, style.telemetryTypeface, style.fontScale)
  }

  val clickMod = if (onClick != null) {
    Modifier.clickable(
      interactionSource = remember { MutableInteractionSource() },
      indication = null,
      enabled = enabled,
      onClick = onClick,
    )
  } else {
    Modifier
  }

  Box(
    modifier = modifier
      .then(clickMod)
      .drawWithCache {
        val cachedStyle = curStyle.value
        val overrideTf = curTitleOverride.value
        eyebrowPaint.typeface = cachedStyle.telemetryTypeface
        titlePaint.typeface = overrideTf ?: cachedStyle.canvasBoldTypeface
        badgePaint.typeface = cachedStyle.telemetryTypeface
        val tText = curTitle.value
        val eText = curEyebrow.value
        val bText = curBadge.value
        val centered = curCenter.value
        val hasSwatch = curSwatch.value != null
        val hasPip = curPip.value != null

        val stroke = 1.dp.toPx()
        val bar = 1.15f.dp.toPx()
        val keylineW = (size.width - stroke).coerceAtLeast(1f)
        val keylineH = (size.height - stroke).coerceAtLeast(1f)
        val halfPerim = (size.width + size.height).coerceAtLeast(1f)
        val midCorner = size.width / halfPerim
        val cornerAt = floatArrayOf(0f, midCorner, 0f, midCorner)
        val bracketScale = minOf(
          size.width / 150f.dp.toPx(),
          size.height / 72f.dp.toPx(),
        ).coerceIn(0.30f, 0.86f)

        val padX = if (size.width < 88.dp.toPx()) 6.dp.toPx() else 9.dp.toPx()
        val swatchSize = 7.dp.toPx()
        val pipSize = 5.dp.toPx()

        val textLeft = if (hasSwatch) padX + swatchSize + 6.dp.toPx() else padX
        val badgeWidth = if (bText != null) badgePaint.measureText(bText) else 0f
        val badgeX = size.width - padX - badgeWidth

        val titleRight = when {
          bText != null && eText == null -> (badgeX - 5.dp.toPx()).coerceAtLeast(textLeft + 8f)
          else -> (size.width - padX).coerceAtLeast(textLeft + 8f)
        }
        val eyebrowRight = when {
          bText != null && eText != null -> (badgeX - 5.dp.toPx()).coerceAtLeast(textLeft + 8f)
          hasPip && eText != null -> (size.width - padX - pipSize - 4.dp.toPx()).coerceAtLeast(textLeft + 8f)
          else -> (size.width - padX).coerceAtLeast(textLeft + 8f)
        }

        val availTitleW = (titleRight - textLeft).coerceAtLeast(8f)
        val shownTitle = if (titlePaint.measureText(tText) <= availTitleW) {
          tText
        } else {
          val titleAdvance = (titlePaint.measureText("MM") - titlePaint.measureText("M")).coerceAtLeast(1f)
          val maxTitleChars = (availTitleW / titleAdvance).toInt().coerceAtLeast(1)
          if (maxTitleChars <= 1) "…" else tText.take(maxTitleChars - 1) + "…"
        }

        val shownEyebrow = eText?.let { raw ->
          val availEyebrowW = (eyebrowRight - textLeft).coerceAtLeast(8f)
          if (eyebrowPaint.measureText(raw) <= availEyebrowW) {
            raw
          } else {
            val eAdvance = (eyebrowPaint.measureText("MM") - eyebrowPaint.measureText("M")).coerceAtLeast(1f)
            val maxE = (availEyebrowW / eAdvance).toInt().coerceAtLeast(1)
            if (maxE <= 1) "…" else raw.take(maxE - 1) + "…"
          }
        }

        val titleX = if (centered) {
          ((size.width - titlePaint.measureText(shownTitle)) * 0.5f).coerceAtLeast(padX)
        } else {
          textLeft
        }
        val eyebrowBaseline = centerBaseline(eyebrowPaint, size.height * 0.30f)
        val titleBaseline = centerBaseline(
          titlePaint,
          if (shownEyebrow != null) size.height * 0.67f else size.height * 0.52f,
        )
        val badgeBaseline = centerBaseline(
          badgePaint,
          if (shownEyebrow != null) size.height * 0.30f else size.height * 0.52f,
        )
        val swatchTop = (size.height - swatchSize) * 0.5f
        val pipTop = if (shownEyebrow != null) 8.dp.toPx() else (size.height - pipSize) * 0.5f
        val seed = (tText.hashCode() * 31) + (eText?.hashCode() ?: 0)

        onDrawBehind {
          val p = reveal().coerceIn(0f, 1f)
          if (p <= 0.001f) return@onDrawBehind

          val isFocused = curFocused.value
          val activeStyle = curStyle.value
          val activeAccent = curAccent.value
          val trace = phase(p, 0f, 1.00f)
          val plateClip = hudEaseOutCubic(phase(p, 0f, 0.30f))
          val eyebrowP = phase(p, 0.08f, 0.46f)
          val titleP = phase(p, 0.12f, 0.58f)
          val badgeP = phase(p, 0.18f, 0.64f)
          val pipP = phase(p, 0.06f, 0.38f)

          val plateAlpha = if (isFocused) 0.90f else 0.78f
          val plateBrush = Brush.verticalGradient(
            listOf(activeStyle.voidTop.copy(alpha = plateAlpha), activeStyle.voidBottom.copy(alpha = plateAlpha)),
          )
          val sheenBrush = Brush.verticalGradient(
            listOf(
              activeAccent.copy(alpha = if (isFocused) activeStyle.plateTintAlpha * 1.45f else activeStyle.plateTintAlpha * 0.55f),
              Color.Transparent,
            ),
          )
          if (plateClip < 0.999f) {
            clipRect(right = size.width * plateClip) {
              drawRect(brush = plateBrush)
              drawRect(brush = sheenBrush)
            }
          } else {
            drawRect(brush = plateBrush)
            drawRect(brush = sheenBrush)
          }

          curSwatch.value?.let { sw ->
            if (pipP > 0f) {
              drawRect(
                color = sw.copy(alpha = (if (isFocused) 1f else 0.78f) * pipP),
                topLeft = Offset(padX, swatchTop),
                size = Size(swatchSize, swatchSize),
              )
            }
          }

          curPip.value?.let { pip ->
            if (pipP > 0f) {
              drawRect(
                color = pip.copy(alpha = pip.alpha * pipP),
                topLeft = Offset(size.width - padX - pipSize, pipTop),
                size = Size(pipSize, pipSize),
              )
            }
          }

          if (shownEyebrow != null && eyebrowP > 0f) {
            val eColor = if (isFocused) activeAccent else TextSilver.copy(alpha = 0.68f)
            eyebrowPaint.color = android.graphics.Color.argb(
              (255 * eColor.alpha).roundToInt(),
              (eColor.red * 255).roundToInt(),
              (eColor.green * 255).roundToInt(),
              (eColor.blue * 255).roundToInt(),
            )
            drawDecrypt(shownEyebrow, eyebrowP, seed + 17, eyebrowPaint, textLeft, eyebrowBaseline)
          }

          if (titleP > 0f) {
            titlePaint.color = if (centered && isFocused) {
              android.graphics.Color.argb(
                255,
                (activeAccent.red * 255).roundToInt(),
                (activeAccent.green * 255).roundToInt(),
                (activeAccent.blue * 255).roundToInt(),
              )
            } else {
              android.graphics.Color.argb(if (isFocused) 255 else 235, 248, 250, 252)
            }
            drawDecrypt(
              text = shownTitle,
              progress = titleP,
              seed = seed,
              paint = titlePaint,
              x = titleX,
              baseline = titleBaseline,
              jitter = titlePaint.textSize * 0.05f,
            )
          }

          if (bText != null && badgeP > 0f) {
            val bColor = if (isFocused) activeAccent else TextSilver.copy(alpha = 0.72f)
            badgePaint.color = android.graphics.Color.argb(
              (255 * bColor.alpha).roundToInt(),
              (bColor.red * 255).roundToInt(),
              (bColor.green * 255).roundToInt(),
              (bColor.blue * 255).roundToInt(),
            )
            drawDecrypt(bText, badgeP, seed + 43, badgePaint, badgeX, badgeBaseline)
          }

          val bracketTint = Color.White.copy(alpha = if (isFocused) 0.96f else 0.56f)
          drawCompactHudBrackets(
            trace = trace,
            cornerAt = cornerAt,
            barPx = bar,
            scale = bracketScale,
            tint = bracketTint,
            trTint = if (isFocused) activeAccent.copy(alpha = activeStyle.focusedBorderAlpha) else activeAccent.copy(alpha = activeStyle.idleBorderAlpha),
            blTint = if (isFocused) activeAccent.copy(alpha = activeStyle.idleBorderAlpha) else bracketTint,
          )

          drawDualTracedRect(
            width = keylineW,
            height = keylineH,
            progress = trace,
            strokeWidth = stroke,
            color = if (isFocused) {
              activeAccent.copy(alpha = activeStyle.focusedBorderAlpha)
            } else {
              activeAccent.copy(alpha = activeStyle.idleBorderAlpha * 0.72f)
            },
            head = if (trace in 0.02f..0.98f) 1f else 0f,
          )
        }
      },
  )
}

@Composable
internal fun HudHeaderDecryptBlock(
  eyebrow: String,
  title: String,
  reveal: () -> Float,
  accent: Color,
) {
  val density = LocalDensity.current
  val style = LocalLauncherStyle.current
  val curStyle = rememberUpdatedState(style)
  val curAccent = rememberUpdatedState(accent)
  val curEyebrow = rememberUpdatedState(eyebrow)
  val curTitle = rememberUpdatedState(title)
  val eyebrowPaint = remember(density, style.telemetryTypeface, style.fontScale) {
    monoPaint(density, 8.5f, 1.0f, Paint.Align.LEFT, 255, style.telemetryTypeface, style.fontScale)
  }
  val titlePaint = remember(density, style.canvasBoldTypeface, style.fontScale) {
    monoPaint(density, 13.5f, 1.1f, Paint.Align.LEFT, 255, style.canvasBoldTypeface, style.fontScale)
  }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(34.dp)
      .drawWithCache {
        val cachedStyle = curStyle.value
        eyebrowPaint.typeface = cachedStyle.telemetryTypeface
        titlePaint.typeface = cachedStyle.canvasBoldTypeface
        val eText = curEyebrow.value
        val tText = curTitle.value
        val eBase = centerBaseline(eyebrowPaint, size.height * 0.28f)
        val tBase = centerBaseline(titlePaint, size.height * 0.74f)
        val shownTitle = if (titlePaint.measureText(tText) <= size.width) {
          tText
        } else {
          val advance = (titlePaint.measureText("MM") - titlePaint.measureText("M")).coerceAtLeast(1f)
          val maxChars = (size.width / advance).toInt().coerceAtLeast(1)
          tText.take((maxChars - 1).coerceAtLeast(1)) + "…"
        }
        val seed = eText.hashCode() + tText.hashCode()

        onDrawBehind {
          val p = reveal().coerceIn(0f, 1f)
          if (p <= 0.001f) return@onDrawBehind
          val ac = curAccent.value
          eyebrowPaint.color = android.graphics.Color.argb(
            255,
            (ac.red * 255).roundToInt(),
            (ac.green * 255).roundToInt(),
            (ac.blue * 255).roundToInt(),
          )
          val eP = phase(p, 0f, 0.70f)
          val tP = phase(p, 0.18f, 1.0f)
          if (eP > 0f) drawDecrypt(eText, eP, seed, eyebrowPaint, 0f, eBase)
          if (tP > 0f) drawDecrypt(shownTitle, tP, seed + 13, titlePaint, 0f, tBase, jitter = titlePaint.textSize * 0.04f)
        }
      },
  )
}

@Composable
internal fun HudMicroLabel(
  text: String,
  reveal: () -> Float,
) {
  val density = LocalDensity.current
  val style = LocalLauncherStyle.current
  val curStyle = rememberUpdatedState(style)
  val curText = rememberUpdatedState(text)
  val paint = remember(density, style.telemetryTypeface, style.fontScale) {
    monoPaint(density, 8.2f, 0.9f, Paint.Align.LEFT, 168, style.telemetryTypeface, style.fontScale)
  }
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(14.dp)
      .drawWithCache {
        paint.typeface = curStyle.value.telemetryTypeface
        val label = curText.value
        val base = centerBaseline(paint, size.height * 0.5f)
        val seed = label.hashCode()
        onDrawBehind {
          val p = reveal().coerceIn(0f, 1f)
          if (p > 0.01f) drawDecrypt(label, p, seed, paint, 0f, base)
        }
      },
  )
}
