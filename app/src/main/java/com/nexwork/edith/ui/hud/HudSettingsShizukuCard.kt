package com.nexwork.edith.ui.hud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexwork.edith.data.LockscreenTunerState
import com.nexwork.edith.data.MonetStatus
import com.nexwork.edith.data.MonetUiState
import com.nexwork.edith.data.ShizukuControlManager
import com.nexwork.edith.model.ShizukuSettingsSection
import com.nexwork.edith.theme.CrimsonBright
import com.nexwork.edith.theme.LocalLauncherStyle
import com.nexwork.edith.theme.TextSilver

@Composable
internal fun ShizukuDetailCardContent(
  section: ShizukuSettingsSection,
  reveal: () -> Float,
  enabled: Boolean,
  shizukuBinderAlive: Boolean,
  shizukuAuthorized: Boolean,
  monetUiState: MonetUiState,
  lockscreenTuner: LockscreenTunerState,
  accent: Color,
  onRequestOrOpenShizuku: () -> Unit,
  onAutoGrantPermissions: () -> Unit,
  onRefreshShizuku: () -> Unit,
  onApplyMonet: () -> Unit,
  onResetMonet: () -> Unit,
  onOpenLiveWallpaper: () -> Unit,
  onToggleLockClockStyle: () -> Unit,
  onSelectLockFont: (String) -> Unit,
  onToggleLockMinimalNotifs: () -> Unit,
  onToggleQuickWifi: () -> Unit,
  onToggleQuickBluetooth: () -> Unit,
  onToggleQuickDnd: () -> Unit,
) {
  val style = LocalLauncherStyle.current
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    HudHeaderDecryptBlock(
      eyebrow = "02.${section.ordinal + 1} // ${section.tag}",
      title = section.title,
      reveal = { phase(reveal(), 0f, 0.50f) },
      accent = accent,
    )

    when (section) {
      ShizukuSettingsSection.BRIDGE -> {
        val statusTitle = when {
          shizukuAuthorized -> "ONLINE // UID 2000"
          shizukuBinderAlive -> "READY // GRANT PERM"
          else -> "OFFLINE // STOPPED"
        }
        val statusCopy = when {
          shizukuAuthorized -> "Privileged shell, silent OTA & auto-grant active."
          shizukuBinderAlive -> "Shizuku daemon running. Tap to grant E.D.I.T.H access."
          else -> "Shizuku daemon not running. Open Shizuku to start it."
        }
        Text(
          text = "$statusTitle\n$statusCopy",
          color = if (shizukuAuthorized) TextSilver else CrimsonBright,
          fontSize = 10.5.sp,
          lineHeight = 14.sp,
        )
        CompactHudCard(
          title = when {
            shizukuAuthorized -> "AUTO-GRANT PERMS"
            shizukuBinderAlive -> "AUTHORIZE E.D.I.T.H"
            else -> "OPEN SHIZUKU"
          },
          badge = when {
            shizukuAuthorized -> "RUN"
            shizukuBinderAlive -> "GRANT"
            else -> "START"
          },
          focused = true,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 1, 2, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(42.dp),
          onClick = { if (shizukuAuthorized) onAutoGrantPermissions() else onRequestOrOpenShizuku() },
        )
        CompactHudCard(
          title = "RECHECK BRIDGE",
          badge = if (shizukuAuthorized) "OK" else if (shizukuBinderAlive) "BIND" else "PING",
          focused = shizukuAuthorized,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 2, 2, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(42.dp),
          onClick = onRefreshShizuku,
        )
      }

      ShizukuSettingsSection.OS_MONET -> {
        val monetActive = monetUiState.status == MonetStatus.ACTIVE || monetUiState.isEnabledPersisted
        val monetBusy = monetUiState.status == MonetStatus.APPLYING || monetUiState.status == MonetStatus.RESETTING
        Text(
          text = monetUiState.statusMessage,
          color = TextSilver.copy(alpha = 0.85f),
          fontFamily = FontFamily.Monospace,
          fontSize = 9.5.sp,
        )
        CompactHudCard(
          title = when {
            monetUiState.status == MonetStatus.APPLYING -> "APPLYING B&W..."
            monetActive -> "REAPPLY MONOCHROME"
            else -> "APPLY MONOCHROME"
          },
          badge = if (monetActive) "ACTIVE" else "B&W",
          focused = monetActive || shizukuAuthorized,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 1, 2, stagger = 0.14f) },
          enabled = enabled && !monetBusy,
          modifier = Modifier.fillMaxWidth().height(44.dp),
          onClick = onApplyMonet,
        )
        CompactHudCard(
          title = if (monetUiState.status == MonetStatus.RESETTING) "RESETTING..." else "RESET TO DEFAULT",
          badge = "RESET",
          focused = false,
          accent = CrimsonBright,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 2, 2, stagger = 0.14f) },
          enabled = enabled && !monetBusy,
          modifier = Modifier.fillMaxWidth().height(44.dp),
          onClick = onResetMonet,
        )
      }

      ShizukuSettingsSection.LOCK_FONT -> {
        val fonts = ShizukuControlManager.LOCKSCREEN_FONT_PACKAGES
        fonts.forEachIndexed { idx, pkg ->
          val label = LockscreenTunerState(fontPackage = pkg).fontLabel
          val selected = lockscreenTuner.fontPackage == pkg
          CompactHudCard(
            title = label,
            badge = if (selected) "ACTIVE" else "SET",
            focused = selected,
            accent = accent,
            titleSizeSp = 10.4f,
            reveal = { staggeredReveal(reveal(), idx + 1, fonts.size, stagger = 0.12f) },
            enabled = enabled && shizukuAuthorized,
            modifier = Modifier.fillMaxWidth().height(40.dp),
            onClick = { onSelectLockFont(pkg) },
          )
        }
      }

      ShizukuSettingsSection.LOCKSCREEN -> {
        CompactHudCard(
          eyebrow = "LIVE EARTH",
          title = "ORBITAL WALLPAPER",
          badge = "SET",
          focused = true,
          accent = accent,
          titleSizeSp = 10.2f,
          reveal = { staggeredReveal(reveal(), 1, 3, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(48.dp),
          onClick = onOpenLiveWallpaper,
        )
        CompactHudCard(
          title = "LOCK CLOCK",
          badge = if (lockscreenTuner.doubleLineClock) "2-LINE" else "COMPACT",
          focused = !lockscreenTuner.doubleLineClock,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 2, 3, stagger = 0.14f) },
          enabled = enabled && shizukuAuthorized,
          modifier = Modifier.fillMaxWidth().height(42.dp),
          onClick = onToggleLockClockStyle,
        )
        CompactHudCard(
          title = "LOCK NOTIFS",
          badge = if (lockscreenTuner.minimalNotifications) "MINIMAL" else "FULL",
          focused = lockscreenTuner.minimalNotifications,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 3, 3, stagger = 0.14f) },
          enabled = enabled && shizukuAuthorized,
          modifier = Modifier.fillMaxWidth().height(42.dp),
          onClick = onToggleLockMinimalNotifs,
        )
      }

      ShizukuSettingsSection.QUICK_SHELL -> {
        CompactHudCard(
          title = "WI-FI",
          badge = if (shizukuAuthorized) "TOGGLE" else "OPEN",
          focused = shizukuAuthorized,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 1, 3, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(42.dp),
          onClick = onToggleQuickWifi,
        )
        CompactHudCard(
          title = "BLUETOOTH",
          badge = if (shizukuAuthorized) "TOGGLE" else "OPEN",
          focused = shizukuAuthorized,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 2, 3, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(42.dp),
          onClick = onToggleQuickBluetooth,
        )
        CompactHudCard(
          title = "DO NOT DISTURB",
          badge = if (shizukuAuthorized) "TOGGLE" else "OPEN",
          focused = shizukuAuthorized,
          accent = accent,
          titleSizeSp = 10.4f,
          reveal = { staggeredReveal(reveal(), 3, 3, stagger = 0.14f) },
          enabled = enabled,
          modifier = Modifier.fillMaxWidth().height(42.dp),
          onClick = onToggleQuickDnd,
        )
      }
    }
  }
}
