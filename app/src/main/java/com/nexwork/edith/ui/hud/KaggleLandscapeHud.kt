package com.nexwork.edith.ui.hud

import android.content.Intent
import android.graphics.Paint
import android.net.Uri
import android.text.TextPaint
import android.text.TextUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexwork.edith.data.KaggleClient
import com.nexwork.edith.data.KaggleDashboardSnapshot
import com.nexwork.edith.data.KaggleJobItem
import com.nexwork.edith.data.KaggleJobState
import com.nexwork.edith.data.KaggleVault
import com.nexwork.edith.theme.CrimsonBright
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.theme.TextPureWhite
import com.nexwork.edith.theme.TextSilver
import com.nexwork.edith.ui.motion.LocalHudReduceMotion
import com.nexwork.edith.ui.motion.hudPressable
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Frameless Stark-HUD Landscape Kaggle Telemetry Console.
 *
 * Uses the same orbital laser-traced horizon rails (`HudTelemetryRail`), left-to-right cipher
 * decode (`drawDecrypt`), and reverse retract exit choreography as `HudClock` and `HudOtaPill`—with
 * zero boxy card borders.
 */
@Composable
fun KaggleLandscapeHud(
  visible: Boolean,
  modifier: Modifier = Modifier,
  onMountedChange: (Boolean) -> Unit = {},
) {
  val revealAnim = remember { Animatable(0f) }
  var mounted by remember { mutableStateOf(visible) }
  var isRetracting by remember { mutableStateOf(false) }

  LaunchedEffect(mounted) {
    onMountedChange(mounted)
  }

  LaunchedEffect(visible) {
    if (visible) {
      isRetracting = false
      mounted = true
      val showMs = ((1f - revealAnim.value).coerceIn(0f, 1f) * 480f).roundToInt().coerceAtLeast(1)
      revealAnim.animateTo(1f, tween(showMs, easing = LinearEasing))
    } else if (mounted) {
      isRetracting = true
      val hideMs = (revealAnim.value.coerceIn(0f, 1f) * 300f).roundToInt().coerceAtLeast(1)
      revealAnim.animateTo(0f, tween(hideMs, easing = LinearEasing))
      mounted = false
      isRetracting = false
    }
  }

  if (!mounted) return

  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val style = LocalLauncherStyle.current
  val accent = style.accent
  val reduceMotion = LocalHudReduceMotion.current

  val vault = remember(context) { KaggleVault(context) }
  val client = remember { KaggleClient() }
  var snapshot by remember { mutableStateOf(KaggleDashboardSnapshot()) }
  var isSyncing by remember { mutableStateOf(false) }
  var showKeyInput by remember { mutableStateOf(false) }
  var jsonInput by remember { mutableStateOf("") }
  var keyError by remember { mutableStateOf<String?>(null) }
  var jobsFocused by remember { mutableStateOf(false) }

  LaunchedEffect(visible) {
    if (!visible) jobsFocused = false
  }

  BackHandler(enabled = visible && jobsFocused) {
    jobsFocused = false
  }

  suspend fun refreshNow() {
    val creds = vault.getCredentials()
    if (creds == null) {
      snapshot = KaggleDashboardSnapshot(configured = false)
      return
    }
    isSyncing = true
    snapshot = client.fetchDashboard(creds)
    isSyncing = false
  }

  LaunchedEffect(visible) {
    if (!visible) return@LaunchedEffect
    while (isActive) {
      refreshNow()
      delay(30_000L)
    }
  }

  val hasRunningJobs = remember(snapshot.jobs) {
    snapshot.jobs.any { it.state == KaggleJobState.RUNNING }
  }
  val runPulseState = if (hasRunningJobs && jobsFocused && !reduceMotion) {
    val pulseTransition = rememberInfiniteTransition(label = "kaggleOrbitalPulse")
    pulseTransition.animateFloat(
      initialValue = 0.35f,
      targetValue = 1.0f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 800),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "kaggleOrbitalAlpha",
    )
  } else {
    null
  }

  val reveal = revealAnim.value
  val contentAlpha = if (isRetracting) {
    val d = (1f - reveal).coerceIn(0f, 1f)
    1f - hudEaseInCubic(phase(d, 0.00f, 0.48f))
  } else {
    hudEaseOutCubic(phase(reveal, 0.24f, 0.72f))
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .statusBarsPadding()
      .padding(horizontal = 28.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Minimal frameless top bar: identity on left, quiet SYNC / KEY actions on right
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .graphicsLayer { alpha = contentAlpha },
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (snapshot.configured) {
          "SYS.KAGGLE // @${snapshot.username.uppercase()}"
        } else {
          "SYS.KAGGLE // UNLINKED"
        },
        color = accent,
        fontFamily = style.telemetryFontFamily,
        fontSize = (10.5f * style.fontScale).sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.3.sp,
      )

      Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (jobsFocused) {
          FramelessActionText(
            text = "BACK",
            color = accent,
            enabled = true,
            onClick = { jobsFocused = false },
          )
        }
        if (snapshot.configured) {
          FramelessActionText(
            text = if (isSyncing) "SYNC..." else "SYNC",
            color = accent,
            enabled = !isSyncing,
            onClick = { scope.launch { refreshNow() } },
          )
        }
        FramelessActionText(
          text = if (showKeyInput) "CLOSE" else "KEY",
          color = TextSilver.copy(alpha = 0.85f),
          enabled = true,
          onClick = {
            showKeyInput = !showKeyInput
            keyError = null
          },
        )
      }
    }

    // Single vertical stack downwards, full-width and larger
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .weight(1f),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      if (!snapshot.configured || showKeyInput) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = contentAlpha }
            .drawBehind {
              val y = size.height - 1.dp.toPx()
              drawLine(
                color = style.graphicAccent.copy(alpha = 0.55f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.dp.toPx(),
              )
            }
            .padding(bottom = 8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = "KAGGLE.AUTH // PASTE KAGGLE.JSON",
            color = TextSilver,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.5.sp,
            letterSpacing = 0.9.sp,
          )
          Box(modifier = Modifier.fillMaxWidth()) {
            if (jsonInput.isEmpty()) {
              Text(
                text = """{"username":"...","key":"..."}""",
                color = TextSilver.copy(alpha = 0.42f),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                maxLines = 1,
              )
            }
            BasicTextField(
              value = jsonInput,
              onValueChange = { jsonInput = it },
              singleLine = true,
              textStyle = TextStyle(
                color = TextPureWhite,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
              ),
              cursorBrush = SolidColor(accent),
              keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
              keyboardActions = KeyboardActions(
                onDone = {
                  if (vault.saveFromJson(jsonInput)) {
                    jsonInput = ""
                    showKeyInput = false
                    keyError = null
                    scope.launch { refreshNow() }
                  } else {
                    keyError = "INVALID KAGGLE.JSON"
                  }
                }
              ),
              modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Kaggle API token JSON" },
            )
          }
          if (keyError != null) {
            Text(
              text = keyError!!,
              color = CrimsonBright,
              fontFamily = FontFamily.Monospace,
              fontSize = 9.sp,
            )
          }
          Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            FramelessActionText(
              text = "SAVE",
              color = accent,
              enabled = jsonInput.isNotBlank(),
              onClick = {
                if (vault.saveFromJson(jsonInput)) {
                  jsonInput = ""
                  showKeyInput = false
                  keyError = null
                  scope.launch { refreshNow() }
                } else {
                  keyError = "INVALID KAGGLE.JSON"
                }
              },
            )
            if (snapshot.configured) {
              FramelessActionText(
                text = "CLEAR",
                color = CrimsonBright,
                enabled = true,
                onClick = {
                  vault.clear()
                  snapshot = KaggleDashboardSnapshot(configured = false)
                  showKeyInput = false
                },
              )
            }
          }
        }
      }

      AnimatedVisibility(
        visible = snapshot.configured && !jobsFocused,
        enter = fadeIn(tween(220)) + expandVertically(tween(240)),
        exit = fadeOut(tween(180)) + shrinkVertically(tween(220)),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          val gpuRunning = snapshot.jobs.count { it.accelerator == "GPU" && it.state == KaggleJobState.RUNNING }
          val gpuQueued = snapshot.jobs.count { it.accelerator == "GPU" && it.state == KaggleJobState.QUEUED }
          val tpuRunning = snapshot.jobs.count { it.accelerator == "TPU" && it.state == KaggleJobState.RUNNING }
          val tpuQueued = snapshot.jobs.count { it.accelerator == "TPU" && it.state == KaggleJobState.QUEUED }

          val gpuQ = snapshot.gpuQuota
          val gpuLow = gpuQ != null && gpuQ.remainingHours < 3.0
          val gpuLabel = if (gpuQ != null) {
            String.format(Locale.US, "%.1fH / %.0fH REMAINING", gpuQ.remainingHours, gpuQ.limitHours)
          } else {
            "$gpuRunning RUNNING · $gpuQueued QUEUED"
          }
          KaggleBigOrbitalRail(
            eyebrow = "KAGGLE.GPU // ACCELERATOR",
            label = gpuLabel,
            badge = if (gpuLow) "LOW" else if (gpuRunning > 0) "RUN" else "READY",
            reveal = reveal,
            isRetracting = isRetracting,
            isError = gpuLow,
            isScanning = gpuRunning > 0,
            progressFraction = gpuQ?.usedFraction,
            seedOffset = 17,
            onClick = {},
          )

          val tpuQ = snapshot.tpuQuota
          val tpuLow = tpuQ != null && tpuQ.remainingHours < 3.0
          val tpuLabel = if (tpuQ != null) {
            String.format(Locale.US, "%.1fH / %.0fH REMAINING", tpuQ.remainingHours, tpuQ.limitHours)
          } else {
            "$tpuRunning RUNNING · $tpuQueued QUEUED"
          }
          KaggleBigOrbitalRail(
            eyebrow = "KAGGLE.TPU // ACCELERATOR",
            label = tpuLabel,
            badge = if (tpuLow) "LOW" else if (tpuRunning > 0) "RUN" else "READY",
            reveal = reveal,
            isRetracting = isRetracting,
            isError = tpuLow,
            isScanning = tpuRunning > 0,
            progressFraction = tpuQ?.usedFraction,
            seedOffset = 31,
            onClick = {},
          )

          val note = snapshot.error?.let { "FAULT // $it" } ?: snapshot.quotaUnavailableNote
          if (!note.isNullOrBlank()) {
            Text(
              text = note.uppercase(),
              color = if (snapshot.error != null) CrimsonBright else TextSilver.copy(alpha = 0.62f),
              fontFamily = FontFamily.Monospace,
              fontSize = 9.sp,
              letterSpacing = 0.8.sp,
              modifier = Modifier.graphicsLayer { alpha = contentAlpha },
            )
          }
        }
      }

      val activeJobs = snapshot.jobs.count { it.state == KaggleJobState.RUNNING || it.state == KaggleJobState.QUEUED }
      val hasJobs = snapshot.configured && snapshot.jobs.isNotEmpty()
      KaggleBigOrbitalRail(
        eyebrow = if (jobsFocused) "KAGGLE.JOBS // FOCUSED STREAM" else "KAGGLE.JOBS // WORKING & PENDING",
        label = when {
          !snapshot.configured -> "AWAITING CREDENTIALS"
          isSyncing && snapshot.jobs.isEmpty() -> "QUERYING KERNELS..."
          snapshot.jobs.isEmpty() -> "NO ACTIVE SESSIONS"
          else -> "$activeJobs ACTIVE · ${snapshot.jobs.size} RECENT"
        },
        badge = when {
          jobsFocused -> "HIDE"
          hasJobs && activeJobs > 0 -> "LIVE+"
          hasJobs -> "OPEN"
          else -> "IDLE"
        },
        reveal = reveal,
        isRetracting = isRetracting,
        isError = false,
        isScanning = activeJobs > 0 || isSyncing,
        progressFraction = null,
        seedOffset = 53,
        onClick = {
          when {
            jobsFocused -> jobsFocused = false
            hasJobs -> jobsFocused = true
            snapshot.configured && !isSyncing -> scope.launch { refreshNow() }
          }
        },
      )

      AnimatedVisibility(
        visible = jobsFocused && hasJobs,
        enter = fadeIn(tween(220)) + expandVertically(tween(240)),
        exit = fadeOut(tween(180)) + shrinkVertically(tween(220)),
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f),
      ) {
        val titlePaint = remember(density, style.canvasBoldTypeface, style.fontScale) {
          TextPaint(
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
              typeface = style.canvasBoldTypeface
              textSize = with(density) { (12.5f * style.fontScale).sp.toPx() }
              letterSpacing = 0.06f
            }
          )
        }
        val subPaint = remember(density, style.telemetryTypeface, style.fontScale) {
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = style.telemetryTypeface
            textSize = with(density) { (9.5f * style.fontScale).sp.toPx() }
            letterSpacing = 0.08f
          }
        }

        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          itemsIndexed(snapshot.jobs, key = { _, job -> job.ref }) { idx, job ->
            OrbitalKaggleJobRow(
              job = job,
              index = idx,
              reveal = reveal,
              isRetracting = isRetracting,
              runPulse = runPulseState?.value ?: 1f,
              accent = accent,
              warnAccent = style.semanticWarn,
              lineAccent = style.graphicAccent,
              titlePaint = titlePaint,
              subPaint = subPaint,
              onClick = {
                runCatching {
                  val intent = Intent(Intent.ACTION_VIEW, Uri.parse(job.webUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                  }
                  context.startActivity(intent)
                }
              },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun KaggleBigOrbitalRail(
  eyebrow: String,
  label: String,
  badge: String,
  reveal: Float,
  isRetracting: Boolean,
  isError: Boolean,
  isScanning: Boolean,
  progressFraction: Float?,
  seedOffset: Int,
  onClick: () -> Unit,
) {
  val density = LocalDensity.current
  val style = LocalLauncherStyle.current
  val accent = style.accent
  val reduceMotion = LocalHudReduceMotion.current

  val sweepPhaseState = if (isScanning && progressFraction == null && !reduceMotion) {
    val sweepTransition = rememberInfiniteTransition(label = "kaggleBigSweep$seedOffset")
    sweepTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "kaggleBigSweepPhase$seedOffset",
    )
  } else {
    null
  }

  val eyebrowPaint = remember(density, style.telemetryTypeface, style.fontScale) {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      typeface = style.telemetryTypeface
      textSize = with(density) { (9.5f * style.fontScale).sp.toPx() }
      letterSpacing = 0.10f
    }
  }
  val labelPaint = remember(density, style.canvasBoldTypeface, style.fontScale) {
    TextPaint(
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = style.canvasBoldTypeface
        textSize = with(density) { (14f * style.fontScale).sp.toPx() }
        letterSpacing = 0.06f
      }
    )
  }

  val textAlpha = if (isRetracting) {
    val d = (1f - reveal).coerceIn(0f, 1f)
    1f - hudEaseInCubic(phase(d, 0.00f, 0.48f))
  } else {
    hudEaseOutCubic(phase(reveal, 0.28f, 0.72f))
  }
  val interaction = remember { MutableInteractionSource() }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(56.dp)
      .hudPressable(
        interactionSource = interaction,
        enabled = !isRetracting,
        contentDescription = listOfNotNull(eyebrow, label, badge).joinToString(", "),
        stateDescription = if (isScanning) label else null,
        onClickLabel = "Open action",
        onClick = onClick,
      )
      .drawBehind {
        if (reveal <= 0.001f) return@drawBehind
        val cx = size.width * 0.5f
        val baselineY = size.height - 4.dp.toPx()
        val strokeBase = 1.2.dp.toPx()
        val strokeFill = 2.dp.toPx()

        val trace: Float
        val decryptP: Float
        val lineAlpha: Float
        if (isRetracting) {
          val d = (1f - reveal).coerceIn(0f, 1f)
          decryptP = 1f
          trace = 1f - hudEaseInCubic(phase(d, 0.36f, 0.94f))
          lineAlpha = (trace * 4.5f).coerceIn(0f, 1f)
        } else {
          trace = hudEaseOutCubic(phase(reveal, 0.00f, 0.52f))
          decryptP = phase(reveal, 0.28f, 0.92f)
          lineAlpha = 1f
        }

        val strokeAccent = if (isError) style.semanticDangerGraphic else style.graphicAccent
        if (trace > 0.01f) {
          val leftX = cx - cx * trace
          val rightX = cx + cx * trace
          drawLine(
            color = strokeAccent.copy(alpha = style.railAlpha * lineAlpha),
            start = Offset(leftX, baselineY),
            end = Offset(rightX, baselineY),
            strokeWidth = strokeBase,
            cap = StrokeCap.Round,
          )
          if (trace in 0.02f..0.985f) {
            drawCircle(accent.copy(alpha = 0.35f * lineAlpha), 4.2.dp.toPx(), Offset(leftX, baselineY))
            drawCircle(Color.White.copy(alpha = 0.92f * lineAlpha), 1.5.dp.toPx(), Offset(leftX, baselineY))
            drawCircle(accent.copy(alpha = 0.35f * lineAlpha), 4.2.dp.toPx(), Offset(rightX, baselineY))
            drawCircle(Color.White.copy(alpha = 0.92f * lineAlpha), 1.5.dp.toPx(), Offset(rightX, baselineY))
          } else if (progressFraction != null && trace >= 0.985f) {
            val fillX = (size.width * progressFraction.coerceIn(0f, 1f)).coerceAtLeast(2.dp.toPx())
            drawLine(
              color = accent.copy(alpha = lineAlpha),
              start = Offset(0f, baselineY),
              end = Offset(fillX, baselineY),
              strokeWidth = strokeFill,
              cap = StrokeCap.Round,
            )
            drawCircle(accent.copy(alpha = 0.40f * lineAlpha), 4.5.dp.toPx(), Offset(fillX, baselineY))
            drawCircle(TextPureWhite.copy(alpha = 0.95f * lineAlpha), 1.6.dp.toPx(), Offset(fillX, baselineY))
          } else if (isScanning && trace >= 0.985f) {
            val pulseCenter = size.width * (sweepPhaseState?.value ?: 0f)
            val pulseHalf = size.width * 0.14f
            drawLine(
              color = accent.copy(alpha = 0.9f * lineAlpha),
              start = Offset((pulseCenter - pulseHalf).coerceIn(0f, size.width), baselineY),
              end = Offset((pulseCenter + pulseHalf).coerceIn(0f, size.width), baselineY),
              strokeWidth = strokeFill,
              cap = StrokeCap.Round,
            )
            drawCircle(accent.copy(alpha = 0.35f * lineAlpha), 4.2.dp.toPx(), Offset(pulseCenter, baselineY))
            drawCircle(TextPureWhite.copy(alpha = 0.92f * lineAlpha), 1.5.dp.toPx(), Offset(pulseCenter, baselineY))
          } else if (trace >= 0.985f) {
            drawCircle(accent.copy(alpha = textAlpha * 0.9f), 2.dp.toPx(), Offset(cx, baselineY))
          }
        }

        if (textAlpha > 0.005f) {
          eyebrowPaint.color = android.graphics.Color.argb((190f * textAlpha).roundToInt().coerceIn(0, 190), 203, 213, 225)
          val eyeY = 12.dp.toPx()
          if (isRetracting) {
            drawContext.canvas.nativeCanvas.drawText(eyebrow, 0f, eyeY, eyebrowPaint)
          } else {
            drawDecrypt(eyebrow, decryptP, seedOffset, eyebrowPaint, 0f, eyeY)
          }

          val availW = (size.width - 76.dp.toPx()).coerceAtLeast(64.dp.toPx())
          val fitted = TextUtils.ellipsize(label, labelPaint, availW, TextUtils.TruncateAt.END).toString()
          val alphaInt = (255f * textAlpha).roundToInt().coerceIn(0, 255)
          labelPaint.color = if (isError) {
            android.graphics.Color.argb(alphaInt, 255, 77, 94)
          } else {
            android.graphics.Color.argb(alphaInt, 248, 250, 252)
          }
          val lblY = 35.dp.toPx()
          if (isRetracting) {
            drawContext.canvas.nativeCanvas.drawText(fitted, 0f, lblY, labelPaint)
          } else {
            drawDecrypt(fitted, decryptP, seedOffset + 19, labelPaint, 0f, lblY)
          }
        }
      },
  ) {
    Text(
      text = badge,
      color = if (isError) CrimsonBright else accent,
      fontFamily = style.fontFamily,
      fontSize = (12.5f * style.fontScale).sp,
      fontWeight = FontWeight.Bold,
      letterSpacing = 1.1.sp,
      modifier = Modifier
        .align(Alignment.BottomEnd)
        .padding(bottom = 14.dp)
        .graphicsLayer { alpha = textAlpha },
    )
  }
}

@Composable
private fun OrbitalKaggleJobRow(
  job: KaggleJobItem,
  index: Int,
  reveal: Float,
  isRetracting: Boolean,
  runPulse: Float,
  accent: Color,
  warnAccent: Color,
  lineAccent: Color,
  titlePaint: TextPaint,
  subPaint: Paint,
  onClick: () -> Unit,
) {
  val rowReveal = if (isRetracting) {
    val d = (1f - reveal).coerceIn(0f, 1f)
    1f - hudEaseInCubic(phase(d, 0.00f, 0.50f))
  } else {
    val start = (0.28f + index * 0.06f).coerceAtMost(0.75f)
    phase(reveal, start, (start + 0.25f).coerceAtMost(1f))
  }
  val decryptP = rowReveal
  val textAlpha = if (isRetracting) rowReveal else hudEaseOutCubic(rowReveal)

  val pipColor = when (job.state) {
    KaggleJobState.RUNNING -> accent
    KaggleJobState.QUEUED -> warnAccent
    KaggleJobState.ERROR -> CrimsonBright
    KaggleJobState.COMPLETE, KaggleJobState.UNKNOWN -> TextSilver.copy(alpha = 0.55f)
  }
  val pipAlpha = (if (job.state == KaggleJobState.RUNNING) runPulse else 1f) * textAlpha
  val interaction = remember { MutableInteractionSource() }

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(46.dp)
      .hudPressable(
        interactionSource = interaction,
        contentDescription = "${job.title}, ${job.state.name.lowercase()}, ${job.accelerator}",
        onClickLabel = "Open job",
        onClick = onClick,
      )
      .drawBehind {
        if (textAlpha <= 0.005f) return@drawBehind
        // Faint laser hairline at bottom of row
        val lineY = size.height - 1.dp.toPx()
        drawLine(
          color = lineAccent.copy(alpha = 0.24f * rowReveal),
          start = Offset(0f, lineY),
          end = Offset(size.width * rowReveal, lineY),
          strokeWidth = 0.8.dp.toPx(),
          cap = StrokeCap.Round,
        )

        val textStart = 16.dp.toPx()
        val rightReserve = 96.dp.toPx()
        val availW = (size.width - textStart - rightReserve).coerceAtLeast(48.dp.toPx())
        val fittedTitle = TextUtils.ellipsize(
          job.title.uppercase(),
          titlePaint,
          availW,
          TextUtils.TruncateAt.END,
        ).toString()

        val alphaInt = (255f * textAlpha).roundToInt().coerceIn(0, 255)
        titlePaint.color = android.graphics.Color.argb(alphaInt, 248, 250, 252)
        val titleY = 17.dp.toPx()
        if (isRetracting) {
          drawContext.canvas.nativeCanvas.drawText(fittedTitle, textStart, titleY, titlePaint)
        } else {
          drawDecrypt(fittedTitle, decryptP, 61 + index * 7, titlePaint, textStart, titleY)
        }

        val subText = (if (job.failureMessage.isNotBlank()) job.failureMessage else job.lastRunTime.ifBlank { job.ref }).uppercase()
        val subAlphaInt = (170f * textAlpha).roundToInt().coerceIn(0, 170)
        subPaint.color = if (job.state == KaggleJobState.ERROR) {
          android.graphics.Color.argb(alphaInt, 255, 77, 94)
        } else {
          android.graphics.Color.argb(subAlphaInt, 203, 213, 225)
        }
        val subY = 33.dp.toPx()
        if (isRetracting) {
          drawContext.canvas.nativeCanvas.drawText(subText.take(48), textStart, subY, subPaint)
        } else {
          drawDecrypt(subText.take(48), decryptP, 89 + index * 11, subPaint, textStart, subY)
        }
      },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Box(
      modifier = Modifier
        .size(6.dp)
        .alpha(pipAlpha)
        .background(pipColor),
    )
    Spacer(modifier = Modifier.weight(1f))
    Row(
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.graphicsLayer { alpha = textAlpha },
    ) {
      Text(
        text = job.accelerator,
        color = if (job.accelerator == "CPU") TextSilver.copy(alpha = 0.65f) else accent,
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = job.state.badge,
        color = pipColor,
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Composable
private fun FramelessActionText(
  text: String,
  color: Color,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  Text(
    text = text,
    color = if (enabled) color else color.copy(alpha = 0.35f),
    fontFamily = FontFamily.Monospace,
    fontSize = 9.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.0.sp,
    modifier = Modifier
      .heightIn(min = 44.dp)
      .wrapContentHeight(Alignment.CenterVertically)
      .hudPressable(
        interactionSource = interaction,
        enabled = enabled,
        contentDescription = text,
        onClick = onClick,
      ),
  )
}
