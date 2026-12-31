package com.nexwork.edith.dock

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.theme.TextPureWhite
import com.nexwork.edith.theme.TextSilver
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class DockUiState(
  val workstation: DockWorkstationStatus? = null,
  val phoneBatteryPercent: Int = 0,
  val phoneCharging: Boolean = false,
  val phoneTempC: Float = 0f,
  val unreadNotifications: Int = 0,
  val posture: DockPosture = DockPosture.UPRIGHT,
  val touchUnlocked: Boolean = false,
  val manualDimOverride: Boolean? = null,
  val statusFeedback: String? = null,
)

private val PIXEL_SHIFT_STEPS = listOf(
  0 to 0,
  4 to -3,
  6 to 2,
  -3 to 5,
  -6 to -2,
  2 to -6,
)

@Composable
fun EdithDockScreen(
  state: DockUiState,
  onDoubleTapUnlock: () -> Unit,
  onLockTouch: () -> Unit,
  onToggleManualDim: () -> Unit,
  onAction: (String) -> Unit,
  onClipPush: () -> Unit,
  onExit: () -> Unit,
) {
  val style = LocalLauncherStyle.current
  val accentText = style.accent
  val accentGraphic = style.graphicAccent
  val muted = style.orbitalMuted

  var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  var shiftIndex by remember { mutableIntStateOf(0) }

  LaunchedEffect(Unit) {
    var tick = 0
    while (true) {
      nowMs = System.currentTimeMillis()
      tick++
      if (tick % 60 == 0) {
        shiftIndex = (shiftIndex + 1) % PIXEL_SHIFT_STEPS.size
      }
      delay(1_000L)
    }
  }

  val isDimmed = state.manualDimOverride == true ||
    (state.manualDimOverride == null && state.posture == DockPosture.FLAT && !state.touchUnlocked)
  val contentAlpha by animateFloatAsState(
    targetValue = if (isDimmed) 0.50f else 1.0f,
    animationSpec = tween(durationMillis = 360),
    label = "dockDimAlpha",
  )

  val (shiftX, shiftY) = PIXEL_SHIFT_STEPS[shiftIndex]
  val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

  val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
  val secFmt = remember { SimpleDateFormat("ss", Locale.getDefault()) }
  val dateFmt = remember { SimpleDateFormat("EEE dd MMM", Locale.getDefault()) }
  val nowDate = Date(nowMs)
  val timeStr = timeFmt.format(nowDate)
  val secStr = secFmt.format(nowDate)
  val dateStr = dateFmt.format(nowDate).uppercase(Locale.getDefault())

  val bgBrush = remember(style.voidTop, style.voidBottom) {
    Brush.verticalGradient(listOf(style.voidTop, style.voidBottom))
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(bgBrush),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .offset { IntOffset(shiftX.dp.roundToPx(), shiftY.dp.roundToPx()) }
        .padding(horizontal = 18.dp, vertical = 12.dp)
        .alpha(contentAlpha),
    ) {
      DockTopRail(
        state = state,
        accentText = accentText,
        accentGraphic = accentGraphic,
        muted = muted,
      )
      Spacer(modifier = Modifier.height(10.dp))

      if (isLandscape) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          DockLeftClockColumn(
            timeStr = timeStr,
            secStr = secStr,
            dateStr = dateStr,
            state = state,
            accentText = accentText,
            accentGraphic = accentGraphic,
            muted = muted,
            onLockTouch = onLockTouch,
            onToggleManualDim = onToggleManualDim,
            onExit = onExit,
            modifier = Modifier
              .weight(0.42f)
              .fillMaxHeight(),
          )
          DockRightTelemetryColumn(
            state = state,
            accentText = accentText,
            accentGraphic = accentGraphic,
            muted = muted,
            onAction = onAction,
            onClipPush = onClipPush,
            modifier = Modifier
              .weight(0.58f)
              .fillMaxHeight(),
          )
        }
      } else {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          DockLeftClockColumn(
            timeStr = timeStr,
            secStr = secStr,
            dateStr = dateStr,
            state = state,
            accentText = accentText,
            accentGraphic = accentGraphic,
            muted = muted,
            onLockTouch = onLockTouch,
            onToggleManualDim = onToggleManualDim,
            onExit = onExit,
            modifier = Modifier.fillMaxWidth(),
          )
          DockRightTelemetryColumn(
            state = state,
            accentText = accentText,
            accentGraphic = accentGraphic,
            muted = muted,
            onAction = onAction,
            onClipPush = onClipPush,
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f),
          )
        }
      }
    }

    // Double-tap touch guard: swallows accidental single touches while locked.
    if (!state.touchUnlocked) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .pointerInput(Unit) {
            detectTapGestures(
              onDoubleTap = { onDoubleTapUnlock() },
            )
          },
      )
    }
  }
}

@Composable
private fun DockTopRail(
  state: DockUiState,
  accentText: Color,
  accentGraphic: Color,
  muted: Color,
) {
  val style = LocalLauncherStyle.current
  val ws = state.workstation
  val linkLabel = if (ws != null) {
    "SYS.DOCK // LINK: ONLINE [${ws.hostname.uppercase(Locale.getDefault())}]"
  } else {
    "SYS.DOCK // STANDALONE MODE"
  }
  val guardLabel = if (state.touchUnlocked) "TOUCH ARMED" else "2xTAP TO INTERACT"
  val postureLabel = when {
    state.manualDimOverride == true -> "MANUAL DIM"
    state.manualDimOverride == false -> "MANUAL BRIGHT"
    state.posture == DockPosture.FLAT -> "FLAT // AUTO-DIM"
    else -> "STAND // NORMAL"
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .drawBehind {
        val y = size.height
        drawLine(
          color = muted.copy(alpha = 0.65f),
          start = Offset(0f, y),
          end = Offset(size.width, y),
          strokeWidth = 1.2.dp.toPx(),
        )
        drawLine(
          color = accentGraphic.copy(alpha = if (ws != null) 0.90f else 0.45f),
          start = Offset(0f, y),
          end = Offset(size.width * 0.34f, y),
          strokeWidth = 2.0.dp.toPx(),
        )
      }
      .padding(bottom = 6.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier = Modifier
            .size(6.dp)
            .background(if (ws != null) accentGraphic else muted, RectangleShape),
        )
        Text(
          text = linkLabel,
          color = if (ws != null) accentText else TextSilver,
          fontFamily = style.telemetryFontFamily,
          fontSize = 10.sp,
          letterSpacing = 1.0.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        DockRailTag(
          text = postureLabel,
          active = state.posture == DockPosture.UPRIGHT && state.manualDimOverride != true,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
        )
        DockRailTag(
          text = guardLabel,
          active = state.touchUnlocked,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
        )
      }
    }
  }
}

@Composable
private fun DockRailTag(
  text: String,
  active: Boolean,
  accentText: Color,
  accentGraphic: Color,
  muted: Color,
) {
  val style = LocalLauncherStyle.current
  Row(
    modifier = Modifier
      .background(Color(0xD9050508), RectangleShape)
      .border(0.8.dp, if (active) accentGraphic else muted.copy(alpha = 0.65f), RectangleShape)
      .padding(horizontal = 7.dp, vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Box(
      modifier = Modifier
        .size(4.dp)
        .background(if (active) accentGraphic else muted, RectangleShape),
    )
    Text(
      text = text,
      color = if (active) accentText else TextSilver,
      fontFamily = style.telemetryFontFamily,
      fontSize = 8.5.sp,
      letterSpacing = 0.8.sp,
      maxLines = 1,
    )
  }
}

@Composable
private fun DockLeftClockColumn(
  timeStr: String,
  secStr: String,
  dateStr: String,
  state: DockUiState,
  accentText: Color,
  accentGraphic: Color,
  muted: Color,
  onLockTouch: () -> Unit,
  onToggleManualDim: () -> Unit,
  onExit: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val chargeWord = if (state.phoneCharging) "CHARGING" else "BATTERY"
  val notifText = if (state.unreadNotifications == 0) {
    "0 UNREAD NOTIFICATIONS"
  } else {
    "${state.unreadNotifications} UNREAD NOTIFICATION${if (state.unreadNotifications == 1) "" else "S"}"
  }

  Column(
    modifier = modifier
      .starkDockPlate(accentGraphic = accentGraphic, muted = muted)
      .padding(16.dp),
    verticalArrangement = Arrangement.SpaceBetween,
  ) {
    Column {
      Text(
        text = "LOCAL TIME // MOTO G45",
        color = accentText,
        fontFamily = style.telemetryFontFamily,
        fontSize = 9.sp,
        letterSpacing = 1.1.sp,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = timeStr,
          color = TextPureWhite,
          fontFamily = style.fontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 64.sp,
          lineHeight = 64.sp,
        )
        Text(
          text = secStr,
          color = accentText,
          fontFamily = style.telemetryFontFamily,
          fontSize = 22.sp,
          modifier = Modifier.padding(bottom = 10.dp),
        )
      }
      Text(
        text = dateStr,
        color = TextSilver,
        fontFamily = style.telemetryFontFamily,
        fontSize = 13.sp,
        letterSpacing = 1.4.sp,
      )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(1.dp)
          .background(muted.copy(alpha = 0.55f), RectangleShape),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "$chargeWord  ${state.phoneBatteryPercent}%",
          color = TextPureWhite,
          fontFamily = style.telemetryFontFamily,
          fontSize = 11.sp,
          letterSpacing = 0.9.sp,
        )
        Text(
          text = if (state.phoneTempC > 0f) "${state.phoneTempC.roundToInt()}C" else "--C",
          color = accentText,
          fontFamily = style.telemetryFontFamily,
          fontSize = 11.sp,
        )
      }
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Box(
          modifier = Modifier
            .size(5.dp)
            .background(if (state.unreadNotifications > 0) accentGraphic else muted, RectangleShape),
        )
        Text(
          text = state.statusFeedback ?: notifText,
          color = TextSilver,
          fontFamily = style.telemetryFontFamily,
          fontSize = 9.5.sp,
          letterSpacing = 0.8.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val dimLabel = when (state.manualDimOverride) {
          true -> "AUTO DIM"
          false -> "DIM NOW"
          null -> if (state.posture == DockPosture.FLAT) "BRIGHT" else "DIM"
        }
        DockChip(
          label = dimLabel,
          enabled = state.touchUnlocked,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = onToggleManualDim,
          modifier = Modifier.weight(1f),
        )
        if (state.touchUnlocked) {
          DockChip(
            label = "LOCK TOUCH",
            enabled = true,
            accentText = accentText,
            accentGraphic = accentGraphic,
            muted = muted,
            onClick = onLockTouch,
            modifier = Modifier.weight(1f),
          )
        }
        DockChip(
          label = "EXIT",
          enabled = state.touchUnlocked,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = onExit,
          modifier = Modifier.weight(0.75f),
        )
      }
    }
  }
}

@Composable
private fun DockRightTelemetryColumn(
  state: DockUiState,
  accentText: Color,
  accentGraphic: Color,
  muted: Color,
  onAction: (String) -> Unit,
  onClipPush: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val ws = state.workstation

  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // 1. Workstation Telemetry Plate
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1.15f)
        .starkDockPlate(accentGraphic = accentGraphic, muted = muted)
        .padding(12.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (ws != null) "WORKSTATION // ARCH LINUX" else "WORKSTATION // OFFLINE",
          color = accentText,
          fontFamily = style.telemetryFontFamily,
          fontSize = 9.5.sp,
          letterSpacing = 1.0.sp,
        )
        if (ws != null && ws.kdeConnected) {
          Text(
            text = "KDE LINK OK",
            color = TextSilver,
            fontFamily = style.telemetryFontFamily,
            fontSize = 8.5.sp,
            letterSpacing = 0.8.sp,
          )
        }
      }

      if (ws != null) {
        DockBarMetric(
          label = "CPU",
          value = "${ws.cpuPercent}%",
          fraction = (ws.cpuPercent / 100f).coerceIn(0f, 1f),
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
        )
        val ramFrac = if (ws.ramUsedGb != null && ws.ramTotalGb != null && ws.ramTotalGb > 0.0) {
          (ws.ramUsedGb / ws.ramTotalGb).toFloat().coerceIn(0f, 1f)
        } else {
          0f
        }
        val ramLabel = if (ws.ramUsedGb != null && ws.ramTotalGb != null) {
          "${String.format(Locale.US, "%.1f", ws.ramUsedGb)}/${String.format(Locale.US, "%.1f", ws.ramTotalGb)}G"
        } else {
          "--"
        }
        DockBarMetric(
          label = "RAM",
          value = ramLabel,
          fraction = ramFrac,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
        )
        val gpuPct = ws.gpuPercent ?: 0
        val gpuValue = buildString {
          append(if (ws.gpuPercent != null) "$gpuPct%" else "--")
          if (ws.gpuTempC != null) append("  ${ws.gpuTempC}C")
          if (ws.vramUsedGb != null && ws.vramTotalGb != null) {
            append("  ${String.format(Locale.US, "%.1f", ws.vramUsedGb)}/${String.format(Locale.US, "%.0f", ws.vramTotalGb)}G")
          }
        }
        DockBarMetric(
          label = "GPU",
          value = gpuValue,
          fraction = (gpuPct / 100f).coerceIn(0f, 1f),
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
        )
      } else {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "NO KDE CONNECT BRIDGE ON LAN",
            color = TextPureWhite,
            fontFamily = style.fontFamily,
            fontSize = 11.sp,
            letterSpacing = 0.8.sp,
          )
          Text(
            text = "RUNNING IN STANDALONE DOCK MODE. CONNECT TO HOME WI-FI FOR LIVE TELEMETRY.",
            color = TextSilver,
            fontFamily = style.telemetryFontFamily,
            fontSize = 9.sp,
            lineHeight = 13.sp,
          )
        }
      }
    }

    // 2. Media Plate
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .weight(0.9f)
        .starkDockPlate(accentGraphic = accentGraphic, muted = muted)
        .padding(12.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      val media = ws?.media
      val mediaState = media?.status?.uppercase(Locale.getDefault()) ?: "IDLE"
      Text(
        text = "MEDIA // MPRIS [$mediaState]",
        color = accentText,
        fontFamily = style.telemetryFontFamily,
        fontSize = 9.sp,
        letterSpacing = 1.0.sp,
      )
      val trackLine = when {
        media == null -> "OFFLINE"
        media.title.isBlank() -> "NO ACTIVE TRACK"
        media.artist.isBlank() -> media.title
        else -> "${media.title} — ${media.artist}"
      }
      Text(
        text = trackLine,
        color = TextPureWhite,
        fontFamily = style.fontFamily,
        fontSize = 12.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        DockChip(
          label = "PREV",
          enabled = state.touchUnlocked && ws != null,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = { onAction("media_prev") },
          modifier = Modifier.weight(1f),
        )
        DockChip(
          label = if (media?.status == "Playing") "PAUSE" else "PLAY",
          enabled = state.touchUnlocked && ws != null,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = { onAction("media_play_pause") },
          modifier = Modifier.weight(1.2f),
        )
        DockChip(
          label = "NEXT",
          enabled = state.touchUnlocked && ws != null,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = { onAction("media_next") },
          modifier = Modifier.weight(1f),
        )
      }
    }

    // 3. Quick Commands Plate
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .weight(0.85f)
        .starkDockPlate(accentGraphic = accentGraphic, muted = muted)
        .padding(12.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      val volLabel = if (ws?.volumePercent != null) {
        val muteTag = if (ws.volumeMuted) " MUTED" else ""
        "VOL ${ws.volumePercent}%$muteTag"
      } else {
        "VOL --"
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "KDE CONNECT // COMMANDS",
          color = accentText,
          fontFamily = style.telemetryFontFamily,
          fontSize = 9.sp,
          letterSpacing = 1.0.sp,
        )
        Text(
          text = volLabel,
          color = TextSilver,
          fontFamily = style.telemetryFontFamily,
          fontSize = 9.sp,
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        DockChip(
          label = "LOCK",
          enabled = state.touchUnlocked && ws != null,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = { onAction("lock_pc") },
          modifier = Modifier.weight(1f),
        )
        DockChip(
          label = "VOL-",
          enabled = state.touchUnlocked && ws != null,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = { onAction("vol_down") },
          modifier = Modifier.weight(1f),
        )
        DockChip(
          label = "VOL+",
          enabled = state.touchUnlocked && ws != null,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = { onAction("vol_up") },
          modifier = Modifier.weight(1f),
        )
        DockChip(
          label = "MUTE",
          enabled = state.touchUnlocked && ws != null,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = { onAction("vol_mute") },
          modifier = Modifier.weight(1f),
        )
        DockChip(
          label = "CLIP",
          enabled = state.touchUnlocked && ws != null,
          accentText = accentText,
          accentGraphic = accentGraphic,
          muted = muted,
          onClick = onClipPush,
          modifier = Modifier.weight(1f),
        )
      }
    }
  }
}

@Composable
private fun DockBarMetric(
  label: String,
  value: String,
  fraction: Float,
  accentText: Color,
  accentGraphic: Color,
  muted: Color,
) {
  val style = LocalLauncherStyle.current
  Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = label,
        color = accentText,
        fontFamily = style.telemetryFontFamily,
        fontSize = 9.5.sp,
        letterSpacing = 0.8.sp,
      )
      Text(
        text = value,
        color = TextPureWhite,
        fontFamily = style.telemetryFontFamily,
        fontSize = 9.5.sp,
      )
    }
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(5.dp)
        .background(muted.copy(alpha = 0.25f), RectangleShape),
    ) {
      Box(
        modifier = Modifier
          .fillMaxWidth(fraction.coerceIn(0f, 1f))
          .fillMaxHeight()
          .background(accentGraphic, RectangleShape),
      )
    }
  }
}

@Composable
private fun DockChip(
  label: String,
  enabled: Boolean,
  accentText: Color,
  accentGraphic: Color,
  muted: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  Box(
    modifier = modifier
      .height(34.dp)
      .background(if (enabled) Color(0xE60A0D12) else Color(0x99050505), RectangleShape)
      .border(
        width = 0.8.dp,
        color = if (enabled) accentGraphic.copy(alpha = 0.85f) else muted.copy(alpha = 0.4f),
        shape = RectangleShape,
      )
      .clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = if (enabled) accentText else TextSilver.copy(alpha = 0.45f),
      fontFamily = style.telemetryFontFamily,
      fontSize = 9.5.sp,
      letterSpacing = 0.8.sp,
      maxLines = 1,
    )
  }
}

/**
 * Sharp 0dp Stark HUD plate with obsidian fill, hairline keyline, and 4 asymmetric corner L-brackets.
 */
private fun Modifier.starkDockPlate(
  accentGraphic: Color,
  muted: Color,
): Modifier = this
  .background(Color(0xEB050508), RectangleShape)
  .border(0.8.dp, muted.copy(alpha = 0.50f), RectangleShape)
  .drawBehind {
    val lenH = 14.dp.toPx()
    val lenV = 9.dp.toPx()
    val sw = 1.6.dp.toPx()
    val w = size.width
    val h = size.height
    val c = accentGraphic.copy(alpha = 0.90f)
    // Top-left
    drawLine(c, Offset(0f, 0f), Offset(lenH, 0f), sw)
    drawLine(c, Offset(0f, 0f), Offset(0f, lenV), sw)
    // Top-right
    drawLine(c, Offset(w, 0f), Offset(w - lenH, 0f), sw)
    drawLine(c, Offset(w, 0f), Offset(w, lenV), sw)
    // Bottom-left
    drawLine(c, Offset(0f, h), Offset(lenH, h), sw)
    drawLine(c, Offset(0f, h), Offset(0f, h - lenV), sw)
    // Bottom-right
    drawLine(c, Offset(w, h), Offset(w - lenH, h), sw)
    drawLine(c, Offset(w, h), Offset(w, h - lenV), sw)
  }
