package com.nexwork.edith.ui.hud

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexwork.edith.data.AcceleratorQuota
import com.nexwork.edith.data.KaggleClient
import com.nexwork.edith.data.KaggleDashboardSnapshot
import com.nexwork.edith.data.KaggleJobItem
import com.nexwork.edith.data.KaggleJobState
import com.nexwork.edith.data.KaggleVault
import com.nexwork.edith.theme.Crimson
import com.nexwork.edith.theme.CrimsonBright
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.theme.TextPureWhite
import com.nexwork.edith.theme.TextSilver
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Stark-HUD 2-column landscape Kaggle telemetry console:
 * - Left bay: GPU/TPU quota gauges (or live active accelerator counts) + encrypted KaggleVault import.
 * - Right bay: Running/queued/recent Kaggle notebooks with 30s auto-refresh and tap-to-open.
 */
@Composable
fun KaggleLandscapeHud(
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(240)),
    exit = fadeOut(tween(180)),
    modifier = modifier,
  ) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val style = LocalLauncherStyle.current
    val accent = style.accent

    val vault = remember(context) { KaggleVault(context) }
    val client = remember { KaggleClient() }
    var snapshot by remember { mutableStateOf(KaggleDashboardSnapshot()) }
    var isSyncing by remember { mutableStateOf(false) }
    var showKeyInput by remember { mutableStateOf(false) }
    var jsonInput by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }

    suspend fun refreshNow() {
      val creds = vault.getCredentials()
      if (creds == null) {
        snapshot = KaggleDashboardSnapshot(configured = false)
        return
      }
      isSyncing = true
      val next = client.fetchDashboard(creds)
      snapshot = next
      isSyncing = false
    }

    LaunchedEffect(visible) {
      if (!visible) return@LaunchedEffect
      while (isActive) {
        refreshNow()
        delay(30_000L)
      }
    }

    val pulseTransition = rememberInfiniteTransition(label = "kaggleRunPulse")
    val runPulse by pulseTransition.animateFloat(
      initialValue = 0.40f,
      targetValue = 1.0f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 800),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "kaggleRunAlpha",
    )

    Row(
      modifier = Modifier
        .fillMaxSize()
        .statusBarsPadding()
        .padding(horizontal = 22.dp, vertical = 14.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Left Bay: Accelerator Quota & Credentials
      Column(
        modifier = Modifier
          .weight(0.92f)
          .fillMaxHeight()
          .starkHudPlate(
            accent = accent,
            focused = snapshot.configured,
            showBrackets = true,
            bracketScale = 0.60f,
            plateAlpha = 0.90f,
            style = style,
          )
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "KAGGLE.QUOTA // ACCELERATORS",
              color = accent,
              fontFamily = style.telemetryFontFamily,
              fontSize = (9f * style.fontScale).sp,
              fontWeight = FontWeight.SemiBold,
              letterSpacing = 1.1.sp,
            )
            Text(
              text = if (snapshot.configured) "@${snapshot.username.uppercase()}" else "CREDENTIALS REQUIRED",
              color = TextPureWhite,
              fontFamily = style.fontFamily,
              fontSize = (11f * style.fontScale).sp,
              fontWeight = FontWeight.Bold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (snapshot.configured) {
              KaggleChip(
                text = if (isSyncing) "..." else "SYNC",
                tint = accent,
                enabled = !isSyncing,
                onClick = { scope.launch { refreshNow() } },
              )
            }
            KaggleChip(
              text = if (showKeyInput) "HIDE" else "KEY",
              tint = TextSilver,
              enabled = true,
              onClick = {
                showKeyInput = !showKeyInput
                keyError = null
              },
            )
          }
        }

        if (!snapshot.configured || showKeyInput) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .background(style.voidTop.copy(alpha = 0.94f))
              .border(0.8.dp, accent.copy(alpha = style.idleBorderAlpha))
              .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "PASTE KAGGLE.JSON (STORED IN KEYSTORE)",
              color = TextSilver,
              fontFamily = FontFamily.Monospace,
              fontSize = 8.5.sp,
              fontWeight = FontWeight.SemiBold,
            )
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.6f))
                .border(0.8.dp, accent.copy(alpha = 0.45f))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
              if (jsonInput.isEmpty()) {
                Text(
                  text = """{"username":"...","key":"..."}""",
                  color = TextSilver.copy(alpha = 0.45f),
                  fontFamily = FontFamily.Monospace,
                  fontSize = 9.5.sp,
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
                  fontSize = 9.5.sp,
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
                      keyError = "Invalid kaggle.json"
                    }
                  }
                ),
                modifier = Modifier.fillMaxWidth(),
              )
            }
            if (keyError != null) {
              Text(
                text = keyError!!,
                color = CrimsonBright,
                fontFamily = FontFamily.Monospace,
                fontSize = 8.5.sp,
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              KaggleChip(
                text = "SAVE",
                tint = accent,
                enabled = jsonInput.isNotBlank(),
                onClick = {
                  if (vault.saveFromJson(jsonInput)) {
                    jsonInput = ""
                    showKeyInput = false
                    keyError = null
                    scope.launch { refreshNow() }
                  } else {
                    keyError = "Invalid kaggle.json"
                  }
                },
              )
              if (snapshot.configured) {
                KaggleChip(
                  text = "CLEAR",
                  tint = CrimsonBright,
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

        if (snapshot.configured) {
          val gpuRunning = snapshot.jobs.count { it.accelerator == "GPU" && it.state == KaggleJobState.RUNNING }
          val gpuQueued = snapshot.jobs.count { it.accelerator == "GPU" && it.state == KaggleJobState.QUEUED }
          val tpuRunning = snapshot.jobs.count { it.accelerator == "TPU" && it.state == KaggleJobState.RUNNING }
          val tpuQueued = snapshot.jobs.count { it.accelerator == "TPU" && it.state == KaggleJobState.QUEUED }

          QuotaBlock(
            title = "GPU QUOTA",
            quota = snapshot.gpuQuota,
            activeCount = gpuRunning,
            queuedCount = gpuQueued,
            accent = accent,
          )
          QuotaBlock(
            title = "TPU QUOTA",
            quota = snapshot.tpuQuota,
            activeCount = tpuRunning,
            queuedCount = tpuQueued,
            accent = accent,
          )

          if (!snapshot.quotaUnavailableNote.isNullOrBlank()) {
            Text(
              text = snapshot.quotaUnavailableNote!!,
              color = TextSilver.copy(alpha = 0.65f),
              fontFamily = FontFamily.Monospace,
              fontSize = 8.sp,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (!snapshot.error.isNullOrBlank()) {
            Text(
              text = "FAULT: ${snapshot.error}",
              color = CrimsonBright,
              fontFamily = FontFamily.Monospace,
              fontSize = 8.5.sp,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      // Right Bay: Pending / Working Processes
      Column(
        modifier = Modifier
          .weight(1.15f)
          .fillMaxHeight()
          .starkHudPlate(
            accent = accent,
            focused = snapshot.jobs.any { it.state == KaggleJobState.RUNNING || it.state == KaggleJobState.QUEUED },
            showBrackets = true,
            bracketScale = 0.60f,
            plateAlpha = 0.90f,
            style = style,
          )
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        val activeJobs = snapshot.jobs.count { it.state == KaggleJobState.RUNNING || it.state == KaggleJobState.QUEUED }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "KAGGLE.JOBS // WORKING & PENDING",
            color = accent,
            fontFamily = style.telemetryFontFamily,
            fontSize = (9f * style.fontScale).sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.1.sp,
          )
          Text(
            text = "$activeJobs ACTIVE",
            color = if (activeJobs > 0) accent else TextSilver.copy(alpha = 0.7f),
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
          )
        }

        if (!snapshot.configured) {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
              text = "IMPORT KAGGLE.JSON ON LEFT TO STREAM KERNELS",
              color = TextSilver.copy(alpha = 0.65f),
              fontFamily = FontFamily.Monospace,
              fontSize = 9.5.sp,
            )
          }
        } else if (snapshot.jobs.isEmpty()) {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
              text = if (isSyncing) "QUERYING KAGGLE..." else "IDLE // NO RECENT NOTEBOOKS",
              color = TextSilver.copy(alpha = 0.7f),
              fontFamily = FontFamily.Monospace,
              fontSize = 9.5.sp,
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            items(snapshot.jobs, key = { it.ref }) { job ->
              KaggleJobRow(
                job = job,
                accent = accent,
                warnAccent = style.semanticWarn,
                runPulse = runPulse,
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
}

@Composable
private fun QuotaBlock(
  title: String,
  quota: AcceleratorQuota?,
  activeCount: Int,
  queuedCount: Int,
  accent: Color,
) {
  val style = LocalLauncherStyle.current
  val isLow = quota != null && quota.remainingHours < 3.0
  val barColor = if (isLow) CrimsonBright else accent

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .background(style.voidTop.copy(alpha = 0.85f))
      .border(0.8.dp, (if (isLow) Crimson else accent).copy(alpha = 0.45f))
      .padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = title,
        color = TextPureWhite,
        fontFamily = FontFamily.Monospace,
        fontSize = 9.5.sp,
        fontWeight = FontWeight.Bold,
      )
      val metric = if (quota != null) {
        String.format(Locale.US, "%.1FH / %.0FH", quota.usedHours, quota.limitHours)
      } else {
        "$activeCount RUN · $queuedCount QUEUE"
      }
      Text(
        text = metric,
        color = if (isLow) CrimsonBright else accent,
        fontFamily = FontFamily.Monospace,
        fontSize = 9.sp,
        fontWeight = FontWeight.Bold,
      )
    }

    // 0dp 10-segment bar
    val filledSegments = if (quota != null) {
      (quota.usedFraction * 10f).toInt().coerceIn(0, 10)
    } else {
      (activeCount * 3 + queuedCount).coerceIn(0, 10)
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      for (i in 0 until 10) {
        Box(
          modifier = Modifier
            .weight(1f)
            .height(5.dp)
            .background(
              if (i < filledSegments) barColor else TextSilver.copy(alpha = 0.16f)
            ),
        )
      }
    }
  }
}

@Composable
private fun KaggleJobRow(
  job: KaggleJobItem,
  accent: Color,
  warnAccent: Color,
  runPulse: Float,
  onClick: () -> Unit,
) {
  val style = LocalLauncherStyle.current
  val pipColor = when (job.state) {
    KaggleJobState.RUNNING -> accent
    KaggleJobState.QUEUED -> warnAccent
    KaggleJobState.ERROR -> CrimsonBright
    KaggleJobState.COMPLETE, KaggleJobState.UNKNOWN -> TextSilver.copy(alpha = 0.55f)
  }
  val pipAlpha = if (job.state == KaggleJobState.RUNNING) runPulse else 1f

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .background(style.voidTop.copy(alpha = 0.82f))
      .border(0.8.dp, pipColor.copy(alpha = if (job.state == KaggleJobState.COMPLETE) 0.25f else 0.65f))
      .clickable(onClick = onClick)
      .padding(horizontal = 8.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      modifier = Modifier
        .size(6.dp)
        .alpha(pipAlpha)
        .background(pipColor),
    )
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = job.title,
        color = TextPureWhite,
        fontFamily = style.fontFamily,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      val sub = if (job.failureMessage.isNotBlank()) job.failureMessage else job.lastRunTime.ifBlank { job.ref }
      Text(
        text = sub,
        color = if (job.state == KaggleJobState.ERROR) CrimsonBright else TextSilver.copy(alpha = 0.72f),
        fontFamily = FontFamily.Monospace,
        fontSize = 8.5.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.width(4.dp))
    Text(
      text = "[${job.accelerator}]",
      color = if (job.accelerator == "CPU") TextSilver else accent,
      fontFamily = FontFamily.Monospace,
      fontSize = 8.5.sp,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = job.state.badge,
      color = pipColor,
      fontFamily = FontFamily.Monospace,
      fontSize = 8.5.sp,
      fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
private fun KaggleChip(
  text: String,
  tint: Color,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  val style = LocalLauncherStyle.current
  Box(
    modifier = Modifier
      .background(style.voidBottom.copy(alpha = 0.90f))
      .border(0.8.dp, tint.copy(alpha = if (enabled) 0.72f else 0.22f))
      .clickable(enabled = enabled, onClick = onClick)
      .padding(horizontal = 7.dp, vertical = 4.dp),
  ) {
    Text(
      text = text,
      color = if (enabled) tint else tint.copy(alpha = 0.4f),
      fontFamily = FontFamily.Monospace,
      fontSize = 8.5.sp,
      fontWeight = FontWeight.Bold,
    )
  }
}
