package com.nexwork.edith.data

import android.content.Context
import androidx.annotation.Keep
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Shizuku UserService running in the privileged `shell` (`uid 2000`) process.
 *
 * Executes only fixed, allowlisted system commands via [ProcessBuilder] without invoking a shell,
 * providing permission auto-granting, connectivity/DND toggles, refresh-rate presets, a compact
 * system status summary, and Shizuku (`uid 2000`) Jarvis UI Hands (`uiautomator dump` +
 * `input tap/swipe/text/keyevent`) for E.D.I.T.H without root.
 */
@Keep
class ShizukuControlService : IShizukuControlService.Stub {

  @Keep
  constructor() : super() {
    pinShizukuEnvironmentAsync()
  }

  @Keep
  constructor(@Suppress("UNUSED_PARAMETER") context: Context) : super() {
    pinShizukuEnvironmentAsync()
  }

  private fun pinShizukuEnvironmentAsync() {
    Thread {
      runCatching {
        runCommand("settings", "put", "global", "settings_enable_monitor_phantom_procs", "false")
        runCommand("device_config", "set_sync_disabled_for_tests", "persistent")
        runCommand("device_config", "put", "activity_manager", "max_phantom_processes", "2147483647")
        runCommand("dumpsys", "deviceidle", "whitelist", "+moe.shizuku.privileged.api")
        runCommand("dumpsys", "deviceidle", "whitelist", "+com.nexwork.edith")
        runCommand("cmd", "appops", "set", "moe.shizuku.privileged.api", "RUN_IN_BACKGROUND", "allow")
        runCommand("cmd", "appops", "set", "moe.shizuku.privileged.api", "RUN_ANY_IN_BACKGROUND", "allow")
        runCommand("cmd", "activity", "set-standby-bucket", "moe.shizuku.privileged.api", "active")
      }
    }.apply {
      isDaemon = true
      name = "shizuku-env-pinner"
    }.start()
  }

  override fun destroy() {
    exitProcess(0)
  }

  override fun grantLauncherPermissions(packageName: String, listenerComponent: String): Boolean {
    if (!ShizukuControlManager.sanitizeComponentToken(packageName) ||
      !ShizukuControlManager.sanitizeComponentToken(listenerComponent)
    ) {
      return false
    }
    val appOpsOk = runCommand("appops", "set", packageName, "GET_USAGE_STATS", "allow").exitCode == 0
    val listenerOk = runCommand("cmd", "notification", "allow_listener", listenerComponent).exitCode == 0
    return appOpsOk || listenerOk
  }

  override fun setWifiEnabled(enabled: Boolean): Boolean {
    val primary = runCommand("cmd", "wifi", "set-wifi-enabled", if (enabled) "enabled" else "disabled")
    if (primary.exitCode == 0) return true
    return runCommand("svc", "wifi", if (enabled) "enable" else "disable").exitCode == 0
  }

  override fun setBluetoothEnabled(enabled: Boolean): Boolean {
    val primary = runCommand("cmd", "bluetooth_manager", if (enabled) "enable" else "disable")
    if (primary.exitCode == 0) return true
    return runCommand("svc", "bluetooth", if (enabled) "enable" else "disable").exitCode == 0
  }

  override fun setDndEnabled(enabled: Boolean): Boolean {
    return runCommand("cmd", "notification", "set_dnd", if (enabled) "priority" else "off").exitCode == 0
  }

  override fun setRefreshRateHz(hz: Int): Boolean {
    val targetHz = ShizukuControlManager.parseRefreshRatePreset(hz)
    val minHz = if (targetHz >= 90) "60.0" else "$targetHz.0"
    val peakOk = runCommand(
      "cmd",
      "settings",
      "put",
      "system",
      "peak_refresh_rate",
      "$targetHz.0",
    ).exitCode == 0
    val minOk = runCommand(
      "cmd",
      "settings",
      "put",
      "system",
      "min_refresh_rate",
      minHz,
    ).exitCode == 0
    return peakOk && minOk
  }

  override fun readSystemStatus(): String {
    return runCatching {
      val wifiOut = runCommand("cmd", "wifi", "status").stdout
      val wifiLabel = when {
        wifiOut.contains("Wi-Fi is enabled", ignoreCase = true) -> "WIFI:ON"
        wifiOut.contains("Wi-Fi is disabled", ignoreCase = true) -> "WIFI:OFF"
        else -> "WIFI:?"
      }

      val hzOut = runCommand("cmd", "settings", "get", "system", "peak_refresh_rate").stdout
      val hzLabel = hzOut.toDoubleOrNull()?.toInt()?.let { "${it}Hz" } ?: "--Hz"

      val zenOut = runCommand("cmd", "settings", "get", "global", "zen_mode").stdout
      val dndLabel = when (zenOut.toIntOrNull()) {
        null -> "DND:?"
        0 -> "DND:OFF"
        else -> "DND:ON"
      }

      "$wifiLabel | $hzLabel | $dndLabel"
    }.getOrDefault("WIFI:? | --Hz | DND:?")
  }

  override fun setLockscreenDoubleLineClock(enabled: Boolean): Boolean {
    return runCommand(
      "cmd",
      "settings",
      "put",
      "secure",
      "lockscreen_use_double_line_clock",
      if (enabled) "1" else "0",
    ).exitCode == 0
  }

  override fun setLockscreenMinimalNotifications(minimal: Boolean): Boolean {
    val silentOk = runCommand(
      "cmd",
      "settings",
      "put",
      "secure",
      "lock_screen_show_silent_notifications",
      if (minimal) "0" else "1",
    ).exitCode == 0
    val privateOk = runCommand(
      "cmd",
      "settings",
      "put",
      "secure",
      "lock_screen_allow_private_notifications",
      if (minimal) "0" else "1",
    ).exitCode == 0
    return silentOk && privateOk
  }

  override fun setSystemFontOverlay(fontPackage: String): Boolean {
    if (fontPackage !in ALLOWED_FONT_PACKAGES) return false
    val existing = runCommand(
      "cmd",
      "settings",
      "get",
      "secure",
      "theme_customization_overlay_packages",
    ).stdout
    val updated = buildThemeJsonWithFont(existing, fontPackage, System.currentTimeMillis())
    val writeOk = runCommand(
      "cmd",
      "settings",
      "put",
      "secure",
      "theme_customization_overlay_packages",
      updated,
    ).exitCode == 0
    // Also activate the font overlay directly so SystemUI lockscreen updates promptly
    for (pkg in ALLOWED_FONT_PACKAGES) {
      if (pkg != fontPackage) {
        runCommand("cmd", "overlay", "disable", "--user", "0", pkg)
      }
    }
    val enableOk = runCommand("cmd", "overlay", "enable", "--user", "0", fontPackage).exitCode == 0
    return writeOk || enableOk
  }

  override fun readLockscreenState(): String {
    return runCatching {
      val doubleLine = runCommand(
        "cmd",
        "settings",
        "get",
        "secure",
        "lockscreen_use_double_line_clock",
      ).stdout.trim() != "0"
      val silent = runCommand(
        "cmd",
        "settings",
        "get",
        "secure",
        "lock_screen_show_silent_notifications",
      ).stdout.trim()
      val priv = runCommand(
        "cmd",
        "settings",
        "get",
        "secure",
        "lock_screen_allow_private_notifications",
      ).stdout.trim()
      val minimal = silent == "0" && priv == "0"
      val themeJson = runCommand(
        "cmd",
        "settings",
        "get",
        "secure",
        "theme_customization_overlay_packages",
      ).stdout
      val fontMatch = Regex(""""android\.theme\.customization\.font"\s*:\s*"([^"]+)"""").find(themeJson)
      val fontPkg = fontMatch?.groupValues?.getOrNull(1) ?: "com.android.theme.font.Exo2Regular"
      "${if (doubleLine) "1" else "0"}|${if (minimal) "1" else "0"}|$fontPkg"
    }.getOrDefault("1|1|com.android.theme.font.Exo2Regular")
  }

  private fun buildThemeJsonWithFont(existingJson: String, fontPackage: String, timestampMs: Long): String {
    val entries = linkedMapOf<String, String>()
    val pairRegex = Regex(""""([^"]+)"\s*:\s*("([^"\\]|\\.)*"|\d+|true|false)""")
    if (existingJson.isNotBlank() && existingJson != "null") {
      for (match in pairRegex.findAll(existingJson)) {
        entries[match.groupValues[1]] = match.groupValues[2]
      }
    }
    entries["android.theme.customization.font"] = "\"$fontPackage\""
    entries["_applied_timestamp"] = timestampMs.toString()
    return entries.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
      "\"$k\":$v"
    }
  }

  private data class CommandResult(val exitCode: Int, val stdout: String)

  private fun runCommand(vararg argv: String, timeoutMs: Long = COMMAND_TIMEOUT_MS): CommandResult {
    return runCatching {
      val proc = ProcessBuilder(*argv)
        .redirectErrorStream(true)
        .start()
      try {
        val finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
          proc.destroyForcibly()
          return CommandResult(exitCode = -1, stdout = "")
        }
        val out = proc.inputStream.bufferedReader().use { it.readText().trim() }
        CommandResult(exitCode = proc.exitValue(), stdout = out)
      } finally {
        runCatching { proc.inputStream.close() }
        runCatching { proc.outputStream.close() }
        runCatching { proc.errorStream.close() }
      }
    }.getOrDefault(CommandResult(exitCode = -1, stdout = ""))
  }

  companion object {
    private const val COMMAND_TIMEOUT_MS = 4_000L
    private val ALLOWED_FONT_PACKAGES = setOf(
      "com.android.theme.font.SpaceGrotesk",
      "com.android.theme.font.Exo2Regular",
      "com.android.theme.font.WorkSans",
      "com.android.theme.font.RobotoSlabRegular",
      "com.android.theme.font.RookeryRegular",
    )
  }
}
