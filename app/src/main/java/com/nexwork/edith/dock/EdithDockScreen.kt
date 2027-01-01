package com.nexwork.edith.dock

import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// Exact Hyprland Quickshell Tsugumori Player.qml / Theme.qml tokens
private val TsuSurface = Color(0xFF0A0A0A)
private val TsuFg = Color(0xFFE8E8E8)
private val TsuAccent = Color(0xFFCC1515)
private val TsuOuterBorder = Color(0xFF453A34)
private val TsuLineColor = Color(0xFF3B312C)
private val TsuSubDivider = Color(0xFF342B26)
private val TsuInnerBracket = Color(0xFF7D6B5E)
private val TsuMuted = Color(0xFFA7A29E)
private val TsuArtist = Color(0xFFB8B2AC)
private val TsuLabel = Color(0xFF8F847C)
private val TsuTrackNum = Color(0xFFD76151)
private val TsuPipIdle = Color(0xFF77655A)
private val TsuTickMajor = Color(0xFF85715F)
private val TsuTickMinor = Color(0xFF514239)
private val TsuSeekTrack = Color(0xFF483B34)

// Exact Hyprland Quickshell LoqDashboard.qml Braille / Ascii tokens
private val LoqBrightText = Color(0xFFE8E8E8)
private val LoqCrimson = Color(0xFFCC1515)
private val LoqAlertRed = Color(0xFFF04848)
private val LoqFaintBracket = Color(0xFF4D4D4D)
private val LoqEmptyCell = Color(0xFF333333)
private val LoqDimText = Color(0xFF8C8C8C)

data class DockUiState(
  val workstation: DockWorkstationStatus? = null,
  val analytics: DockAgentAnalytics? = null,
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
  onAction: (String) -> Unit,
  onSeek: (Double) -> Unit,
  onSetVolume: (Int) -> Unit,
  onClipPush: () -> Unit,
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

  val mediaPlaying = state.workstation?.media?.status == "Playing"
  var manualHeroPage by remember { mutableStateOf<Int?>(null) }
  LaunchedEffect(mediaPlaying) {
    manualHeroPage = null
  }
  val activeHeroPage = manualHeroPage ?: if (mediaPlaying) 0 else 1
  val stepHeroPage: (Int) -> Unit = { dir ->
    manualHeroPage = (activeHeroPage + dir + 3) % 3
  }
  val toggleHeroPage: () -> Unit = { stepHeroPage(1) }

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
    Box(
      modifier = Modifier
        .fillMaxSize()
        .displayCutoutPadding()
        .offset { IntOffset(shiftX.dp.roundToPx(), shiftY.dp.roundToPx()) }
        .padding(horizontal = 8.dp, vertical = 6.dp)
        .alpha(contentAlpha),
    ) {
      if (isLandscape) {
        Row(
          modifier = Modifier.fillMaxSize(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DockLeftCompactColumn(
            timeStr = timeStr,
            secStr = secStr,
            dateStr = dateStr,
            state = state,
            accentText = accentText,
            accentGraphic = accentGraphic,
            muted = muted,
            modifier = Modifier
              .weight(0.38f)
              .fillMaxHeight(),
          )
          Column(
            modifier = Modifier
              .weight(0.62f)
              .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            DockHeroSwitcher(
              activePage = activeHeroPage,
              workstation = state.workstation,
              analytics = state.analytics,
              touchUnlocked = state.touchUnlocked,
              onAction = onAction,
              onSeek = onSeek,
              onStepPage = stepHeroPage,
              onTogglePage = toggleHeroPage,
              modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight(),
            )
            DockVolumeAndMacroPanel(
              workstation = state.workstation,
              touchUnlocked = state.touchUnlocked,
              onAction = onAction,
              onSetVolume = onSetVolume,
              onClipPush = onClipPush,
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            )
          }
        }
      } else {
        Column(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DockLeftCompactColumn(
            timeStr = timeStr,
            secStr = secStr,
            dateStr = dateStr,
            state = state,
            accentText = accentText,
            accentGraphic = accentGraphic,
            muted = muted,
            modifier = Modifier.fillMaxWidth(),
          )
          DockHeroSwitcher(
            activePage = activeHeroPage,
            workstation = state.workstation,
            analytics = state.analytics,
            touchUnlocked = state.touchUnlocked,
            onAction = onAction,
            onSeek = onSeek,
            onStepPage = stepHeroPage,
            onTogglePage = toggleHeroPage,
            modifier = Modifier
              .fillMaxWidth()
              .wrapContentHeight(),
          )
          DockVolumeAndMacroPanel(
            workstation = state.workstation,
            touchUnlocked = state.touchUnlocked,
            onAction = onAction,
            onSetVolume = onSetVolume,
            onClipPush = onClipPush,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }

    // Double-tap touch guard: swallows accidental single touches while locked,
    // while still allowing horizontal slide between Media Player and Antigravity Stream.
    if (!state.touchUnlocked) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .pointerInput(Unit) {
            detectTapGestures(
              onDoubleTap = { onDoubleTapUnlock() },
            )
          }
          .pointerInput(activeHeroPage) {
            var accumX = 0f
            val thresholdPx = 48.dp.toPx()
            detectHorizontalDragGestures(
              onDragStart = { accumX = 0f },
              onDragEnd = {
                if (accumX <= -thresholdPx) {
                  stepHeroPage(1)
                } else if (accumX >= thresholdPx) {
                  stepHeroPage(-1)
                }
                accumX = 0f
              },
              onDragCancel = { accumX = 0f },
              onHorizontalDrag = { change, dragAmount ->
                accumX += dragAmount
                if (abs(accumX) >= thresholdPx) {
                  change.consume()
                }
              },
            )
          },
      )
    }
  }
}

@Composable
private fun DockLeftCompactColumn(
  timeStr: String,
  secStr: String,
  dateStr: String,
  state: DockUiState,
  accentText: Color,
  accentGraphic: Color,
  muted: Color,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val ws = state.workstation
  val chargeShort = if (state.phoneCharging) "CHG" else "BAT"

  Column(
    modifier = modifier
      .starkDockPlate(accentGraphic = accentGraphic, muted = muted)
      .padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(7.dp),
  ) {
    // 1. Full-Width Hero Clock + Date/Charge Header
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = dateStr,
          color = TextSilver,
          fontFamily = style.telemetryFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 14.sp,
          letterSpacing = 1.0.sp,
        )
        Text(
          text = "$chargeShort ${state.phoneBatteryPercent}%  ${if (state.phoneTempC > 0f) "${state.phoneTempC.roundToInt()}C" else "--C"}",
          color = accentText,
          fontFamily = style.telemetryFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 13.sp,
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = timeStr,
          color = TextPureWhite,
          fontFamily = style.fontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 102.sp,
          lineHeight = 92.sp,
          letterSpacing = (-2).sp,
          maxLines = 1,
          softWrap = false,
        )
        Text(
          text = secStr,
          color = accentText,
          fontFamily = style.telemetryFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 26.sp,
          modifier = Modifier.padding(bottom = 10.dp),
        )
      }
    }

    // Divider
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(1.dp)
        .background(muted.copy(alpha = 0.50f), RectangleShape),
    )

    // 2. Bold Workstation Telemetry (fills remaining left column equally)
    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (ws != null) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "ARCH // ${ws.hostname.uppercase(Locale.getDefault())}",
            color = accentText,
            fontFamily = style.telemetryFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            letterSpacing = 0.8.sp,
          )
          val powerStr = if (ws.batteryPercent != null) {
            val tag = if (ws.acOnline == true) "AC" else "BAT"
            "$tag ${ws.batteryPercent}%"
          } else {
            "KDE LINK"
          }
          Text(
            text = state.statusFeedback ?: powerStr,
            color = TextSilver,
            fontFamily = style.telemetryFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        LoqBrailleGraphMetric(
          label = "CPU",
          value = "${ws.cpuPercent}%",
          history = ws.cpuHistory.ifEmpty { listOf(ws.cpuPercent) },
          fillColor = if (ws.cpuPercent > 85) LoqAlertRed else LoqBrightText,
          modifier = Modifier.weight(1f),
        )
        val ramFrac = if (ws.ramUsedGb != null && ws.ramTotalGb != null && ws.ramTotalGb > 0.0) {
          (ws.ramUsedGb / ws.ramTotalGb).toFloat().coerceIn(0f, 1f)
        } else {
          0f
        }
        val ramPct = (ramFrac * 100f).roundToInt()
        val ramLabel = if (ws.ramUsedGb != null && ws.ramTotalGb != null) {
          "${String.format(Locale.US, "%.1f", ws.ramUsedGb)}/${String.format(Locale.US, "%.1f", ws.ramTotalGb)}G [$ramPct%]"
        } else {
          "--"
        }
        LoqBrailleGraphMetric(
          label = "RAM",
          value = ramLabel,
          history = ws.ramHistory.ifEmpty { listOf(ramPct) },
          fillColor = if (ramPct > 85) LoqAlertRed else LoqBrightText,
          modifier = Modifier.weight(1f),
        )
        val gpuPct = ws.gpuPercent ?: 0
        val gpuLabel = buildString {
          append(if (ws.gpuPercent != null) "$gpuPct%" else "--")
          if (ws.gpuTempC != null) append(" ${ws.gpuTempC}C")
          if (ws.vramUsedGb != null && ws.vramTotalGb != null) {
            append(" ${String.format(Locale.US, "%.1f", ws.vramUsedGb)}/${String.format(Locale.US, "%.0f", ws.vramTotalGb)}G")
          }
        }
        LoqBrailleGraphMetric(
          label = "GPU",
          value = gpuLabel,
          history = ws.gpuHistory.ifEmpty { listOf(gpuPct) },
          fillColor = LoqCrimson,
          modifier = Modifier.weight(1f),
        )
      } else {
        Text(
          text = "STANDALONE MODE",
          color = accentText,
          fontFamily = style.telemetryFontFamily,
          fontWeight = FontWeight.Bold,
          fontSize = 13.sp,
          letterSpacing = 0.9.sp,
        )
        Text(
          text = state.statusFeedback ?: "${state.unreadNotifications} UNREAD NOTIF",
          color = TextSilver,
          fontFamily = style.telemetryFontFamily,
          fontSize = 12.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

internal fun fmtTokens(count: Long): String = when {
  count >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", count / 1_000_000_000.0)
  count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
  count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
  else -> count.coerceAtLeast(0L).toString()
}

internal fun fmtUsd(usd: Double): String =
  String.format(Locale.US, "$%.2f", if (usd.isFinite() && usd >= 0.0) usd else 0.0)

@Composable
private fun DockHeroSwitcher(
  activePage: Int,
  workstation: DockWorkstationStatus?,
  analytics: DockAgentAnalytics?,
  touchUnlocked: Boolean,
  onAction: (String) -> Unit,
  onSeek: (Double) -> Unit,
  onStepPage: (Int) -> Unit,
  onTogglePage: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AnimatedContent(
    targetState = activePage,
    transitionSpec = {
      val dir = if (targetState > initialState) 1 else -1
      (slideInHorizontally(tween(220)) { w -> dir * w / 3 } + fadeIn(tween(200))) togetherWith
        (slideOutHorizontally(tween(220)) { w -> -dir * w / 3 } + fadeOut(tween(180)))
    },
    label = "dockHeroSwitcher",
    modifier = modifier,
  ) { page ->
    when (page) {
      0 -> TsugumoriMediaHeroCard(
        workstation = workstation,
        touchUnlocked = touchUnlocked,
        onAction = onAction,
        onSeek = onSeek,
        onTogglePage = onTogglePage,
        modifier = Modifier
          .fillMaxWidth()
          .wrapContentHeight(),
      )
      1 -> AntigravityStreamHeroCard(
        info = workstation?.antigravity ?: DockAntigravityInfo(),
        touchUnlocked = touchUnlocked,
        onStepPage = onStepPage,
        onTogglePage = onTogglePage,
        modifier = Modifier
          .fillMaxWidth()
          .wrapContentHeight(),
      )
      else -> AgentAnalyticsHeroCard(
        analytics = analytics,
        touchUnlocked = touchUnlocked,
        onStepPage = onStepPage,
        onTogglePage = onTogglePage,
        modifier = Modifier
          .fillMaxWidth()
          .wrapContentHeight(),
      )
    }
  }
}

/**
 * Antigravity Harness live request stream + estimated USD spend & token counter card.
 * Matches `TsugumoriMediaHeroCard` exact height so the bottom panel never shifts.
 */
@Composable
private fun AntigravityStreamHeroCard(
  info: DockAntigravityInfo,
  touchUnlocked: Boolean,
  onStepPage: (Int) -> Unit,
  onTogglePage: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val statusText = when {
    !info.active -> "OFFLINE"
    info.streaming -> "STREAMING"
    else -> "IDLE"
  }
  val swipeMod = if (touchUnlocked) {
    Modifier.pointerInput(Unit) {
      var accumX = 0f
      val thresholdPx = 48.dp.toPx()
      detectHorizontalDragGestures(
        onDragStart = { accumX = 0f },
        onDragEnd = {
          if (accumX <= -thresholdPx) onStepPage(1)
          else if (accumX >= thresholdPx) onStepPage(-1)
          accumX = 0f
        },
        onDragCancel = { accumX = 0f },
        onHorizontalDrag = { change, dragAmount ->
          accumX += dragAmount
          if (abs(accumX) >= thresholdPx) change.consume()
        },
      )
    }
  } else {
    Modifier
  }

  Box(
    modifier = modifier
      .background(TsuSurface, RectangleShape)
      .border(1.dp, TsuOuterBorder, RectangleShape)
      .drawBehind {
        val len = 11.dp.toPx()
        val sw = 1.dp.toPx()
        drawLine(TsuAccent, Offset(0f, 0f), Offset(len, 0f), sw)
        drawLine(TsuAccent, Offset(0f, 0f), Offset(0f, len), sw)
        drawLine(TsuAccent, Offset(size.width - len, size.height), Offset(size.width, size.height), sw)
        drawLine(TsuAccent, Offset(size.width, size.height - len), Offset(size.width, size.height), sw)
      }
      .padding(1.dp)
      .then(swipeMod),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .wrapContentHeight(),
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val bodyHeight = (maxWidth * 0.36f).coerceAtLeast(156.dp)
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(bodyHeight)
            .clipToBounds()
            .drawBehind {
              val step = 24.dp.toPx().coerceAtLeast(1f)
              val gridColor = TsuAccent.copy(alpha = 0.035f)
              var x = 0f
              while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                x += step
              }
              var y = 0f
              while (y < size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                y += step
              }
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            // Header strip
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "AGY // ${info.conversationId.ifBlank { "--------" }}",
                  color = TsuTrackNum,
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.Bold,
                  fontSize = 12.sp,
                  letterSpacing = 0.8.sp,
                )
                Text(
                  text = info.model.ifBlank { "HARNESS" }.uppercase(Locale.US),
                  color = TsuMuted,
                  fontFamily = FontFamily.Monospace,
                  fontWeight = FontWeight.Medium,
                  fontSize = 11.sp,
                  maxLines = 1,
                )
                if (info.activeSessions > 1) {
                  Text(
                    text = "· ${info.activeSessions} ACT",
                    color = TsuAccent,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                  )
                }
              }
              Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier = Modifier
                    .size(6.dp)
                    .background(if (info.streaming) TsuAccent else TsuPipIdle, RectangleShape),
                )
                Text(
                  text = statusText,
                  color = TsuMuted,
                  fontFamily = style.telemetryFontFamily,
                  fontWeight = FontWeight.Bold,
                  fontSize = 11.sp,
                  letterSpacing = 0.9.sp,
                )
                Box(
                  modifier = Modifier
                    .border(0.8.dp, TsuOuterBorder, RectangleShape)
                    .clickable(enabled = touchUnlocked, onClick = onTogglePage)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                  Text(
                    text = "02/03",
                    color = TsuArtist,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp,
                  )
                }
              }
            }

            Box(
              modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(TsuSubDivider, RectangleShape),
            )

            // Live request / tool stream feed
            val visibleEvents = info.events.takeLast(6)
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
              if (visibleEvents.isEmpty()) {
                Text(
                  text = if (info.active) "WAITING FOR REQUEST STREAM..." else "NO ACTIVE ANTIGRAVITY LOG",
                  color = TsuLabel,
                  fontFamily = FontFamily.Monospace,
                  fontSize = 12.sp,
                )
              } else {
                for (ev in visibleEvents) {
                  val tagColor = when {
                    ev.status == "RUN" -> TsuAccent
                    ev.tag == "CMD" || ev.tag == "TOOL" -> TsuTrackNum
                    else -> TsuMuted
                  }
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = ev.time,
                      color = TsuLabel,
                      fontFamily = FontFamily.Monospace,
                      fontSize = 11.sp,
                      maxLines = 1,
                    )
                    Text(
                      text = "[${ev.tag}]",
                      color = tagColor,
                      fontFamily = FontFamily.Monospace,
                      fontWeight = FontWeight.Bold,
                      fontSize = 11.sp,
                      maxLines = 1,
                    )
                    Text(
                      text = ev.summary,
                      color = if (ev.status == "RUN") TsuAccent else TsuFg,
                      fontFamily = FontFamily.Monospace,
                      fontSize = 11.5.sp,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f),
                    )
                    Box(
                      modifier = Modifier
                        .size(4.dp)
                        .background(if (ev.status == "RUN") TsuAccent else TsuPipIdle.copy(alpha = 0.6f), RectangleShape),
                    )
                  }
                }
              }
            }
          }
        }
      }

      // Bottom Spend & Token Footer (height matches TsugumoriMediaHeroCard footer)
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .drawBehind {
            drawLine(TsuLineColor, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
          }
          .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "~${fmtUsd(info.todayCostUsd)}",
              color = TsuAccent,
              fontFamily = FontFamily.Monospace,
              fontWeight = FontWeight.Bold,
              fontSize = 20.sp,
            )
            Text(
              text = "TODAY ${fmtTokens(info.todayTokens)} TOK",
              color = TsuFg,
              fontFamily = FontFamily.Monospace,
              fontWeight = FontWeight.Bold,
              fontSize = 12.5.sp,
            )
          }
          Text(
            text = "SESS ~${fmtUsd(info.sessionCostUsd)} · ${fmtTokens(info.sessionTokens)}",
            color = TsuMuted,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "IN ${fmtTokens(info.todayInputTokens)}  CACHE ${fmtTokens(info.todayCacheTokens)}  OUT ${fmtTokens(info.todayOutputTokens)}",
            color = TsuLabel,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "‹ SLIDE STATS ›",
            color = TsuMuted,
            fontFamily = style.telemetryFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.5.sp,
            letterSpacing = 0.8.sp,
          )
        }
      }
    }
  }
}

private val AgentColorAgy = TsuAccent       // #CC1515 crimson
private val AgentColorCc = TsuFg            // #E8E8E8 bone white
private val AgentColorCodex = TsuTrackNum   // #D76151 terracotta

private fun fmtShortDate(isoDay: String): String {
  if (isoDay.length < 10) return isoDay.uppercase(Locale.US)
  val months = arrayOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
  val m = isoDay.substring(5, 7).toIntOrNull() ?: return isoDay
  val d = isoDay.substring(8, 10).toIntOrNull() ?: return isoDay
  return if (m in 1..12) "${months[m - 1]} $d" else isoDay
}

/**
 * Multi-agent token & cost analytics hero card (Antigravity, Command Code, Codex).
 * Supports live `TOKENS ↔ COST` and `ALL / 30D` toggles at exact hero-card height.
 */
@Composable
private fun AgentAnalyticsHeroCard(
  analytics: DockAgentAnalytics?,
  touchUnlocked: Boolean,
  onStepPage: (Int) -> Unit,
  onTogglePage: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  var showCost by remember { mutableStateOf(false) }
  var showAllDays by remember { mutableStateOf(true) }

  val swipeMod = if (touchUnlocked) {
    Modifier.pointerInput(Unit) {
      var accumX = 0f
      val thresholdPx = 48.dp.toPx()
      detectHorizontalDragGestures(
        onDragStart = { accumX = 0f },
        onDragEnd = {
          if (accumX <= -thresholdPx) onStepPage(1)
          else if (accumX >= thresholdPx) onStepPage(-1)
          accumX = 0f
        },
        onDragCancel = { accumX = 0f },
        onHorizontalDrag = { change, dragAmount ->
          accumX += dragAmount
          if (abs(accumX) >= thresholdPx) change.consume()
        },
      )
    }
  } else {
    Modifier
  }

  val agents = analytics?.agents?.takeIf { it.isNotEmpty() } ?: listOf(
    DockAgentStat(id = "agy", name = "Antigravity"),
    DockAgentStat(id = "cc", name = "Command Code"),
    DockAgentStat(id = "codex", name = "Codex"),
  )
  val rawDaily = analytics?.daily.orEmpty()
  val daily = if (showAllDays) rawDaily else rawDaily.takeLast(30)

  Box(
    modifier = modifier
      .background(TsuSurface, RectangleShape)
      .border(1.dp, TsuOuterBorder, RectangleShape)
      .drawBehind {
        val len = 11.dp.toPx()
        val sw = 1.dp.toPx()
        drawLine(TsuAccent, Offset(0f, 0f), Offset(len, 0f), sw)
        drawLine(TsuAccent, Offset(0f, 0f), Offset(0f, len), sw)
        drawLine(TsuAccent, Offset(size.width - len, size.height), Offset(size.width, size.height), sw)
        drawLine(TsuAccent, Offset(size.width, size.height - len), Offset(size.width, size.height), sw)
      }
      .padding(1.dp)
      .then(swipeMod),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .wrapContentHeight(),
    ) {
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val bodyHeight = (maxWidth * 0.36f).coerceAtLeast(156.dp)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(bodyHeight)
            .drawBehind {
              val step = 24.dp.toPx().coerceAtLeast(1f)
              val gridColor = TsuAccent.copy(alpha = 0.03f)
              var x = 0f
              while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                x += step
              }
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Left: Total Hero Readout + Top 3 Agents
          Column(
            modifier = Modifier
              .weight(0.44f)
              .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(
              modifier = Modifier.clickable(enabled = touchUnlocked) { showCost = !showCost },
            ) {
              Text(
                text = if (showCost) fmtUsd(analytics?.totalCostUsd ?: 0.0) else fmtTokens(analytics?.totalTokens ?: 0L),
                color = if (showCost) TsuAccent else TsuFg,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 25.sp,
                maxLines = 1,
              )
              Text(
                text = "${analytics?.totalSessions ?: 0} SESSIONS" + if (showCost) " · EST" else "",
                color = TsuLabel,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
              )
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
              for (ag in agents) {
                val color = when (ag.id) {
                  "agy" -> AgentColorAgy
                  "cc" -> AgentColorCc
                  else -> AgentColorCodex
                }
                val rightVal = if (showCost) fmtUsd(ag.costUsd) else fmtTokens(ag.tokens)
                val pctStr = String.format(Locale.US, "%.1f%%", if (showCost) ag.costPercent else ag.tokenPercent)
                val subRight = if (showCost) "${fmtTokens(ag.tokens)} tok" else fmtUsd(ag.costUsd)
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Row(
                      horizontalArrangement = Arrangement.spacedBy(5.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Box(
                        modifier = Modifier
                          .size(6.dp)
                          .background(color, RectangleShape),
                      )
                      Text(
                        text = ag.name,
                        color = TsuFg,
                        fontFamily = style.telemetryFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    Text(
                      text = rightVal,
                      color = TsuFg,
                      fontFamily = FontFamily.Monospace,
                      fontWeight = FontWeight.Bold,
                      fontSize = 11.sp,
                      maxLines = 1,
                    )
                  }
                  Text(
                    text = "$pctStr · ${ag.sessions}s · $subRight",
                    color = TsuLabel,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }

          Box(
            modifier = Modifier
              .width(1.dp)
              .fillMaxHeight()
              .background(TsuSubDivider, RectangleShape),
          )

          // Right: Daily Multi-Line Area Chart
          Column(
            modifier = Modifier
              .weight(0.56f)
              .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = if (showCost) "DAILY COST" else "DAILY TOKENS",
                color = TsuMuted,
                fontFamily = style.telemetryFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 0.8.sp,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AnalyticsMiniChip(
                  text = if (showCost) "USD" else "TOK",
                  active = showCost,
                  enabled = touchUnlocked,
                  onClick = { showCost = !showCost },
                )
                AnalyticsMiniChip(
                  text = if (showAllDays) "ALL" else "30D",
                  active = !showAllDays,
                  enabled = touchUnlocked,
                  onClick = { showAllDays = !showAllDays },
                )
                AnalyticsMiniChip(
                  text = "03/03",
                  active = false,
                  enabled = touchUnlocked,
                  onClick = onTogglePage,
                )
              }
            }

            DailyMultiLineChart(
              daily = daily,
              showCost = showCost,
              modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              val firstDate = daily.firstOrNull()?.date?.let(::fmtShortDate) ?: "--"
              val midDate = if (daily.size >= 3) fmtShortDate(daily[daily.size / 2].date) else ""
              val lastDate = daily.lastOrNull()?.date?.let(::fmtShortDate) ?: "--"
              Text(text = firstDate, color = TsuLabel, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
              if (midDate.isNotEmpty()) {
                Text(text = midDate, color = TsuLabel, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
              }
              Text(text = lastDate, color = TsuLabel, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
            }
          }
        }
      }

      // Bottom Totals / Cost-by-Type Footer (exact same footprint as Media & AGY cards)
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .drawBehind {
            drawLine(TsuLineColor, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
          }
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (showCost) {
          val cIn = analytics?.inputCostUsd ?: 0.0
          val cCache = analytics?.cacheCostUsd ?: 0.0
          val cOut = analytics?.outputCostUsd ?: 0.0
          val cSum = (cIn + cCache + cOut).coerceAtLeast(0.001)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .height(4.dp)
              .background(TsuSeekTrack, RectangleShape),
          ) {
            if (cIn > 0.0) {
              Box(modifier = Modifier.weight((cIn / cSum).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(TsuFg, RectangleShape))
            }
            if (cCache > 0.0) {
              Box(modifier = Modifier.weight((cCache / cSum).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(TsuLabel, RectangleShape))
            }
            if (cOut > 0.0) {
              Box(modifier = Modifier.weight((cOut / cSum).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().background(TsuAccent, RectangleShape))
            }
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          if (showCost) {
            TotalMiniStat("INPUT", fmtUsd(analytics?.inputCostUsd ?: 0.0), TsuFg)
            TotalMiniStat("CACHE READ", fmtUsd(analytics?.cacheCostUsd ?: 0.0), TsuMuted)
            TotalMiniStat("OUTPUT", fmtUsd(analytics?.outputCostUsd ?: 0.0), TsuAccent)
            TotalMiniStat("SAVED", fmtUsd(analytics?.cacheSavingsUsd ?: 0.0), TsuFg)
          } else {
            TotalMiniStat("PROCESSED", fmtTokens(analytics?.totalTokens ?: 0L), TsuFg)
            TotalMiniStat("CACHED", fmtTokens(analytics?.cachedInputTokens ?: 0L), TsuMuted)
            TotalMiniStat("UNCACHED", fmtTokens(analytics?.uncachedInputTokens ?: 0L), TsuMuted)
            TotalMiniStat("OUTPUT", fmtTokens(analytics?.outputTokens ?: 0L), TsuFg)
            TotalMiniStat("SAVED", fmtUsd(analytics?.cacheSavingsUsd ?: 0.0), TsuAccent)
          }
        }
      }
    }
  }
}

@Composable
private fun AnalyticsMiniChip(
  text: String,
  active: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  Box(
    modifier = Modifier
      .border(0.8.dp, if (active) TsuAccent else TsuOuterBorder, RectangleShape)
      .background(if (active) TsuAccent.copy(alpha = 0.18f) else Color.Transparent, RectangleShape)
      .clickable(enabled = enabled, onClick = onClick)
      .padding(horizontal = 5.dp, vertical = 1.dp),
  ) {
    Text(
      text = text,
      color = if (active) TsuFg else TsuArtist,
      fontFamily = FontFamily.Monospace,
      fontWeight = FontWeight.Bold,
      fontSize = 9.sp,
    )
  }
}

@Composable
private fun TotalMiniStat(
  label: String,
  value: String,
  valueColor: Color,
) {
  Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
    Text(
      text = label,
      color = TsuLabel,
      fontFamily = FontFamily.Monospace,
      fontSize = 8.5.sp,
      maxLines = 1,
    )
    Text(
      text = value,
      color = valueColor,
      fontFamily = FontFamily.Monospace,
      fontWeight = FontWeight.Bold,
      fontSize = 12.5.sp,
      maxLines = 1,
    )
  }
}

@Composable
private fun DailyMultiLineChart(
  daily: List<DockDailyPoint>,
  showCost: Boolean,
  modifier: Modifier = Modifier,
) {
  Canvas(modifier = modifier) {
    val gridColor = TsuSubDivider
    val h = size.height
    val w = size.width
    drawLine(gridColor, Offset(0f, 2f), Offset(w, 2f), 1.dp.toPx())
    drawLine(gridColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), 1.dp.toPx())
    drawLine(TsuOuterBorder, Offset(0f, h - 1f), Offset(w, h - 1f), 1.dp.toPx())

    if (daily.size < 2) return@Canvas
    val agyVals = daily.map { if (showCost) it.agyCost else it.agyTokens.toDouble() }
    val ccVals = daily.map { if (showCost) it.ccCost else it.ccTokens.toDouble() }
    val codexVals = daily.map { if (showCost) it.codexCost else it.codexTokens.toDouble() }
    val maxVal = maxOf(
      agyVals.maxOrNull() ?: 0.0,
      ccVals.maxOrNull() ?: 0.0,
      codexVals.maxOrNull() ?: 0.0,
      1.0,
    )

    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      typeface = Typeface.MONOSPACE
      textSize = 8.5.dp.toPx()
      color = android.graphics.Color.rgb(0x8F, 0x84, 0x7C)
    }
    val nc = drawContext.canvas.nativeCanvas
    val maxLabel = if (showCost) fmtUsd(maxVal) else fmtTokens(maxVal.toLong())
    nc.drawText(maxLabel, 2f, 10.dp.toPx(), labelPaint)

    fun drawSeries(vals: List<Double>, color: Color, fillAlpha: Float) {
      val linePath = Path()
      val fillPath = Path()
      val dx = w / (vals.size - 1).coerceAtLeast(1)
      fun yAt(v: Double): Float = (h - 2f) - ((v / maxVal).toFloat().coerceIn(0f, 1f) * (h - 6f))
      val y0 = yAt(vals[0])
      linePath.moveTo(0f, y0)
      fillPath.moveTo(0f, h - 1f)
      fillPath.lineTo(0f, y0)
      var prevX = 0f
      var prevY = y0
      for (i in 1 until vals.size) {
        val x = i * dx
        val y = yAt(vals[i])
        val midX = (prevX + x) * 0.5f
        linePath.cubicTo(midX, prevY, midX, y, x, y)
        fillPath.cubicTo(midX, prevY, midX, y, x, y)
        prevX = x
        prevY = y
      }
      fillPath.lineTo(w, h - 1f)
      fillPath.close()
      drawPath(path = fillPath, color = color.copy(alpha = fillAlpha))
      drawPath(
        path = linePath,
        color = color,
        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
      )
    }

    drawSeries(agyVals, AgentColorAgy, 0.18f)
    drawSeries(codexVals, AgentColorCodex, 0.10f)
    drawSeries(ccVals, AgentColorCc, 0.12f)
  }
}

/**
 * Hyprland Quickshell Tsugumori Player.qml Hero Card (without the TSUGUMORI header bar).
 */
@Composable
private fun TsugumoriMediaHeroCard(
  workstation: DockWorkstationStatus?,
  touchUnlocked: Boolean,
  onAction: (String) -> Unit,
  onSeek: (Double) -> Unit,
  onTogglePage: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val activeMedia = workstation?.media?.takeIf { it.status != "Stopped" }
  val mediaAvailable = activeMedia != null
  val isPlaying = activeMedia?.status == "Playing"
  val isAd = activeMedia?.let { isLikelyAdMedia(it) } == true
  val title = activeMedia?.title?.takeIf { it.isNotBlank() } ?: "NO MEDIA"
  val artist = if (activeMedia != null) {
    activeMedia.artist.takeIf { it.isNotBlank() } ?: "UNKNOWN ARTIST"
  } else {
    ""
  }
  val album = when {
    activeMedia == null -> "NO MEDIA SOURCE"
    activeMedia.album.isNotBlank() -> activeMedia.album
    else -> "MPRIS SOURCE"
  }
  val trackNumText = if (activeMedia != null && activeMedia.trackNumber > 0) {
    String.format(Locale.US, "%02d", activeMedia.trackNumber)
  } else {
    "--"
  }
  val statusText = when {
    activeMedia == null -> "IDLE"
    isAd -> "AD"
    isPlaying -> "PLAYING"
    else -> "PAUSED"
  }

  // Smooth vsync-synced sub-pixel elapsed time interpolation with drift-tolerant poll anchoring.
  val serverPos = activeMedia?.positionSecs ?: 0.0
  val lengthSecs = activeMedia?.lengthSecs ?: 0.0
  val canSeek = activeMedia != null && activeMedia.canSeek && lengthSecs > 0.0
  val maxLen = if (lengthSecs > 0.0) lengthSecs else Double.MAX_VALUE
  val trackKey = "${activeMedia?.title.orEmpty()}|${activeMedia?.artist.orEmpty()}"
  var anchorPosSecs by remember { mutableDoubleStateOf(serverPos.coerceIn(0.0, maxLen)) }
  var anchorNanos by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }
  var lastTrackKey by remember { mutableStateOf("") }
  var displayPosSecs by remember { mutableDoubleStateOf(serverPos.coerceIn(0.0, maxLen)) }
  var isScrubbing by remember { mutableStateOf(false) }

  LaunchedEffect(serverPos, trackKey, isPlaying, maxLen) {
    if (isScrubbing) return@LaunchedEffect
    val clamped = serverPos.coerceIn(0.0, maxLen)
    if (trackKey != lastTrackKey || !isPlaying || abs(clamped - displayPosSecs) > 1.5) {
      anchorPosSecs = clamped
      anchorNanos = SystemClock.elapsedRealtimeNanos()
      displayPosSecs = clamped
    }
    lastTrackKey = trackKey
  }
  LaunchedEffect(isPlaying, maxLen) {
    while (isPlaying) {
      withFrameNanos {
        if (!isScrubbing) {
          val elapsedSecs = (SystemClock.elapsedRealtimeNanos() - anchorNanos) / 1_000_000_000.0
          displayPosSecs = (anchorPosSecs + elapsedSecs).coerceIn(0.0, maxLen)
        }
      }
    }
  }

  Box(
    modifier = modifier
      .background(TsuSurface, RectangleShape)
      .border(1.dp, TsuOuterBorder, RectangleShape)
      .drawBehind {
        // Exact Player.qml outer crimson corner brackets (top-left & bottom-right, 11dp)
        val len = 11.dp.toPx()
        val sw = 1.dp.toPx()
        drawLine(TsuAccent, Offset(0f, 0f), Offset(len, 0f), sw)
        drawLine(TsuAccent, Offset(0f, 0f), Offset(0f, len), sw)
        drawLine(TsuAccent, Offset(size.width - len, size.height), Offset(size.width, size.height), sw)
        drawLine(TsuAccent, Offset(size.width, size.height - len), Offset(size.width, size.height), sw)
      }
      .padding(1.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .wrapContentHeight(),
    ) {
      // Main split row locked strictly to the 32x32 glyph square height
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val squareHeight = (maxWidth * 0.36f).coerceAtLeast(156.dp)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .height(squareHeight),
        ) {
          // Left artwork/glyph matrix area (~36%, exact square)
          Box(
            modifier = Modifier
              .weight(0.36f)
              .fillMaxHeight()
              .drawBehind {
                drawLine(
                  color = TsuLineColor,
                  start = Offset(size.width, 0f),
                  end = Offset(size.width, size.height),
                  strokeWidth = 1.dp.toPx(),
                )
              }
              .padding(6.dp),
            contentAlignment = Alignment.Center,
          ) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                  // Player.qml inner brackets (#7d6b5e, 15dp, top-right & bottom-left)
                  val len = 15.dp.toPx()
                  val sw = 1.2.dp.toPx()
                  drawLine(TsuInnerBracket, Offset(size.width - len, 0f), Offset(size.width, 0f), sw)
                  drawLine(TsuInnerBracket, Offset(size.width, 0f), Offset(size.width, len), sw)
                  drawLine(TsuInnerBracket, Offset(0f, size.height), Offset(len, size.height), sw)
                  drawLine(TsuInnerBracket, Offset(0f, size.height - len), Offset(0f, size.height), sw)
                }
                .padding(4.dp),
            ) {
              TsugumoriGlyphMatrix(
                title = title,
                artist = artist,
                mediaAvailable = mediaAvailable,
                modifier = Modifier.fillMaxSize(),
              )
            }
          }

          // Right metadata + transport area (~64%) with faint 24dp #cc1515 grid
          Box(
            modifier = Modifier
              .weight(0.64f)
              .fillMaxHeight()
              .clipToBounds()
              .drawBehind {
                val step = 24.dp.toPx().coerceAtLeast(1f)
                val gridColor = TsuAccent.copy(alpha = 0.035f)
                var x = 0f
                while (x < size.width) {
                  drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                  x += step
                }
                var y = 0f
                while (y < size.height) {
                  drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                  y += step
                }
              }
              .padding(horizontal = 12.dp, vertical = 8.dp),
          ) {
            Column(
              modifier = Modifier.fillMaxSize(),
              verticalArrangement = Arrangement.SpaceBetween,
            ) {
              // 01 //  ...  ■ PLAYING
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "$trackNumText //",
                  color = TsuTrackNum,
                  fontFamily = style.telemetryFontFamily,
                  fontWeight = FontWeight.Bold,
                  fontSize = 12.sp,
                  letterSpacing = 1.0.sp,
                )
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Box(
                    modifier = Modifier
                      .size(6.dp)
                      .background(if (isPlaying || isAd) TsuAccent else TsuPipIdle, RectangleShape),
                  )
                  Text(
                    text = statusText,
                    color = TsuMuted,
                    fontFamily = style.telemetryFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 1.0.sp,
                  )
                  Box(
                    modifier = Modifier
                      .border(0.8.dp, TsuOuterBorder, RectangleShape)
                      .clickable(enabled = touchUnlocked, onClick = onTogglePage)
                      .padding(horizontal = 5.dp, vertical = 1.dp),
                  ) {
                    Text(
                      text = "01/03",
                      color = TsuArtist,
                      fontFamily = FontFamily.Monospace,
                      fontWeight = FontWeight.Bold,
                      fontSize = 9.5.sp,
                    )
                  }
                }
              }

              // Track Title + Artist
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = title,
                  color = TsuFg,
                  fontFamily = style.fontFamily,
                  fontWeight = FontWeight.Bold,
                  fontSize = 24.sp,
                  lineHeight = 26.sp,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                if (artist.isNotBlank()) {
                  Text(
                    text = artist,
                    color = TsuArtist,
                    fontFamily = style.fontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }

              // Album Row
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(TsuSubDivider, RectangleShape),
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = "ALBUM",
                    color = TsuLabel,
                    fontFamily = style.telemetryFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                  )
                  Text(
                    text = album,
                    color = TsuArtist,
                    fontFamily = style.telemetryFontFamily,
                    fontSize = 12.5.sp,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }

              // Transport Buttons
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (isAd) 6.dp else 8.dp),
              ) {
                TsuTransportButton(
                  label = "PREV",
                  enabled = touchUnlocked && mediaAvailable,
                  primary = false,
                  onClick = { onAction("media_prev") },
                  modifier = Modifier.weight(if (isAd) 0.85f else 1f),
                )
                TsuTransportButton(
                  label = if (isPlaying) "PAUSE" else "PLAY",
                  enabled = touchUnlocked && mediaAvailable,
                  primary = !isAd,
                  onClick = { onAction("media_play_pause") },
                  modifier = Modifier.weight(if (isAd) 1.15f else 1.4f),
                )
                TsuTransportButton(
                  label = "NEXT",
                  enabled = touchUnlocked && mediaAvailable,
                  primary = false,
                  onClick = { onAction("media_next") },
                  modifier = Modifier.weight(if (isAd) 0.85f else 1f),
                )
                if (isAd) {
                  TsuTransportButton(
                    label = "SKIP AD",
                    enabled = touchUnlocked && mediaAvailable,
                    primary = true,
                    onClick = { onAction("skip_ad") },
                    modifier = Modifier.weight(1.05f),
                  )
                }
              }
            }
          }
        }
      }

      // Bottom Progress Section: elapsed time / TOTAL // + 21-tick ruler + seek bar
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .drawBehind {
            drawLine(TsuLineColor, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
          }
          .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = fmtMediaTime(displayPosSecs),
            color = TsuFg,
            fontFamily = style.telemetryFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
          )
          Text(
            text = "TOTAL // ${if (lengthSecs > 0.0) fmtMediaTime(lengthSecs) else "--:--"}",
            color = TsuMuted,
            fontFamily = style.telemetryFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            letterSpacing = 0.8.sp,
          )
        }

        // 21-tick precision ruler (Player.qml)
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .drawBehind {
              val ticks = 21
              val sw = 1.5.dp.toPx()
              for (i in 0 until ticks) {
                val x = (i.toFloat() / (ticks - 1)) * (size.width - sw)
                val major = i % 5 == 0
                val h = if (major) 8.dp.toPx() else 4.dp.toPx()
                val c = if (major) TsuTickMajor else TsuTickMinor
                drawLine(c, Offset(x, size.height - h), Offset(x, size.height), sw)
              }
            },
        )

        // Interactive seek bar (sub-pixel Canvas rendering for smooth 120Hz motion)
        val progressFrac = if (lengthSecs > 0.0) {
          (displayPosSecs / lengthSecs).toFloat().coerceIn(0f, 1f)
        } else {
          0f
        }
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(touchUnlocked, canSeek, lengthSecs) {
              if (!touchUnlocked || !canSeek) return@pointerInput
              detectTapGestures { offset ->
                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                val target = frac.toDouble() * lengthSecs
                anchorPosSecs = target
                anchorNanos = SystemClock.elapsedRealtimeNanos()
                displayPosSecs = target
                onSeek(target)
              }
            }
            .pointerInput(touchUnlocked, canSeek, lengthSecs) {
              if (!touchUnlocked || !canSeek) return@pointerInput
              detectHorizontalDragGestures(
                onDragStart = { offset ->
                  isScrubbing = true
                  val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                  displayPosSecs = frac.toDouble() * lengthSecs
                },
                onDragEnd = {
                  isScrubbing = false
                  val target = displayPosSecs.coerceIn(0.0, maxLen)
                  anchorPosSecs = target
                  anchorNanos = SystemClock.elapsedRealtimeNanos()
                  onSeek(target)
                },
                onDragCancel = { isScrubbing = false },
                onHorizontalDrag = { change, _ ->
                  change.consume()
                  val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                  displayPosSecs = frac.toDouble() * lengthSecs
                },
              )
            },
        ) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            val trackH = 4.dp.toPx()
            val handleW = 6.dp.toPx()
            val handleH = 16.dp.toPx()
            val centerY = size.height * 0.5f
            val trackTop = centerY - trackH * 0.5f
            drawRect(
              color = TsuSeekTrack,
              topLeft = Offset(0f, trackTop),
              size = Size(size.width, trackH),
            )
            drawRect(
              color = TsuAccent,
              topLeft = Offset(0f, trackTop),
              size = Size(size.width * progressFrac, trackH),
            )
            val handleX = (size.width - handleW) * progressFrac
            drawRect(
              color = if (canSeek) TsuFg else Color(0xFF665B55),
              topLeft = Offset(handleX, centerY - handleH * 0.5f),
              size = Size(handleW, handleH),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun DockVolumeAndMacroPanel(
  workstation: DockWorkstationStatus?,
  touchUnlocked: Boolean,
  onAction: (String) -> Unit,
  onSetVolume: (Int) -> Unit,
  onClipPush: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val connected = workstation != null
  val serverVol = (workstation?.volumePercent ?: 0).coerceIn(0, 100)
  val isMuted = workstation?.volumeMuted == true
  var displayVol by remember { mutableIntStateOf(serverVol) }
  var isScrubbing by remember { mutableStateOf(false) }

  LaunchedEffect(serverVol) {
    if (!isScrubbing) {
      displayVol = serverVol
    }
  }

  val volFrac = (displayVol / 100f).coerceIn(0f, 1f)
  val controlsEnabled = touchUnlocked && connected

  Box(
    modifier = modifier
      .background(TsuSurface, RectangleShape)
      .border(1.dp, TsuOuterBorder, RectangleShape)
      .drawBehind {
        val len = 11.dp.toPx()
        val sw = 1.dp.toPx()
        drawLine(TsuAccent, Offset(0f, 0f), Offset(len, 0f), sw)
        drawLine(TsuAccent, Offset(0f, 0f), Offset(0f, len), sw)
        drawLine(TsuAccent, Offset(size.width - len, size.height), Offset(size.width, size.height), sw)
        drawLine(TsuAccent, Offset(size.width, size.height - len), Offset(size.width, size.height), sw)
      }
      .padding(1.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 14.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // Top half: Wide 21-tick interactive volume ruler
      Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "VOL //",
              color = TsuLabel,
              fontFamily = style.telemetryFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 12.sp,
              letterSpacing = 1.0.sp,
            )
            Text(
              text = if (!connected) "--" else if (isMuted) "MUTED" else "${displayVol}%",
              color = if (isMuted) TsuAccent else TsuFg,
              fontFamily = FontFamily.Monospace,
              fontWeight = FontWeight.Bold,
              fontSize = 16.sp,
            )
          }
          Box(
            modifier = Modifier
              .height(28.dp)
              .background(
                if (isMuted && controlsEnabled) TsuAccent.copy(alpha = 0.20f) else Color(0xFF12100F),
                RectangleShape,
              )
              .border(
                1.dp,
                when {
                  isMuted && controlsEnabled -> TsuAccent
                  controlsEnabled -> Color(0xFF6B5B51)
                  else -> TsuSubDivider
                },
                RectangleShape,
              )
              .clickable(enabled = controlsEnabled) { onAction("vol_mute") }
              .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = if (isMuted) "UNMUTE" else "MUTE",
              color = if (controlsEnabled) TsuFg else Color(0xFF665B55),
              fontFamily = style.telemetryFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 11.sp,
              letterSpacing = 0.9.sp,
              maxLines = 1,
            )
          }
        }

        // 21-tick precision ruler
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .drawBehind {
              val ticks = 21
              val sw = 1.5.dp.toPx()
              for (i in 0 until ticks) {
                val x = (i.toFloat() / (ticks - 1)) * (size.width - sw)
                val major = i % 5 == 0
                val h = if (major) 8.dp.toPx() else 4.dp.toPx()
                val c = if (major) TsuTickMajor else TsuTickMinor
                drawLine(c, Offset(x, size.height - h), Offset(x, size.height), sw)
              }
            },
        )

        // Interactive volume scrubber
        BoxWithConstraints(
          modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(controlsEnabled) {
              if (!controlsEnabled) return@pointerInput
              detectTapGestures { offset ->
                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                val target = (frac * 100f).roundToInt().coerceIn(0, 100)
                displayVol = target
                onSetVolume(target)
              }
            }
            .pointerInput(controlsEnabled) {
              if (!controlsEnabled) return@pointerInput
              detectHorizontalDragGestures(
                onDragStart = { offset ->
                  isScrubbing = true
                  val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                  displayVol = (frac * 100f).roundToInt().coerceIn(0, 100)
                },
                onDragEnd = {
                  isScrubbing = false
                  onSetVolume(displayVol.coerceIn(0, 100))
                },
                onDragCancel = { isScrubbing = false },
                onHorizontalDrag = { change, _ ->
                  change.consume()
                  val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                  displayVol = (frac * 100f).roundToInt().coerceIn(0, 100)
                },
              )
            },
          contentAlignment = Alignment.CenterStart,
        ) {
          val maxW = maxWidth
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(4.dp)
              .background(TsuSeekTrack, RectangleShape),
          ) {
            Box(
              modifier = Modifier
                .fillMaxWidth(volFrac)
                .fillMaxHeight()
                .background(if (isMuted) TsuPipIdle else TsuAccent, RectangleShape),
            )
          }
          val handleOffset = (maxW - 6.dp) * volFrac
          Box(
            modifier = Modifier
              .offset(x = handleOffset)
              .width(6.dp)
              .height(16.dp)
              .background(if (connected) TsuFg else Color(0xFF665B55), RectangleShape),
          )
        }
      }

      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(1.dp)
          .background(TsuLineColor, RectangleShape),
      )

      // Bottom half: PC Macro Deck Row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        TsuTransportButton(
          label = "LOCK",
          enabled = controlsEnabled,
          primary = false,
          onClick = { onAction("lock_pc") },
          modifier = Modifier
            .weight(1f)
            .height(38.dp),
        )
        TsuTransportButton(
          label = "SLEEP",
          enabled = controlsEnabled,
          primary = false,
          onClick = { onAction("sleep_pc") },
          modifier = Modifier
            .weight(1f)
            .height(38.dp),
        )
        TsuTransportButton(
          label = "CLIP",
          enabled = controlsEnabled,
          primary = false,
          onClick = onClipPush,
          modifier = Modifier
            .weight(1f)
            .height(38.dp),
        )
        TsuTransportButton(
          label = "SHOT",
          enabled = controlsEnabled,
          primary = false,
          onClick = { onAction("screenshot_pc") },
          modifier = Modifier
            .weight(1f)
            .height(38.dp),
        )
        TsuTransportButton(
          label = "TERM",
          enabled = controlsEnabled,
          primary = false,
          onClick = { onAction("open_terminal") },
          modifier = Modifier
            .weight(1f)
            .height(38.dp),
        )
      }
    }
  }
}

private data class GlyphCell(
  val ch: Char,
  val alpha: Float,
  val isRed: Boolean,
)

/**
 * Deterministic 32x32 procedural glyph matrix matching Quickshell `PlayerGlyph.qml`.
 */
@Composable
private fun TsugumoriGlyphMatrix(
  title: String,
  artist: String,
  mediaAvailable: Boolean,
  modifier: Modifier = Modifier,
) {
  val cells = remember(title, artist, mediaAvailable) {
    generateGlyphSignature(title, artist, mediaAvailable)
  }
  Canvas(modifier = modifier) {
    val grid = 32
    val cellW = size.width / grid
    val cellH = size.height / grid
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      typeface = Typeface.MONOSPACE
      textAlign = Paint.Align.CENTER
      textSize = (cellH * 0.96f).coerceAtLeast(4f)
    }
    val nc = drawContext.canvas.nativeCanvas
    val baselineOffset = (paint.descent() + paint.ascent()) * 0.5f
    for (row in 0 until grid) {
      val cy = row * cellH + cellH * 0.5f - baselineOffset
      for (col in 0 until grid) {
        val cell = cells[row * grid + col]
        if (cell.ch == ' ') continue
        val a = (cell.alpha * 255f).roundToInt().coerceIn(0, 255)
        paint.color = if (cell.isRed) {
          android.graphics.Color.argb(a, 0xCC, 0x15, 0x15)
        } else {
          android.graphics.Color.argb(a, 0xE8, 0xE8, 0xE8)
        }
        val cx = col * cellW + cellW * 0.5f
        nc.drawText(cell.ch.toString(), cx, cy, paint)
      }
    }
  }
}

private fun generateGlyphSignature(
  title: String,
  artist: String,
  mediaAvailable: Boolean,
): Array<GlyphCell> {
  val input = "$title\u0000$artist"
  var h = 2166136261u
  for (c in input) {
    h = h xor c.code.toUInt()
    h *= 16777619u
  }
  var state = if (h == 0u) 1u else h
  fun nextRand(): Float {
    state = state * 1664525u + 1013904223u
    return state.toDouble().div(4294967296.0).toFloat()
  }

  val cx = 0.25f + nextRand() * 0.5f
  val cy = 0.28f + nextRand() * 0.44f
  val radius = 0.19f + nextRand() * 0.15f
  val angle = nextRand() * PI.toFloat()
  val offset = nextRand() * 0.25f - 0.125f

  val raw = FloatArray(1024)
  val red = BooleanArray(1024)
  for (row in 0 until 32) {
    for (col in 0 until 32) {
      val idx = row * 32 + col
      val x = (col + 0.5f) / 32f
      val y = (row + 0.5f) / 32f
      val dx = x - cx
      val dy = y - cy
      val dist = sqrt(dx * dx + dy * dy)
      val ring = exp(-abs(dist - radius) * 50f)
      val inner = exp(-abs(dist - radius * 0.54f) * 60f) * 0.48f
      val axis = exp(-abs((x - 0.5f) * cos(angle) + (y - 0.5f) * sin(angle) - offset) * 55f) * 0.70f
      val sparkle = if (nextRand() > 0.95f) 0.24f else 0f
      raw[idx] = if (mediaAvailable) (ring * 0.82f + inner + axis + sparkle).coerceIn(0f, 1f) else 0.025f
      red[idx] = mediaAvailable && axis > 0.53f && dist < radius * 1.13f
    }
  }

  val ramp = " .:;=+x*#%@"
  return Array(1024) { idx ->
    val row = idx / 32
    val col = idx % 32
    val tone = raw[idx].coerceIn(0f, 1f).toDouble().pow(0.72).toFloat()
    var ch = ramp[(tone * (ramp.length - 1)).toInt().coerceIn(0, ramp.length - 1)]
    val gx = raw[row * 32 + (col + 1).coerceAtMost(31)] - raw[row * 32 + (col - 1).coerceAtLeast(0)]
    val gy = raw[(row + 1).coerceAtMost(31) * 32 + col] - raw[(row - 1).coerceAtLeast(0) * 32 + col]
    if (tone in 0.16f..0.55f && sqrt(gx * gx + gy * gy) > 0.23f) {
      ch = when {
        abs(gx) > abs(gy) * 1.8f -> '|'
        abs(gy) > abs(gx) * 1.8f -> '='
        gx * gy > 0f -> '\\'
        else -> '/'
      }
    }
    GlyphCell(
      ch = ch,
      alpha = 0.24f + 0.76f * sqrt(tone),
      isRed = red[idx],
    )
  }
}

private fun fmtMediaTime(secsInput: Double): String {
  val total = floor(if (secsInput.isFinite() && secsInput >= 0.0) secsInput else 0.0).toLong()
  val hours = total / 3600
  val mins = (total / 60) % 60
  val secs = total % 60
  return if (hours > 0) {
    String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
  } else {
    String.format(Locale.US, "%02d:%02d", mins, secs)
  }
}

@Composable
private fun TsuTransportButton(
  label: String,
  enabled: Boolean,
  primary: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = LocalLauncherStyle.current
  val bg = when {
    primary && enabled -> TsuAccent.copy(alpha = 0.22f)
    primary -> Color(0xFF160B0B)
    enabled -> Color(0xFF12100F)
    else -> Color(0xFF0C0B0A)
  }
  val borderColor = when {
    primary && enabled -> TsuAccent
    enabled -> Color(0xFF6B5B51)
    else -> TsuSubDivider
  }
  val textColor = when {
    enabled -> TsuFg
    else -> Color(0xFF665B55)
  }
  Box(
    modifier = modifier
      .height(40.dp)
      .background(bg, RectangleShape)
      .border(1.dp, borderColor, RectangleShape)
      .clickable(enabled = enabled, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      color = textColor,
      fontFamily = style.telemetryFontFamily,
      fontWeight = FontWeight.Bold,
      fontSize = 13.sp,
      letterSpacing = 1.1.sp,
      maxLines = 1,
    )
  }
}

/**
 * Exact Hyprland Quickshell `LoqDashboard.qml` `brailleRow` waveform encoder.
 * Encodes 2 time samples per Braille cell (`U+2800`..`U+28FF`) across `totalRows * 4` vertical dot levels.
 */
internal fun buildBrailleRow(
  history: List<Int>,
  maxCols: Int,
  rowIdx: Int,
  totalRows: Int = 2,
): String {
  val lBits = intArrayOf(0x00, 0x40, 0x44, 0x46, 0x47)
  val rBits = intArrayOf(0x00, 0x80, 0xA0, 0xB0, 0xB8)
  val cols = maxCols.coerceAtLeast(1)
  val totalSamples = cols * 2
  val tail = history.takeLast(totalSamples)
  val padCount = (totalSamples - tail.size).coerceAtLeast(0)
  val vals = IntArray(totalSamples) { i ->
    if (i < padCount) -1 else tail[i - padCount].coerceIn(0, 100)
  }
  val maxLevel = totalRows * 4
  val rowMin = (totalRows - 1 - rowIdx) * 4
  val sb = StringBuilder(cols)
  var i = 0
  while (i < vals.size) {
    val vL = vals[i]
    val vR = vals[i + 1]
    val lvlL = if (vL < 0) 1 else ceil(vL / 100.0 * maxLevel).toInt().coerceIn(1, maxLevel)
    val lvlR = if (vR < 0) 1 else ceil(vR / 100.0 * maxLevel).toInt().coerceIn(1, maxLevel)
    val hL = (lvlL - rowMin).coerceIn(0, 4)
    val hR = (lvlR - rowMin).coerceIn(0, 4)
    sb.append(Char(0x2800 or lBits[hL] or rBits[hR]))
    i += 2
  }
  return sb.toString()
}

/**
 * Exact Hyprland Quickshell `LoqDashboard.qml` multi-row high-resolution Braille dot waveform
 * with dotted-leader header row (`CPU .......... 48%`). Expands vertically to fill available space.
 */
@Composable
private fun LoqBrailleGraphMetric(
  label: String,
  value: String,
  history: List<Int>,
  fillColor: Color,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = label,
        color = LoqDimText,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        letterSpacing = 0.8.sp,
        maxLines = 1,
      )
      Text(
        text = ".".repeat(40),
        color = LoqEmptyCell,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        modifier = Modifier.weight(1f),
      )
      Text(
        text = value,
        color = LoqBrightText,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 12.5.sp,
        maxLines = 1,
      )
    }
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f)
        .heightIn(min = 32.dp)
        .background(Color(0xFF070709), RectangleShape)
        .border(0.6.dp, LoqFaintBracket.copy(alpha = 0.45f), RectangleShape)
        .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
      BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.CenterStart,
      ) {
        val maxCols = ((maxWidth.value / 7.8f).toInt()).coerceIn(12, 36)
        val rowCount = ((maxHeight.value / 13f).toInt()).coerceIn(2, 5)
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
          for (row in 0 until rowCount) {
            Text(
              text = buildBrailleRow(history = history, maxCols = maxCols, rowIdx = row, totalRows = rowCount),
              color = fillColor,
              fontFamily = FontFamily.Monospace,
              fontSize = 13.sp,
              lineHeight = 13.sp,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Clip,
            )
          }
        }
      }
    }
  }
}

internal fun isLikelyAdMedia(media: DockMediaInfo?): Boolean {
  if (media == null || media.status == "Stopped") return false
  if (media.isAd) return true
  val t = media.title.trim().lowercase(Locale.ROOT)
  val a = media.artist.trim().lowercase(Locale.ROOT)
  val al = media.album.trim().lowercase(Locale.ROOT)
  if (t in setOf("ad", "ads", "advertisement", "commercial", "sponsored")) return true
  if (t.contains("advertisement") || t.contains("video will play after") || t.contains("skip ads") || t.contains("sponsored ad")) return true
  if (a in setOf("youtube ads", "advertisement", "commercial")) return true
  if (al in setOf("youtube ads", "advertisement", "commercial")) return true
  if (media.lengthSecs in 1.0..65.0 && a.isBlank()) return true
  return false
}

private fun Modifier.starkDockPlate(
  accentGraphic: Color,
  muted: Color,
): Modifier = this
  .background(Color(0xEB050508), RectangleShape)
  .border(0.8.dp, muted.copy(alpha = 0.50f), RectangleShape)
  .drawBehind {
    val lenH = 12.dp.toPx()
    val lenV = 8.dp.toPx()
    val sw = 1.4.dp.toPx()
    val w = size.width
    val h = size.height
    val c = accentGraphic.copy(alpha = 0.90f)
    drawLine(c, Offset(0f, 0f), Offset(lenH, 0f), sw)
    drawLine(c, Offset(0f, 0f), Offset(0f, lenV), sw)
    drawLine(c, Offset(w, 0f), Offset(w - lenH, 0f), sw)
    drawLine(c, Offset(w, 0f), Offset(w, lenV), sw)
    drawLine(c, Offset(0f, h), Offset(lenH, h), sw)
    drawLine(c, Offset(0f, h), Offset(0f, h - lenV), sw)
    drawLine(c, Offset(w, h), Offset(w - lenH, h), sw)
    drawLine(c, Offset(w, h), Offset(w, h - lenV), sw)
  }
