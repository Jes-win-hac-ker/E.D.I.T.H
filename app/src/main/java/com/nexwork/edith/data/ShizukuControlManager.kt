package com.nexwork.edith.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.nexwork.edith.notifications.EdithNotificationListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

data class LockscreenTunerState(
  val doubleLineClock: Boolean = true,
  val minimalNotifications: Boolean = true,
  val fontPackage: String = "com.android.theme.font.Exo2Regular",
) {
  val fontLabel: String
    get() = when (fontPackage) {
      "com.android.theme.font.SpaceGrotesk" -> "SPACE GROTESK"
      "com.android.theme.font.Exo2Regular" -> "EXO 2"
      "com.android.theme.font.WorkSans" -> "WORK SANS"
      "com.android.theme.font.RobotoSlabRegular" -> "ROBOTO SLAB"
      "com.android.theme.font.RookeryRegular" -> "ROOKERY"
      else -> "SYSTEM"
    }
}

/**
 * Result of a Shizuku tactical shell action.
 */
data class ShizukuActionResult(
  val ok: Boolean,
  val message: String,
  val usedShizuku: Boolean,
) {
  /**
   * Formats a compact single-line telemetry summary for HUD feedback.
   */
  fun formatStatusMessage(): String {
    val source = if (usedShizuku) "SHIZUKU" else "LOCAL"
    val state = if (ok) "OK" else "ERR"
    return "[$source // $state] $message"
  }
}

/**
 * Client-side controller for [ShizukuControlService] (`uid 2000` UserService).
 *
 * Safely guards all Shizuku binder calls and binds on demand with a 4-second timeout so
 * missing Shizuku installations, revoked permissions, or binder drops never crash the launcher.
 */
class ShizukuControlManager(private val context: Context) {

  private val serviceMutex = Mutex()

  init {
    ensureBinderDeathHookRegistered()
  }

  /**
   * Returns `true` when the Shizuku binder is reachable and this package already holds
   * Shizuku runtime permission without prompting the user.
   */
  suspend fun isShizukuAuthorized(): Boolean = withContext(Dispatchers.IO) {
    isBinderAlive() && hasPermissionGranted()
  }

  /**
   * Silently grants `GET_USAGE_STATS` and [EdithNotificationListener] access when Shizuku is
   * already alive and authorized. Never triggers a UI permission prompt.
   */
  suspend fun autoGrantPermissionsIfReady(): ShizukuActionResult {
    return executeControlAction(
      actionLabel = "Launcher permissions granted",
      failureLabel = "Failed to grant launcher permissions",
    ) { service ->
      val pkg = context.packageName
      val listener = ComponentName(context, EdithNotificationListener::class.java).flattenToString()
      if (!sanitizeComponentToken(pkg) || !sanitizeComponentToken(listener)) {
        false
      } else {
        service.grantLauncherPermissions(pkg, listener)
      }
    }
  }

  /**
   * Enables or disables Wi-Fi via [ShizukuControlService].
   */
  suspend fun toggleWifi(enabled: Boolean): ShizukuActionResult {
    val target = if (enabled) "enabled" else "disabled"
    return executeControlAction(
      actionLabel = "Wi-Fi $target",
      failureLabel = "Failed to set Wi-Fi $target",
    ) { service ->
      service.setWifiEnabled(enabled)
    }
  }

  /**
   * Enables or disables Bluetooth via [ShizukuControlService].
   */
  suspend fun toggleBluetooth(enabled: Boolean): ShizukuActionResult {
    val target = if (enabled) "enabled" else "disabled"
    return executeControlAction(
      actionLabel = "Bluetooth $target",
      failureLabel = "Failed to set Bluetooth $target",
    ) { service ->
      service.setBluetoothEnabled(enabled)
    }
  }

  /**
   * Enables or disables Do Not Disturb via [ShizukuControlService].
   */
  suspend fun toggleDnd(enabled: Boolean): ShizukuActionResult {
    val target = if (enabled) "enabled" else "disabled"
    return executeControlAction(
      actionLabel = "Do Not Disturb $target",
      failureLabel = "Failed to set Do Not Disturb $target",
    ) { service ->
      service.setDndEnabled(enabled)
    }
  }

  /**
   * Applies a normalized display refresh rate preset (`60`, `90`, or `120` Hz).
   */
  suspend fun setRefreshRate(hz: Int): ShizukuActionResult {
    val preset = parseRefreshRatePreset(hz)
    return executeControlAction(
      actionLabel = "Refresh rate set to ${preset}Hz",
      failureLabel = "Failed to set ${preset}Hz refresh rate",
    ) { service ->
      service.setRefreshRateHz(preset)
    }
  }

  /**
   * Reads a single-line system status summary (`WIFI | Hz | DND`) via [ShizukuControlService],
   * or `null` when Shizuku is unavailable, unauthorized, or binding fails.
   */
  suspend fun readStatusSummary(): String? = withContext(Dispatchers.IO) {
    if (!isBinderAlive() || !hasPermissionGranted()) return@withContext null
    serviceMutex.withLock {
      withBoundControlService { service ->
        runCatching { service.readSystemStatus()?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()
      }
    }
  }

  suspend fun readLockscreenState(): LockscreenTunerState? = withContext(Dispatchers.IO) {
    if (!isBinderAlive() || !hasPermissionGranted()) return@withContext null
    serviceMutex.withLock {
      withBoundControlService { service ->
        runCatching {
          val raw = service.readLockscreenState()?.trim().orEmpty()
          val parts = raw.split('|')
          if (parts.size >= 3) {
            LockscreenTunerState(
              doubleLineClock = parts[0] == "1",
              minimalNotifications = parts[1] == "1",
              fontPackage = parts[2],
            )
          } else {
            null
          }
        }.getOrNull()
      }
    }
  }

  suspend fun setLockscreenDoubleLineClock(enabled: Boolean): ShizukuActionResult {
    val label = if (enabled) "2-line" else "compact"
    return executeControlAction(
      actionLabel = "Lockscreen clock set to $label",
      failureLabel = "Failed to set lockscreen clock",
    ) { service ->
      service.setLockscreenDoubleLineClock(enabled)
    }
  }

  suspend fun setLockscreenMinimalNotifications(minimal: Boolean): ShizukuActionResult {
    val label = if (minimal) "minimal" else "full"
    return executeControlAction(
      actionLabel = "Lockscreen notifications set to $label",
      failureLabel = "Failed to update lockscreen notifications",
    ) { service ->
      service.setLockscreenMinimalNotifications(minimal)
    }
  }

  suspend fun setSystemFontOverlay(fontPackage: String): ShizukuActionResult {
    val display = LockscreenTunerState(fontPackage = fontPackage).fontLabel
    return executeControlAction(
      actionLabel = "Lockscreen font set to $display",
      failureLabel = "Failed to switch lockscreen font",
    ) { service ->
      service.setSystemFontOverlay(fontPackage)
    }
  }

  private suspend fun executeControlAction(
    actionLabel: String,
    failureLabel: String,
    block: (IShizukuControlService) -> Boolean,
  ): ShizukuActionResult = withContext(Dispatchers.IO) {
    if (!isBinderAlive()) {
      return@withContext ShizukuActionResult(
        ok = false,
        message = "Shizuku service unavailable",
        usedShizuku = false,
      )
    }
    if (!hasPermissionGranted()) {
      return@withContext ShizukuActionResult(
        ok = false,
        message = "Shizuku permission not granted",
        usedShizuku = false,
      )
    }

    serviceMutex.withLock {
      val result = withBoundControlService { service ->
        runCatching { block(service) }.getOrDefault(false)
      }
      when (result) {
        null -> ShizukuActionResult(
          ok = false,
          message = "Shizuku control service bind timed out",
          usedShizuku = false,
        )
        true -> ShizukuActionResult(
          ok = true,
          message = actionLabel,
          usedShizuku = true,
        )
        false -> ShizukuActionResult(
          ok = false,
          message = failureLabel,
          usedShizuku = true,
        )
      }
    }
  }

  private suspend fun <T> withBoundControlService(
    block: suspend (IShizukuControlService) -> T,
  ): T? {
    cachedControlService?.let { existing ->
      val alive = runCatching { existing.asBinder().pingBinder() }.getOrDefault(false)
      if (alive) {
        val attempt = runCatching { block(existing) }
        if (attempt.isSuccess) return attempt.getOrNull()
        // If the remote call failed because the cached binder died mid-call, fall through to rebind once.
        if (runCatching { existing.asBinder().pingBinder() }.getOrDefault(false)) {
          return null
        }
      }
      cachedControlService = null
    }

    val serviceDeferred = CompletableDeferred<IShizukuControlService?>()
    val serviceArgs = Shizuku.UserServiceArgs(
      ComponentName(context.packageName, ShizukuControlService::class.java.name),
    )
      .daemon(true)
      .processNameSuffix("shizuku_control")
      .debuggable(false)
      .version(3)

    val connection = object : ServiceConnection {
      override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
        val svc = IShizukuControlService.Stub.asInterface(binder)
        if (svc != null && binder != null && binder.pingBinder()) {
          cachedControlService = svc
          if (!serviceDeferred.isCompleted) serviceDeferred.complete(svc)
        } else {
          if (!serviceDeferred.isCompleted) serviceDeferred.complete(null)
        }
      }

      override fun onServiceDisconnected(name: ComponentName?) {
        cachedControlService = null
        if (!serviceDeferred.isCompleted) serviceDeferred.complete(null)
      }
    }

    return try {
      Shizuku.bindUserService(serviceArgs, connection)
      val service = withTimeoutOrNull(BIND_TIMEOUT_MS) { serviceDeferred.await() } ?: return null
      block(service)
    } catch (_: Throwable) {
      null
    }
  }

  private fun isBinderAlive(): Boolean {
    return runCatching { Shizuku.pingBinder() }.getOrDefault(false)
  }

  private fun hasPermissionGranted(): Boolean {
    return runCatching {
      Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)
  }

  companion object {
    private const val BIND_TIMEOUT_MS = 4_000L
    private const val MAX_TOKEN_LENGTH = 256
    private const val SHIZUKU_HANDS_REQUEST_CODE = 4208
    private val SAFE_TOKEN_REGEX = Regex("^[a-zA-Z0-9][a-zA-Z0-9._/$]*$")

    val LOCKSCREEN_FONT_PACKAGES: List<String> = listOf(
      "com.android.theme.font.SpaceGrotesk",
      "com.android.theme.font.Exo2Regular",
      "com.android.theme.font.WorkSans",
      "com.android.theme.font.RobotoSlabRegular",
      "com.android.theme.font.RookeryRegular",
    )

    @Volatile
    private var cachedControlService: IShizukuControlService? = null

    @Volatile
    private var binderDeathHookRegistered: Boolean = false

    private fun ensureBinderDeathHookRegistered() {
      if (binderDeathHookRegistered) return
      synchronized(this) {
        if (binderDeathHookRegistered) return
        binderDeathHookRegistered = true
        runCatching {
          Shizuku.addBinderDeadListener {
            cachedControlService = null
          }
        }
      }
    }

    fun invalidateCachedBinder() {
      cachedControlService = null
    }

    fun isShizukuBinderAlive(): Boolean =
      runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun isShizukuPermissionGranted(): Boolean =
      runCatching {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
      }.getOrDefault(false)

    fun requestOrOpenShizuku(context: Context) {
      runCatching {
        if (Shizuku.pingBinder()) {
          if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            Shizuku.requestPermission(SHIZUKU_HANDS_REQUEST_CODE)
            return
          }
        }
        val launch = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (launch != null) {
          launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          context.startActivity(launch)
        }
      }
    }

    /**
     * Validates that [value] is a safe Android package or flattened component token containing
     * only `[a-zA-Z0-9._/$]` without path traversal or shell metacharacters.
     */
    fun sanitizeComponentToken(value: String): Boolean {
      if (value.isEmpty() || value.length > MAX_TOKEN_LENGTH) return false
      if (value.contains("..")) return false
      return SAFE_TOKEN_REGEX.matches(value)
    }

    /**
     * Normalizes an arbitrary refresh-rate input to one of the supported presets (`60`, `90`, `120`).
     * Defaults to `120` when [raw] is `null`.
     */
    fun parseRefreshRatePreset(raw: Int?): Int {
      if (raw == null) return 120
      return when {
        raw < 75 -> 60
        raw < 105 -> 90
        else -> 120
      }
    }
  }
}
