package com.nexwork.edith.ui.hud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nexwork.edith.data.OtaState
import com.nexwork.edith.model.DeviceTelemetry
import com.nexwork.edith.model.HudFontScope
import com.nexwork.edith.model.HudIntensityPreset
import com.nexwork.edith.model.LauncherAccentPreset
import com.nexwork.edith.model.LauncherFontStyle
import com.nexwork.edith.model.LauncherSettingsConfig
import com.nexwork.edith.model.LauncherSettingsSection
import com.nexwork.edith.model.LiveWeather
import com.nexwork.edith.theme.CrimsonBright
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.theme.rememberLauncherTypeface
import com.nexwork.edith.theme.toColor
import kotlin.math.abs

@Composable
internal fun LauncherDetailCardContent(
  section: LauncherSettingsSection,
  reveal: () -> Float,
  enabled: Boolean,
  settings: LauncherSettingsConfig,
  telemetry: DeviceTelemetry,
  liveWeather: LiveWeather?,
  isDefaultLauncher: Boolean,
  hasNotificationAccess: Boolean,
  otaState: OtaState,
  accent: Color,
  onAccentChange: (LauncherAccentPreset) -> Unit,
  onIntensityChange: (HudIntensityPreset) -> Unit,
  onFontChange: (LauncherFontStyle) -> Unit,
  onFontScopeChange: (HudFontScope) -> Unit,
  onFontScaleChange: (Float) -> Unit,
  onUse24HourChange: (Boolean) -> Unit,
  onRefreshRateSelect: (Int?) -> Unit,
  onRefreshWeather: () -> Unit,
  onOpenAlarms: () -> Unit,
  onOpenHomeSettings: () -> Unit,
  onOpenUsageSettings: () -> Unit,
  onOpenNotificationSettings: () -> Unit,
  onCheckOta: () -> Unit,
) {
  val scrollState = rememberScrollState()
  val style = LocalLauncherStyle.current
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(scrollState),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    HudHeaderDecryptBlock(
      eyebrow = "NODE // ${section.tag}",
      title = section.title,
      reveal = { staggeredReveal(reveal(), 0, 5, stagger = 0.14f) },
      accent = accent,
    )

    when (section) {
      LauncherSettingsSection.THEME_COLOR -> {
        val presets = LauncherAccentPreset.entries
        val intensities = HudIntensityPreset.entries
        val totalSteps = presets.size + 3
        presets.forEachIndexed { idx, preset ->
          val presetColor = preset.toColor()
          val selected = settings.accentPreset == preset
          CompactHudCard(
            title = preset.label.uppercase(),
            badge = if (selected) "ACTIVE" else preset.code,
            swatchColor = presetColor,
            pipColor = if (selected) accent else style.orbitalMuted.copy(alpha = style.railAlpha),
            focused = selected,
            accent = presetColor,
            titleSizeSp = 10.0f,
            reveal = { staggeredReveal(reveal(), idx + 1, totalSteps, stagger = 0.12f) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(38.dp),
            onClick = { onAccentChange(preset) },
          )
        }
        Spacer(Modifier.height(1.dp))
        HudMicroLabel(
          text = "GLOW INTENSITY",
          reveal = { staggeredReveal(reveal(), presets.size + 1, totalSteps, stagger = 0.12f) },
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          intensities.forEachIndexed { iIdx, preset ->
            val selected = settings.hudIntensity == preset
            CompactHudCard(
              title = preset.code,
              pipColor = if (selected) accent else style.orbitalMuted.copy(alpha = style.railAlpha),
              focused = selected,
              accent = accent,
              titleSizeSp = 9.5f,
              centerText = true,
              reveal = { staggeredReveal(reveal(), presets.size + 2, totalSteps, stagger = 0.12f) },
              enabled = enabled,
              modifier = Modifier.weight(1f).height(34.dp),
              onClick = { onIntensityChange(preset) },
            )
          }
        }
      }

      LauncherSettingsSection.FONT_SCALE -> {
        val styles = LauncherFontStyle.entries
        val scopes = HudFontScope.entries
        val scaleOptions = listOf(0.90f to "0.9X", 1.00f to "1.0X", 1.12f to "1.12X")
        val totalSteps = styles.size + 4
        styles.forEachIndexed { idx, styleItem ->
          val selected = settings.fontStyle == styleItem
          val specimenTypeface = rememberLauncherTypeface(styleItem, bold = true)
          CompactHudCard(
            title = styleItem.label.uppercase(),
            badge = if (selected) "ACTIVE" else styleItem.code,
            focused = selected,
            accent = accent,
            titleSizeSp = 10.0f,
            titleTypefaceOverride = specimenTypeface,
            reveal = { staggeredReveal(reveal(), idx + 1, totalSteps, stagger = 0.11f) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(36.dp),
            onClick = { onFontChange(styleItem) },
          )
        }
        Spacer(Modifier.height(1.dp))
        HudMicroLabel(
          text = "FONT SCOPE",
          reveal = { staggeredReveal(reveal(), styles.size + 1, totalSteps, stagger = 0.11f) },
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          scopes.forEach { scopeItem ->
            val selected = settings.fontScope == scopeItem
            CompactHudCard(
              title = scopeItem.code,
              focused = selected,
              accent = accent,
              titleSizeSp = 9.5f,
              centerText = true,
              reveal = { staggeredReveal(reveal(), styles.size + 2, totalSteps, stagger = 0.11f) },
              enabled = enabled,
              modifier = Modifier.weight(1f).height(32.dp),
              onClick = { onFontScopeChange(scopeItem) },
            )
          }
        }
        Spacer(Modifier.height(1.dp))
        HudMicroLabel(
          text = "TEXT SCALE",
          reveal = { staggeredReveal(reveal(), styles.size + 3, totalSteps, stagger = 0.11f) },
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          scaleOptions.forEach { (scaleVal, tag) ->
            val selected = abs(settings.fontScale - scaleVal) < 0.03f
            CompactHudCard(
              title = tag,
              focused = selected,
              accent = accent,
              titleSizeSp = 9.5f,
              centerText = true,
              reveal = { staggeredReveal(reveal(), styles.size + 3, totalSteps, stagger = 0.11f) },
              enabled = enabled,
              modifier = Modifier.weight(1f).height(32.dp),
              onClick = { onFontScaleChange(scaleVal) },
            )
          }
        }
      }

      LauncherSettingsSection.CLOCK_DATE -> {
        val totalSteps = 4
        CompactHudCard(
          title = "24H MILITARY",
          badge = if (settings.use24Hour) "ON" else "24H",
          focused = settings.use24Hour,
          accent = accent,
          titleSizeSp = 10.8f,
          reveal = { staggeredReveal(reveal(), 1, totalSteps, stagger = 0.16f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(46.dp),
          onClick = { onUse24HourChange(true) },
        )
        CompactHudCard(
          title = "12H AM / PM",
          badge = if (!settings.use24Hour) "ON" else "12H",
          focused = !settings.use24Hour,
          accent = accent,
          titleSizeSp = 10.8f,
          reveal = { staggeredReveal(reveal(), 2, totalSteps, stagger = 0.16f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(46.dp),
          onClick = { onUse24HourChange(false) },
        )
        CompactHudCard(
          eyebrow = "SYSTEM",
          title = "CLOCK & ALARMS",
          badge = "OPEN",
          focused = false,
          accent = accent,
          titleSizeSp = 10.5f,
          reveal = { staggeredReveal(reveal(), 3, totalSteps, stagger = 0.16f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(48.dp),
          onClick = onOpenAlarms,
        )
      }

      LauncherSettingsSection.DISPLAY_WEATHER -> {
        val hzChoices = listOf<Pair<Int?, String>>(null to "AUTO", 60 to "60HZ", 90 to "90HZ", 120 to "120HZ")
        val totalSteps = 4
        HudMicroLabel(
          text = "MOTO G45 // ${telemetry.refreshRateHz}HZ",
          reveal = { staggeredReveal(reveal(), 1, totalSteps, stagger = 0.14f) },
        )
        for (rowIdx in 0 until 2) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            for (colIdx in 0 until 2) {
              val choiceIdx = rowIdx * 2 + colIdx
              val (hzVal, title) = hzChoices[choiceIdx]
              val selected = hzVal != null && telemetry.refreshRateHz == hzVal
              CompactHudCard(
                title = title,
                focused = selected,
                accent = accent,
                titleSizeSp = 10.2f,
                centerText = true,
                reveal = { staggeredReveal(reveal(), 1 + rowIdx, totalSteps, stagger = 0.14f) },
                enabled = enabled,
                modifier = Modifier.weight(1f).height(34.dp),
                onClick = { onRefreshRateSelect(hzVal) },
              )
            }
          }
        }
        val wxSubtitle = if (liveWeather != null) {
          "${liveWeather.tempCelsius}C · ${liveWeather.label.uppercase()}"
        } else {
          "PENDING TELEMETRY"
        }
        CompactHudCard(
          eyebrow = "WX // ${liveWeather?.city?.uppercase() ?: "LOCAL"}",
          title = wxSubtitle,
          badge = "SYNC",
          focused = liveWeather != null,
          accent = accent,
          titleSizeSp = 10.2f,
          reveal = { staggeredReveal(reveal(), 3, totalSteps, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(50.dp),
          onClick = onRefreshWeather,
        )
      }

      LauncherSettingsSection.PERMS_OTA -> {
        val totalSteps = 5
        CompactHudCard(
          title = "DEFAULT HOME",
          badge = if (isDefaultLauncher) "ACTIVE" else "GRANT",
          focused = isDefaultLauncher,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 1, totalSteps, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(40.dp),
          onClick = onOpenHomeSettings,
        )
        CompactHudCard(
          title = "14D USAGE",
          badge = if (telemetry.hasUsageAccess) "OK" else "GRANT",
          focused = telemetry.hasUsageAccess,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 2, totalSteps, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(40.dp),
          onClick = onOpenUsageSettings,
        )
        CompactHudCard(
          title = "NOTIFICATIONS",
          badge = if (hasNotificationAccess) "OK" else "GRANT",
          focused = hasNotificationAccess,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 3, totalSteps, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(40.dp),
          onClick = onOpenNotificationSettings,
        )
        val (otaLabel, otaBadge, otaHighlight) = when (otaState) {
          OtaState.Idle -> Triple("CHECK & INSTALL", "OTA", true)
          OtaState.Checking -> Triple("SCANNING...", "WAIT", true)
          is OtaState.Available -> Triple("GET v${otaState.release.versionName}", "GET", true)
          is OtaState.Downloading -> Triple("DOWNLOADING...", "${otaState.progress}%", true)
          is OtaState.ReadyToInstall -> Triple("INSTALL v${otaState.release.versionName}", "RUN", true)
          is OtaState.Installing -> Triple("INSTALLING...", "WAIT", true)
          is OtaState.Installed -> Triple("UPDATE APPLIED", "DONE", true)
          OtaState.UpToDate -> Triple("UP TO DATE", "LATEST", false)
          is OtaState.Error -> Triple("RETRY (${otaState.message.take(10).uppercase()})", "ERR", true)
        }
        CompactHudCard(
          eyebrow = "OTA // FIRMWARE",
          title = otaLabel,
          badge = otaBadge,
          focused = otaHighlight,
          accent = if (otaState is OtaState.Error) CrimsonBright else accent,
          titleSizeSp = 10.2f,
          reveal = { staggeredReveal(reveal(), 4, totalSteps, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(50.dp),
          onClick = onCheckOta,
        )
      }
    }
  }
}
