package com.nexwork.edith.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexwork.edith.data.LockscreenTunerState
import com.nexwork.edith.data.MonetUiState
import com.nexwork.edith.data.OtaState
import com.nexwork.edith.model.DeviceTelemetry
import com.nexwork.edith.model.HudFontScope
import com.nexwork.edith.model.HudIntensityPreset
import com.nexwork.edith.model.LauncherAccentPreset
import com.nexwork.edith.model.LauncherFontStyle
import com.nexwork.edith.model.LauncherSettingsConfig
import com.nexwork.edith.model.LauncherSettingsSection
import com.nexwork.edith.model.LiveWeather
import com.nexwork.edith.model.SettingsStage
import com.nexwork.edith.model.ShizukuSettingsSection
import com.nexwork.edith.theme.LocalLauncherStyle
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Backward-compatible composite wrapper delegating to [HudSettingsRootLayer] and
 * [HudSettingsOverlayLayer]. Prefer layering those two composables directly around the 3D globe
 * in `MainScreen.kt` so Stage 1 sinks behind the globe sphere.
 */
@Composable
fun HudSettingsTree(
  stage: SettingsStage,
  selectedSection: LauncherSettingsSection?,
  settings: LauncherSettingsConfig,
  telemetry: DeviceTelemetry,
  liveWeather: LiveWeather?,
  isDefaultLauncher: Boolean,
  hasNotificationAccess: Boolean,
  otaState: OtaState,
  onSelectBranch: (SettingsStage) -> Unit,
  onSelectSection: (LauncherSettingsSection?) -> Unit,
  onBackStep: () -> Unit,
  onAccentChange: (LauncherAccentPreset) -> Unit,
  onIntensityChange: (HudIntensityPreset) -> Unit = {},
  onFontChange: (LauncherFontStyle) -> Unit,
  onFontScopeChange: (HudFontScope) -> Unit = {},
  onFontScaleChange: (Float) -> Unit,
  onUse24HourChange: (Boolean) -> Unit,
  onRefreshRateSelect: (Int?) -> Unit,
  onRefreshWeather: () -> Unit,
  onOpenAlarms: () -> Unit,
  onOpenHomeSettings: () -> Unit,
  onOpenUsageSettings: () -> Unit,
  onOpenNotificationSettings: () -> Unit,
  onCheckOta: () -> Unit,
  modifier: Modifier = Modifier,
  onMountedChange: (Boolean) -> Unit = {},
) {
  val choreographer = rememberHudSettingsChoreographer(stage)
  BindHudSettingsChoreography(
    choreographer = choreographer,
    stage = stage,
    selectedSection = selectedSection,
    onMountedChange = onMountedChange,
  )

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    HudSettingsRootLayer(
      stage = stage,
      screenWidth = maxWidth,
      screenHeight = maxHeight,
      onSelectBranch = onSelectBranch,
      choreographer = choreographer,
      modifier = Modifier.fillMaxSize(),
    )
    HudSettingsOverlayLayer(
      stage = stage,
      selectedSection = selectedSection,
      settings = settings,
      telemetry = telemetry,
      liveWeather = liveWeather,
      isDefaultLauncher = isDefaultLauncher,
      hasNotificationAccess = hasNotificationAccess,
      otaState = otaState,
      screenWidth = maxWidth,
      screenHeight = maxHeight,
      onSelectSection = onSelectSection,
      onBackStep = onBackStep,
      onAccentChange = onAccentChange,
      onIntensityChange = onIntensityChange,
      onFontChange = onFontChange,
      onFontScopeChange = onFontScopeChange,
      onFontScaleChange = onFontScaleChange,
      onUse24HourChange = onUse24HourChange,
      onRefreshRateSelect = onRefreshRateSelect,
      onRefreshWeather = onRefreshWeather,
      onOpenAlarms = onOpenAlarms,
      onOpenHomeSettings = onOpenHomeSettings,
      onOpenUsageSettings = onOpenUsageSettings,
      onOpenNotificationSettings = onOpenNotificationSettings,
      onCheckOta = onCheckOta,
      choreographer = choreographer,
      modifier = Modifier.fillMaxSize(),
    )
  }
}

/**
 * Stage 1 settings root layer sitting below the transparent 3D WebGL globe (`zIndex = 0f`) while
 * sunken or while overlay lasers retract, and above the globe (`zIndex = 2f`) only once
 * [HudSettingsGateChecker.shouldPlaceRootAboveGlobe] confirms all overlay lines finished erasing.
 */
@Composable
fun HudSettingsRootLayer(
  stage: SettingsStage,
  screenWidth: Dp,
  screenHeight: Dp,
  onSelectBranch: (SettingsStage) -> Unit,
  choreographer: HudSettingsChoreographyController = rememberHudSettingsChoreographer(stage),
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val accent = style.accent
  val haptic = LocalHapticFeedback.current
  val geo = rememberSettingsGeometry(screenWidth, screenHeight)

  if (!choreographer.mounted) return

  val collapseP = hudEaseOutCubic(choreographer.collapseAnim.value.coerceIn(0f, 1f))
  val rootScale = 1f - (1f - ROOT_COLLAPSED_SCALE) * collapseP
  val rootDrop = geo.rootDropPx * collapseP
  val layerAlpha = 1f - (1f - ROOT_COLLAPSED_ALPHA) * collapseP
  val effectiveP = choreographer.rootAnim.value.coerceIn(0f, 1f)
  val cardsMaster = hudEaseOutCubic(phase(effectiveP, 0.54f, 1.00f))
  val canClickRoot = stage == SettingsStage.ROOT_BRANCHES &&
    choreographer.isRootAboveGlobe &&
    effectiveP > 0.65f &&
    collapseP < 0.05f

  Box(
    modifier = modifier
      .fillMaxSize()
      .graphicsLayer {
        alpha = layerAlpha
        scaleX = rootScale
        scaleY = rootScale
        translationY = rootDrop
        transformOrigin = TransformOrigin(0.5f, (geo.rootRowCenterY / size.height.coerceAtLeast(1f)))
      },
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val p = effectiveP
      if (p <= 0.005f) return@Canvas

      // Phase 1 (0.00..0.32): bilateral orbital horizon arcs sweep inward from both screen edges
      val arcP = hudEaseOutCubic(phase(p, 0.00f, 0.32f))
      val arcAlpha = (1f - 0.70f * collapseP).coerceIn(0f, 1f)
      if (arcP > 0.005f && arcAlpha > 0.01f) {
        val arcTopLeft = Offset(geo.cx - geo.arcRadius, geo.arcCenterY - geo.arcRadius)
        val arcDiameter = Size(geo.arcRadius * 2f, geo.arcRadius * 2f)
        val arcStroke = Stroke(width = 1.15f.dp.toPx(), cap = StrokeCap.Round)
        val sweepDeg = geo.maxThetaDeg * arcP

        drawArc(
          color = style.graphicAccent.copy(alpha = style.railAlpha * arcAlpha),
          startAngle = -90f - geo.maxThetaDeg,
          sweepAngle = sweepDeg,
          useCenter = false,
          topLeft = arcTopLeft,
          size = arcDiameter,
          style = arcStroke,
        )
        drawArc(
          color = style.graphicAccent.copy(alpha = style.railAlpha * arcAlpha),
          startAngle = -90f + geo.maxThetaDeg,
          sweepAngle = -sweepDeg,
          useCenter = false,
          topLeft = arcTopLeft,
          size = arcDiameter,
          style = arcStroke,
        )

        if (arcP in 0.02f..0.97f) {
          val theta = geo.maxThetaRad * (1f - arcP)
          val sinT = sin(theta)
          val cosT = cos(theta)
          drawLaserTip(
            Offset(geo.cx - geo.arcRadius * sinT, geo.arcCenterY - geo.arcRadius * cosT),
            accent.copy(alpha = arcAlpha),
          )
          drawLaserTip(
            Offset(geo.cx + geo.arcRadius * sinT, geo.arcCenterY - geo.arcRadius * cosT),
            accent.copy(alpha = arcAlpha),
          )
        }
      }

      // Center join ignition spark at (cx, arcZenithY)
      if (p in 0.28f..0.44f && collapseP < 0.5f) {
        val sparkP = 1f - phase(p, 0.30f, 0.44f)
        val join = Offset(geo.cx, geo.arcZenithY)
        drawCircle(accent.copy(alpha = 0.44f * sparkP), 6.dp.toPx(), join)
        drawCircle(Color.White.copy(alpha = 0.95f * sparkP), 2.1f.dp.toPx(), join)
      }

      // Phase 2 (0.28..0.44): perpendicular laser stem rises straight up from arc zenith
      val stemP = hudEaseOutCubic(phase(p, 0.28f, 0.44f))
      if (stemP > 0.005f) {
        val curY = geo.arcZenithY + (geo.rootStemSplitY - geo.arcZenithY) * stemP
        drawLine(
          color = style.graphicAccent.copy(alpha = style.focusedBorderAlpha),
          start = Offset(geo.cx, geo.arcZenithY),
          end = Offset(geo.cx, curY),
          strokeWidth = 1.2f.dp.toPx(),
          cap = StrokeCap.Round,
        )
        if (stemP < 0.97f) {
          drawLaserTip(Offset(geo.cx, curY), accent)
        }
      }

      // Phase 3 (0.40..0.60): split orthogonally into all 3 cards; draw built red lines on top
      val splitP = hudEaseOutCubic(phase(p, 0.40f, 0.60f))
      if (splitP > 0.005f) {
        val strokeW = 1.15f.dp.toPx()
        val sideHorizPx = abs(geo.rootCardCenterX(0) - geo.cx)
        val verticalPx = abs(geo.rootStemSplitY - geo.rootRowBottomY)
        for (spec in ROOT_BRANCH_SPECS.sortedBy { it.isBuilt }) {
          val tx = geo.rootCardCenterX(spec.index)
          val branchP = HudSettingsGateChecker.computeRootBranchProgress(
            splitP = splitP,
            branchHorizontalPx = abs(tx - geo.cx),
            sideHorizontalPx = sideHorizPx,
            verticalPx = verticalPx,
          )
          if (branchP > 0.005f) {
            val lineColor = if (spec.isBuilt) {
              style.graphicAccent.copy(alpha = style.focusedBorderAlpha)
            } else {
              style.orbitalMuted.copy(alpha = style.railAlpha)
            }
            val tip = drawOrthogonalPolyline(
              points = listOf(
                Offset(geo.cx, geo.rootStemSplitY),
                Offset(tx, geo.rootStemSplitY),
                Offset(tx, geo.rootRowBottomY),
              ),
              progress = branchP,
              color = lineColor,
              strokeWidth = strokeW,
            )
            if (branchP < 0.97f && spec.isBuilt) {
              drawLaserTip(tip, accent)
            }
          }
        }
      }
    }

    if (cardsMaster > 0.005f) {
      Row(
        modifier = Modifier
          .padding(start = geo.rootRowLeftDp, end = geo.rootRowLeftDp, top = geo.rootRowTopDp)
          .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(geo.boxGapDp),
      ) {
        for (spec in ROOT_BRANCH_SPECS) {
          CompactHudCard(
            eyebrow = spec.eyebrow,
            title = spec.title,
            pipColor = if (spec.isBuilt) accent else style.orbitalMuted.copy(alpha = style.railAlpha),
            focused = spec.isBuilt,
            accent = accent,
            titleSizeSp = 11.5f,
            reveal = { staggeredReveal(cardsMaster, spec.index, ROOT_BRANCH_SPECS.size, stagger = 0.14f) },
            enabled = canClickRoot,
            modifier = Modifier.width(geo.rootBoxWDp).height(geo.rootBoxHDp),
            onClick = {
              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
              onSelectBranch(spec.stage)
            },
          )
        }
      }
    }
  }
}

/**
 * Stage 2 & Stage 3 settings overlay layer sitting above the 3D WebGL globe (`zIndex = 3f`).
 * Originates laser lines directly from the sunken Stage 1 card's top center once
 * [HudSettingsChoreographyController] confirms Stage 1 collapse completed, and unwinds Stage 3 ->
 * Stage 2 beams strictly before Stage 1 cards rise back above the globe.
 */
@Composable
fun HudSettingsOverlayLayer(
  stage: SettingsStage,
  selectedSection: LauncherSettingsSection?,
  settings: LauncherSettingsConfig,
  telemetry: DeviceTelemetry,
  liveWeather: LiveWeather?,
  isDefaultLauncher: Boolean,
  hasNotificationAccess: Boolean,
  otaState: OtaState,
  screenWidth: Dp,
  screenHeight: Dp,
  onSelectSection: (LauncherSettingsSection?) -> Unit,
  onBackStep: () -> Unit,
  onAccentChange: (LauncherAccentPreset) -> Unit,
  onIntensityChange: (HudIntensityPreset) -> Unit = {},
  onFontChange: (LauncherFontStyle) -> Unit,
  onFontScopeChange: (HudFontScope) -> Unit = {},
  onFontScaleChange: (Float) -> Unit,
  onUse24HourChange: (Boolean) -> Unit,
  onRefreshRateSelect: (Int?) -> Unit,
  onRefreshWeather: () -> Unit,
  onOpenAlarms: () -> Unit,
  onOpenHomeSettings: () -> Unit,
  onOpenUsageSettings: () -> Unit,
  onOpenNotificationSettings: () -> Unit,
  onCheckOta: () -> Unit,
  shizukuBinderAlive: Boolean = false,
  shizukuAuthorized: Boolean = false,
  monetUiState: MonetUiState = MonetUiState(),
  lockscreenTuner: LockscreenTunerState = LockscreenTunerState(),
  selectedShizukuSection: ShizukuSettingsSection? = null,
  onSelectShizukuSection: (ShizukuSettingsSection?) -> Unit = {},
  onRequestOrOpenShizuku: () -> Unit = {},
  onAutoGrantPermissions: () -> Unit = {},
  onRefreshShizuku: () -> Unit = {},
  onApplyCrimsonMonet: () -> Unit = {},
  onResetMonet: () -> Unit = {},
  onOpenLiveWallpaper: () -> Unit = {},
  onToggleLockClockStyle: () -> Unit = {},
  onSelectLockFont: (String) -> Unit = {},
  onToggleLockMinimalNotifs: () -> Unit = {},
  onToggleQuickWifi: () -> Unit = {},
  onToggleQuickBluetooth: () -> Unit = {},
  onToggleQuickDnd: () -> Unit = {},
  choreographer: HudSettingsChoreographyController = rememberHudSettingsChoreographer(stage),
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val accent = style.accent
  val haptic = LocalHapticFeedback.current
  val density = LocalDensity.current
  val geo = rememberSettingsGeometry(screenWidth, screenHeight)

  val effectiveTreeP = choreographer.branchTreeAnim.value.coerceIn(0f, 1f)
  val effectiveDetailP = choreographer.detailCardAnim.value.coerceIn(0f, 1f)
  if (!choreographer.mounted || (effectiveTreeP <= 0.005f && effectiveDetailP <= 0.005f)) return

  val activeStage = choreographer.retainedOverlayStage
  if (activeStage == SettingsStage.ROOT_BRANCHES || activeStage == SettingsStage.CLOSED) return

  val isInteractive = stage == activeStage && effectiveTreeP > 0.55f
  val activeSection = if (activeStage == SettingsStage.LAUNCHER_TREE) choreographer.retainedLauncherSection else null

  Box(
    modifier = modifier.fillMaxSize(),
  ) {
    if (activeStage == SettingsStage.LAUNCHER_TREE) {
      // STAGE 2 & 3: Branch 01 LAUNCHER Deep Tree (Sunken Card 01 -> Left Tree -> Right Detail HUD)
      OrthogonalBranchTreeStage(
        origin = geo.sunkenCardTopCenter(0),
        geo = geo,
        sections = LauncherSettingsSection.entries,
        activeSection = activeSection,
        tagOf = { it.tag },
        titleOf = { it.title },
        effectiveTreeP = effectiveTreeP,
        effectiveDetailP = effectiveDetailP,
        isInteractive = isInteractive,
        accent = accent,
        onSelectSection = onSelectSection,
      ) { section, innerReveal, innerEnabled ->
        LauncherDetailCardContent(
          section = section,
          reveal = innerReveal,
          enabled = innerEnabled,
          settings = settings,
          telemetry = telemetry,
          liveWeather = liveWeather,
          isDefaultLauncher = isDefaultLauncher,
          hasNotificationAccess = hasNotificationAccess,
          otaState = otaState,
          accent = accent,
          onAccentChange = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onAccentChange(it)
          },
          onIntensityChange = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onIntensityChange(it)
          },
          onFontChange = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onFontChange(it)
          },
          onFontScopeChange = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onFontScopeChange(it)
          },
          onFontScaleChange = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onFontScaleChange(it)
          },
          onUse24HourChange = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onUse24HourChange(it)
          },
          onRefreshRateSelect = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onRefreshRateSelect(it)
          },
          onRefreshWeather = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onRefreshWeather()
          },
          onOpenAlarms = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenAlarms()
          },
          onOpenHomeSettings = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenHomeSettings()
          },
          onOpenUsageSettings = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenUsageSettings()
          },
          onOpenNotificationSettings = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenNotificationSettings()
          },
          onCheckOta = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onCheckOta()
          },
        )
      }
    } else if (activeStage == SettingsStage.SHIZUKU_PLACEHOLDER) {
      val effectiveShizukuSection = if (stage == SettingsStage.SHIZUKU_PLACEHOLDER) {
        selectedShizukuSection ?: choreographer.retainedShizukuSection
      } else {
        choreographer.retainedShizukuSection
      }
      OrthogonalBranchTreeStage(
        origin = geo.sunkenCardTopCenter(1),
        geo = geo,
        sections = ShizukuSettingsSection.entries,
        activeSection = effectiveShizukuSection,
        tagOf = { it.tag },
        titleOf = { it.title },
        effectiveTreeP = effectiveTreeP,
        effectiveDetailP = effectiveDetailP,
        isInteractive = isInteractive,
        accent = accent,
        onSelectSection = onSelectShizukuSection,
      ) { section, innerReveal, innerEnabled ->
        ShizukuDetailCardContent(
          section = section,
          reveal = innerReveal,
          enabled = innerEnabled,
          shizukuBinderAlive = shizukuBinderAlive,
          shizukuAuthorized = shizukuAuthorized,
          monetUiState = monetUiState,
          lockscreenTuner = lockscreenTuner,
          accent = accent,
          onRequestOrOpenShizuku = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onRequestOrOpenShizuku()
          },
          onAutoGrantPermissions = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onAutoGrantPermissions()
          },
          onRefreshShizuku = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onRefreshShizuku()
          },
          onApplyMonet = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onApplyCrimsonMonet()
          },
          onResetMonet = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onResetMonet()
          },
          onOpenLiveWallpaper = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onOpenLiveWallpaper()
          },
          onToggleLockClockStyle = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleLockClockStyle()
          },
          onSelectLockFont = { pkg ->
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSelectLockFont(pkg)
          },
          onToggleLockMinimalNotifs = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleLockMinimalNotifs()
          },
          onToggleQuickWifi = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleQuickWifi()
          },
          onToggleQuickBluetooth = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleQuickBluetooth()
          },
          onToggleQuickDnd = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggleQuickDnd()
          },
        )
      }
    }
  }
}
