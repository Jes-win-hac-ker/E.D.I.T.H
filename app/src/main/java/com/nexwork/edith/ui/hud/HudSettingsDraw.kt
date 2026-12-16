package com.nexwork.edith.ui.hud

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.nexwork.edith.theme.LauncherStyleTokens
import kotlin.math.hypot

// ------------------------------------------------------------------
// Canvas Kinetic Laser-Trace & Bracket Helpers
// ------------------------------------------------------------------

internal fun DrawScope.drawHudContainerFrame(
  left: Float,
  top: Float,
  width: Float,
  height: Float,
  progress: Float,
  accent: Color,
  style: LauncherStyleTokens,
) {
  if (width <= 2f || height <= 2f || progress <= 0.005f) return
  val stroke = 1.dp.toPx()
  val bar = 1.2f.dp.toPx()
  val halfPerim = (width + height).coerceAtLeast(1f)
  val midCorner = width / halfPerim
  val cornerAt = floatArrayOf(0f, midCorner, 0f, midCorner)
  val plateClip = hudEaseOutCubic(phase(progress, 0f, 0.28f))
  val plateBrush = Brush.verticalGradient(
    listOf(style.voidTop.copy(alpha = 0.92f), style.voidBottom.copy(alpha = 0.92f)),
  )
  val sheenBrush = Brush.verticalGradient(
    listOf(accent.copy(alpha = style.plateTintAlpha * 0.85f), Color.Transparent),
  )

  withTransform({ translate(left, top) }) {
    if (plateClip < 0.999f) {
      clipRect(right = width * plateClip) {
        drawRect(brush = plateBrush, size = Size(width, height))
        drawRect(brush = sheenBrush, size = Size(width, height))
      }
    } else {
      drawRect(brush = plateBrush, size = Size(width, height))
      drawRect(brush = sheenBrush, size = Size(width, height))
    }
    drawCompactHudBrackets(
      trace = progress,
      cornerAt = cornerAt,
      barPx = bar,
      scale = 0.85f,
      tint = Color.White.copy(alpha = 0.94f),
      trTint = accent.copy(alpha = style.focusedBorderAlpha),
      blTint = accent.copy(alpha = style.idleBorderAlpha),
      wOverride = width,
      hOverride = height,
    )
    drawDualTracedRect(
      width = (width - stroke).coerceAtLeast(1f),
      height = (height - stroke).coerceAtLeast(1f),
      progress = progress,
      strokeWidth = stroke,
      color = accent.copy(alpha = style.focusedBorderAlpha * 0.92f),
      head = if (progress in 0.02f..0.98f) 1f else 0f,
    )
  }
}

internal fun DrawScope.drawDualTracedRect(
  width: Float,
  height: Float,
  progress: Float,
  strokeWidth: Float,
  color: Color,
  head: Float = 0f,
) {
  if (width <= 0f || height <= 0f || progress <= 0f) return
  val inset = strokeWidth * 0.5f
  val x0 = inset
  val y0 = inset
  val remain = (width + height) * progress.coerceIn(0f, 1f)

  // Beam 1: Top-Left -> Top-Right -> Bottom-Right
  val topLen = minOf(remain, width)
  val topEnd = Offset(x0 + topLen, y0)
  drawLine(color, Offset(x0, y0), topEnd, strokeWidth, cap = StrokeCap.Round)
  var tip1 = topEnd
  val rem1 = remain - topLen
  if (rem1 > 0f) {
    val rightLen = minOf(rem1, height)
    tip1 = Offset(x0 + width, y0 + rightLen)
    drawLine(color, Offset(x0 + width, y0), tip1, strokeWidth, cap = StrokeCap.Round)
  }

  // Beam 2: Bottom-Right -> Bottom-Left -> Top-Left
  val bottomLen = minOf(remain, width)
  val bottomEnd = Offset(x0 + width - bottomLen, y0 + height)
  drawLine(color, Offset(x0 + width, y0 + height), bottomEnd, strokeWidth, cap = StrokeCap.Round)
  var tip2 = bottomEnd
  val rem2 = remain - bottomLen
  if (rem2 > 0f) {
    val leftLen = minOf(rem2, height)
    tip2 = Offset(x0, y0 + height - leftLen)
    drawLine(color, Offset(x0, y0 + height), tip2, strokeWidth, cap = StrokeCap.Round)
  }

  if (head > 0f && progress < 1f) {
    drawCircle(Color.White.copy(alpha = 0.20f * head), strokeWidth * 4.5f, tip1)
    drawCircle(Color.White.copy(alpha = 0.92f * head), strokeWidth * 1.4f, tip1)
    drawCircle(Color.White.copy(alpha = 0.20f * head), strokeWidth * 4.5f, tip2)
    drawCircle(Color.White.copy(alpha = 0.92f * head), strokeWidth * 1.4f, tip2)
  }
}

internal fun DrawScope.drawLaserTip(pos: Offset, accent: Color) {
  drawCircle(accent.copy(alpha = 0.36f), 4.2f.dp.toPx(), pos)
  drawCircle(Color.White.copy(alpha = 0.95f), 1.5f.dp.toPx(), pos)
}

internal fun DrawScope.drawOrthogonalPolyline(
  points: List<Offset>,
  progress: Float,
  color: Color,
  strokeWidth: Float,
): Offset {
  if (points.size < 2 || progress <= 0f) return points.firstOrNull() ?: Offset.Zero
  var totalLen = 0f
  val segLens = FloatArray(points.size - 1)
  for (i in 0 until points.size - 1) {
    val len = hypot(points[i + 1].x - points[i].x, points[i + 1].y - points[i].y)
    segLens[i] = len
    totalLen += len
  }
  if (totalLen <= 0.01f) return points.last()

  var remaining = totalLen * progress.coerceIn(0f, 1f)
  val drawPath = Path().apply { moveTo(points[0].x, points[0].y) }
  var tip = points[0]
  for (i in 0 until points.size - 1) {
    val len = segLens[i]
    val p1 = points[i]
    val p2 = points[i + 1]
    if (remaining >= len) {
      drawPath.lineTo(p2.x, p2.y)
      tip = p2
      remaining -= len
    } else {
      val f = if (len > 0f) (remaining / len).coerceIn(0f, 1f) else 0f
      tip = Offset(p1.x + (p2.x - p1.x) * f, p1.y + (p2.y - p1.y) * f)
      drawPath.lineTo(tip.x, tip.y)
      break
    }
  }
  drawPath(
    path = drawPath,
    color = color,
    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
  )
  return tip
}
