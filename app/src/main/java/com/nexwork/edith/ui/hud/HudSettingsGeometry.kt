package com.nexwork.edith.ui.hud

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexwork.edith.ui.layout.LauncherResponsive
import kotlin.math.asin
import kotlin.math.tan

/**
 * Shared pixel-exact geometry derived from screen dimensions and the orbital globe horizon
 * projection in `HudClock.kt`, ensuring Stage 1 sunken root cards and Stage 2/3 laser origins
 * align to the pixel across both layers.
 */
internal class SettingsTreeGeometry(
  screenWidth: Dp,
  screenHeight: Dp,
  density: Density,
) {
  val widthDp: Dp = screenWidth
  val fullW: Float
  val fullH: Float
  val cx: Float

  val arcZenithY: Float
  val arcRadius: Float
  val arcCenterY: Float
  val maxThetaRad: Float
  val maxThetaDeg: Float

  val sideMarginDp: Dp = 14.dp
  val boxGapDp: Dp = 10.dp
  val settingsContentWidthDp: Dp = LauncherResponsive.settingsContentWidth(screenWidth, sideMarginDp)
  val rootBoxWDp: Dp = ((settingsContentWidthDp - boxGapDp * 2) / 3f).coerceAtLeast(88.dp)
  val rootBoxHDp: Dp = 78.dp
  val rootRowLeftDp: Dp = ((screenWidth - (rootBoxWDp * 3 + boxGapDp * 2)) * 0.5f).coerceAtLeast(0.dp)
  val overlayContentWidthDp: Dp = screenWidth.coerceAtMost(LauncherResponsive.ContentMaxWidth)
  val overlayOriginXDp: Dp = ((screenWidth - overlayContentWidthDp) * 0.5f).coerceAtLeast(0.dp)
  val rootRowTopDp: Dp

  val rootRowTopY: Float
  val rootRowBottomY: Float
  val rootRowCenterY: Float
  val rootBoxW: Float
  val rootBoxH: Float
  val sideMarginPx: Float
  val rootRowLeftPx: Float
  val boxGapPx: Float
  val rootStemSplitY: Float
  val rootDropPx: Float

  init {
    with(density) {
      fullW = screenWidth.toPx().coerceAtLeast(1f)
      fullH = screenHeight.toPx().coerceAtLeast(1f)
      cx = fullW * 0.5f

      val globeApexDp = screenHeight * 0.54f
      val clockTopDp = (globeApexDp - 82.dp).coerceAtLeast(66.dp)
      val arcZenithDp = clockTopDp + 72.dp
      arcZenithY = arcZenithDp.toPx()

      val aspect = fullW / fullH
      val tanHalfFov = tan(Math.toRadians(22.5)).toFloat()
      val halfH = 280f * tanHalfFov
      val apexWorldY = -10f - 0.10f * halfH
      val horizonScale = (aspect * 2.18f).coerceIn(0.86f, 1.22f)
      val globeWorldRadius = 75f * horizonScale
      val globeWorldY = apexWorldY - globeWorldRadius
      val dyCam = globeWorldY - 15f
      val zCam = -dyCam * 0.08893f + 280f * 0.99604f
      val globeScreenRadius = (globeWorldRadius / zCam) * (fullH * 0.5f / tanHalfFov)

      arcRadius = globeScreenRadius + 10.dp.toPx()
      val arcHalfSpan = cx.coerceAtMost(arcRadius * 0.985f)
      arcCenterY = arcZenithY + arcRadius
      maxThetaRad = asin((arcHalfSpan / arcRadius).coerceIn(-1f, 1f))
      maxThetaDeg = Math.toDegrees(maxThetaRad.toDouble()).toFloat()

      rootRowTopDp = (arcZenithDp - 196.dp).coerceAtLeast(88.dp)
      rootRowTopY = rootRowTopDp.toPx()
      rootBoxW = rootBoxWDp.toPx()
      rootBoxH = rootBoxHDp.toPx()
      sideMarginPx = sideMarginDp.toPx()
      rootRowLeftPx = rootRowLeftDp.toPx()
      boxGapPx = boxGapDp.toPx()
      rootRowBottomY = rootRowTopY + rootBoxH
      rootRowCenterY = rootRowTopY + rootBoxH * 0.5f
      rootStemSplitY = rootRowBottomY + 32.dp.toPx()
      rootDropPx = 135.dp.toPx()
    }
  }

  fun rootCardCenterX(index: Int): Float =
    rootRowLeftPx + index * (rootBoxW + boxGapPx) + rootBoxW * 0.5f

  fun sunkenCardTopCenter(index: Int): Offset {
    val rawCx = rootCardCenterX(index)
    val mappedX = cx + (rawCx - cx) * ROOT_COLLAPSED_SCALE
    val mappedY = rootRowCenterY + rootDropPx + (rootRowTopY - rootRowCenterY) * ROOT_COLLAPSED_SCALE
    return Offset(mappedX, mappedY)
  }
}

@Composable
internal fun rememberSettingsGeometry(
  screenWidth: Dp,
  screenHeight: Dp,
): SettingsTreeGeometry {
  val density = LocalDensity.current
  return remember(screenWidth, screenHeight, density) {
    SettingsTreeGeometry(screenWidth, screenHeight, density)
  }
}
