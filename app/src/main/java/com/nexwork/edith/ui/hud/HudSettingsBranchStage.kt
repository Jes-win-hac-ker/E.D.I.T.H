package com.nexwork.edith.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.nexwork.edith.theme.LocalLauncherStyle

/**
 * Shared two-column orthogonal HUD tree stage used identically by Branch 01 (`LAUNCHER`) and
 * Branch 02 (`JARVIS`), originating laser geometry from the sunken root card's top center into
 * 5 left-rail [CompactHudCard]s and extending a 90-degree elbow into a dual-traced right panel.
 */
@Composable
internal fun <T> OrthogonalBranchTreeStage(
  origin: Offset,
  geo: SettingsTreeGeometry,
  sections: List<T>,
  activeSection: T?,
  tagOf: (T) -> String,
  titleOf: (T) -> String,
  effectiveTreeP: Float,
  effectiveDetailP: Float,
  isInteractive: Boolean,
  accent: Color,
  onSelectSection: (T?) -> Unit,
  detailContent: @Composable (section: T, reveal: () -> Float, enabled: Boolean) -> Unit,
) {
  val style = LocalLauncherStyle.current
  val haptic = LocalHapticFeedback.current
  val density = LocalDensity.current

  val treeOriginDp = geo.overlayOriginXDp
  val trunkXDp = treeOriginDp + 16.dp
  val leftCardXDp = treeOriginDp + 28.dp
  val leftCardWDp = 116.dp
  val cardHeightDp = 52.dp
  val cardGapDp = 10.dp
  val topRowDp = 92.dp
  val rightElbowXDp = leftCardXDp + leftCardWDp + 10.dp
  val rightCardLeftDp = rightElbowXDp + 10.dp
  val rightCardWDp = (treeOriginDp + geo.overlayContentWidthDp - rightCardLeftDp - 14.dp).coerceAtLeast(150.dp)
  val rightCardHDp = cardHeightDp * sections.size + cardGapDp * (sections.size - 1).coerceAtLeast(0)

  val trunkXPx = with(density) { trunkXDp.toPx() }
  val leftCardXPx = with(density) { leftCardXDp.toPx() }
  val leftCardRightPx = with(density) { (leftCardXDp + leftCardWDp).toPx() }
  val cardHeightPx = with(density) { cardHeightDp.toPx() }
  val cardGapPx = with(density) { cardGapDp.toPx() }
  val topRowPx = with(density) { topRowDp.toPx() }
  val elbowXPx = with(density) { rightElbowXDp.toPx() }
  val rightCardLeftPx = with(density) { rightCardLeftDp.toPx() }
  val rightCardWPx = with(density) { rightCardWDp.toPx() }
  val rightCardHPx = with(density) { rightCardHDp.toPx() }

  val rowMidY: (Int) -> Float = { idx -> topRowPx + idx * (cardHeightPx + cardGapPx) + cardHeightPx * 0.5f }
  val lastRowIdx = (sections.size - 1).coerceAtLeast(0)
  val rowBottomPx = topRowPx + sections.size * cardHeightPx + lastRowIdx * cardGapPx
  val elbowTurnY = ((rowBottomPx + origin.y) * 0.5f)
    .coerceAtMost(origin.y - with(density) { 10.dp.toPx() })
    .coerceAtLeast(rowMidY(lastRowIdx) + with(density) { 8.dp.toPx() })

  Box(modifier = Modifier.fillMaxSize()) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      if (effectiveTreeP > 0.005f) {
        val stemP = hudEaseOutCubic(phase(effectiveTreeP, 0.00f, 0.28f))
        if (stemP > 0.005f) {
          val tip = drawOrthogonalPolyline(
            points = listOf(
              origin,
              Offset(origin.x, elbowTurnY),
              Offset(trunkXPx, elbowTurnY),
              Offset(trunkXPx, rowMidY(0)),
            ),
            progress = stemP,
            color = style.graphicAccent.copy(alpha = style.focusedBorderAlpha),
            strokeWidth = 1.2f.dp.toPx(),
          )
          if (stemP < 0.97f) drawLaserTip(tip, accent)
        }

        sections.forEachIndexed { idx, section ->
          val branchStart = 0.16f + idx * 0.09f
          val branchP = hudEaseOutCubic(phase(effectiveTreeP, branchStart, (branchStart + 0.18f).coerceAtMost(1f)))
          val midY = rowMidY(idx)
          val isSelected = section == activeSection
          if (branchP > 0.005f) {
            val tip = drawOrthogonalPolyline(
              points = listOf(
                Offset(trunkXPx, midY),
                Offset(leftCardXPx, midY),
              ),
              progress = branchP,
              color = if (isSelected) style.graphicAccent else style.orbitalMuted.copy(alpha = style.railAlpha),
              strokeWidth = 1.15f.dp.toPx(),
            )
            if (branchP < 0.96f) drawLaserTip(tip, accent)
          }
        }
      }

      val activeIdx = activeSection?.let { sections.indexOf(it) } ?: -1
      if (activeIdx >= 0 && effectiveDetailP > 0.005f) {
        val linkP = hudEaseOutCubic(phase(effectiveDetailP, 0.00f, 0.30f))
        val boxP = hudEaseOutCubic(phase(effectiveDetailP, 0.14f, 0.96f))
        val sourceY = rowMidY(activeIdx)
        val targetY = topRowPx + 32.dp.toPx()

        if (linkP > 0.005f) {
          val tip = drawOrthogonalPolyline(
            points = listOf(
              Offset(leftCardRightPx, sourceY),
              Offset(elbowXPx, sourceY),
              Offset(elbowXPx, targetY),
              Offset(rightCardLeftPx, targetY),
            ),
            progress = linkP,
            color = style.graphicAccent.copy(alpha = style.focusedBorderAlpha),
            strokeWidth = 1.25f.dp.toPx(),
          )
          if (linkP < 0.97f) drawLaserTip(tip, accent)
        }

        if (boxP > 0.005f) {
          drawHudContainerFrame(
            left = rightCardLeftPx,
            top = topRowPx,
            width = rightCardWPx,
            height = rightCardHPx,
            progress = boxP,
            accent = style.graphicAccent,
            style = style,
          )
        }
      }
    }

    Column(
      modifier = Modifier
        .padding(start = leftCardXDp, top = topRowDp)
        .width(leftCardWDp),
      verticalArrangement = Arrangement.spacedBy(cardGapDp),
    ) {
      sections.forEachIndexed { idx, section ->
        val cardReveal = hudEaseOutCubic(
          phase(effectiveTreeP, 0.22f + idx * 0.09f, (0.76f + idx * 0.06f).coerceAtMost(1f)),
        )
        val isSelected = section == activeSection
        CompactHudCard(
          eyebrow = tagOf(section),
          title = titleOf(section),
          pipColor = if (isSelected) accent else style.orbitalMuted.copy(alpha = style.railAlpha),
          focused = isSelected,
          accent = accent,
          titleSizeSp = 10.6f,
          reveal = { cardReveal },
          enabled = isInteractive && cardReveal > 0.30f,
          modifier = Modifier.fillMaxWidth().height(cardHeightDp),
          onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSelectSection(if (isSelected) null else section)
          },
        )
      }
    }

    if (activeSection != null && effectiveDetailP > 0.06f) {
      val innerReveal = hudEaseOutCubic(phase(effectiveDetailP, 0.16f, 0.86f))
      Box(
        modifier = Modifier
          .padding(start = rightCardLeftDp, top = topRowDp)
          .width(rightCardWDp)
          .height(rightCardHDp)
          .padding(10.dp),
      ) {
        detailContent(activeSection, { innerReveal }, isInteractive && innerReveal > 0.35f)
      }
    }
  }
}
