package com.nexwork.edith.dock

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.service.dreams.DreamService
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.nexwork.edith.data.LauncherRepository
import com.nexwork.edith.notifications.EdithNotificationListener
import com.nexwork.edith.theme.EDITHTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Native Android DreamService (charging-dock screensaver) for E.D.I.T.H.
 *
 * Completely isolated from `EdithEarthWallpaperService` (runs only while charging and dreaming).
 * Automates:
 * 1) Posture-aware brightness via gravity sensor (flat = auto-dim, upright stand = normal).
 * 2) Double-tap touch guard (swallows single touches; double-tap arms controls for 15s).
 */
class EdithDockDreamService : DreamService(), SensorEventListener {
  private var lifecycleOwner: DreamComposeLifecycleOwner? = null
  private var dreamScope: CoroutineScope? = null
  private var bridgeClient: DockBridgeClient? = null
  private var sensorManager: SensorManager? = null
  private var postureSensor: Sensor? = null
  private var batteryReceiverRegistered = false
  private var dockOrientation: DockScreenOrientation = DockScreenOrientation.LANDSCAPE

  private val touchGuard = DockTouchGuard(unlockDurationMs = 15_000L)
  private var uiState by mutableStateOf(DockUiState())

  private val batteryReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      if (intent == null) return
      val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
      val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
      val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
      val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
      val pct = if (level >= 0) (level * 100) / scale else uiState.phoneBatteryPercent
      val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
      uiState = uiState.copy(
        phoneBatteryPercent = pct,
        phoneCharging = charging,
        phoneTempC = tempTenths / 10f,
      )
    }
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    isInteractive = true
    isFullscreen = true
    isScreenBright = true

    val w = window
    if (w != null) {
      applyDockOrientation(dockOrientation)
      WindowCompat.setDecorFitsSystemWindows(w, false)
      WindowInsetsControllerCompat(w, w.decorView).apply {
        hide(WindowInsetsCompat.Type.systemBars())
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      }
    }

    val owner = DreamComposeLifecycleOwner().also {
      it.onCreate()
      it.onStart()
      it.onResume()
      lifecycleOwner = it
    }

    val repo = LauncherRepository(applicationContext)
    val launcherSettings = repo.getLauncherSettings()
    val client = DockBridgeClient(applicationContext).also { bridgeClient = it }

    val composeView = ComposeView(this).apply {
      setViewTreeLifecycleOwner(owner)
      setViewTreeViewModelStoreOwner(owner)
      setViewTreeSavedStateRegistryOwner(owner)
      setContent {
        val activeCounts by EdithNotificationListener.activeCounts.collectAsState()
        val totalUnread = activeCounts.values.sum()
        EDITHTheme(launcherSettings = launcherSettings) {
          EdithDockScreen(
            state = uiState.copy(unreadNotifications = totalUnread),
            onDoubleTapUnlock = {
              touchGuard.onDoubleTap(SystemClock.elapsedRealtime())
              syncTouchAndBrightness()
            },
            onAction = { action ->
              touchGuard.onUserInteraction(SystemClock.elapsedRealtime())
              syncTouchAndBrightness()
              dreamScope?.launch {
                val ok = client.sendAction(action)
                flashFeedback(if (ok) "CMD OK: ${action.uppercase()}" else "CMD FAILED")
              }
            },
            onSeek = { secs ->
              touchGuard.onUserInteraction(SystemClock.elapsedRealtime())
              syncTouchAndBrightness()
              dreamScope?.launch {
                val ok = client.sendAction("media_seek", positionSecs = secs)
                if (!ok) flashFeedback("SEEK FAILED")
              }
            },
            onSetVolume = { pct ->
              touchGuard.onUserInteraction(SystemClock.elapsedRealtime())
              syncTouchAndBrightness()
              uiState.workstation?.let { ws ->
                uiState = uiState.copy(workstation = ws.copy(volumePercent = pct))
              }
              dreamScope?.launch {
                val ok = client.sendAction("vol_set", volumePercent = pct)
                if (!ok) flashFeedback("VOL SET FAILED")
              }
            },
            onClipPush = {
              touchGuard.onUserInteraction(SystemClock.elapsedRealtime())
              syncTouchAndBrightness()
              val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
              val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(this@EdithDockDreamService)?.toString()
              if (clipText.isNullOrBlank()) {
                flashFeedback("CLIPBOARD EMPTY")
              } else {
                dreamScope?.launch {
                  val ok = client.sendAction("clipboard_push", text = clipText)
                  flashFeedback(if (ok) "CLIPBOARD SENT TO PC" else "CLIPBOARD SEND FAILED")
                }
              }
            },
          )
        }
      }
    }

    w?.decorView?.let { decor ->
      decor.setViewTreeLifecycleOwner(owner)
      decor.setViewTreeViewModelStoreOwner(owner)
      decor.setViewTreeSavedStateRegistryOwner(owner)
    }
    setContentView(composeView)
  }

  override fun onDreamingStarted() {
    super.onDreamingStarted()
    applyDockOrientation(dockOrientation)
    touchGuard.lock()
    registerBatteryReceiver()
    startPostureSensor()

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    dreamScope = scope

    // Poll KDE Connect companion bridge every 2s (only while dreaming).
    scope.launch {
      while (true) {
        val status = bridgeClient?.fetchStatus()
        uiState = uiState.copy(workstation = status)
        delay(2_000L)
      }
    }

    // Poll multi-agent token/cost analytics (fast retry until loaded, then every 30s).
    scope.launch {
      while (true) {
        val stats = bridgeClient?.fetchAnalytics()
        if (stats != null) {
          uiState = uiState.copy(analytics = stats)
          delay(30_000L)
        } else {
          delay(2_500L)
        }
      }
    }

    // Check touch guard auto-relock every 1s.
    scope.launch {
      while (true) {
        syncTouchAndBrightness()
        delay(1_000L)
      }
    }
  }

  override fun onDreamingStopped() {
    stopPostureSensor()
    unregisterBatteryReceiver()
    dreamScope?.cancel()
    dreamScope = null
    super.onDreamingStopped()
  }

  override fun onWindowAttributesChanged(attrs: WindowManager.LayoutParams?) {
    super.onWindowAttributesChanged(attrs)
    val lp = attrs ?: return
    val w = window ?: return
    // DreamService.onWindowAttributesChanged is a no-op; push attribute updates
    // (screenOrientation, cutout mode, brightness) directly to WindowManager.
    if (w.decorView.isAttachedToWindow) {
      runCatching { w.windowManager.updateViewLayout(w.decorView, lp) }
    }
  }

  override fun onDetachedFromWindow() {
    stopPostureSensor()
    unregisterBatteryReceiver()
    dreamScope?.cancel()
    dreamScope = null
    lifecycleOwner?.onDestroy()
    lifecycleOwner = null
    super.onDetachedFromWindow()
  }

  override fun onSensorChanged(event: SensorEvent) {
    if (event.values.size < 3) return
    val gx = event.values[0]
    val gy = event.values[1]
    val gz = event.values[2]
    val nextPosture = DockPostureDetector.classify(
      gx = gx,
      gy = gy,
      gz = gz,
      previous = uiState.posture,
    )
    val nextOrientation = DockPostureDetector.classifyOrientation(
      gx = gx,
      gy = gy,
      gz = gz,
      previous = dockOrientation,
    )
    if (nextPosture != uiState.posture) {
      uiState = uiState.copy(posture = nextPosture)
      syncTouchAndBrightness()
    }
    if (nextOrientation != dockOrientation) {
      applyDockOrientation(nextOrientation)
    }
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

  private fun applyDockOrientation(orientation: DockScreenOrientation) {
    dockOrientation = orientation
    val activityOrientation = when (orientation) {
      DockScreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
      DockScreenOrientation.REVERSE_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
      DockScreenOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
      DockScreenOrientation.REVERSE_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
    }

    val w = window ?: return

    // Walk the ContextWrapper chain to reach DreamActivity / Somnambulator (or any hosting Activity).
    // Explicit fixed orientations bypass Android's system auto-rotate lock
    // (unlike SENSOR_LANDSCAPE, which can be ignored when accelerometer_rotation=0).
    var ctx: Context? = w.context
    while (ctx != null) {
      if (ctx is Activity) {
        ctx.requestedOrientation = activityOrientation
        break
      }
      ctx = (ctx as? ContextWrapper)?.baseContext
    }

    val lp = w.attributes
    var attrsChanged = false
    if (lp.screenOrientation != activityOrientation) {
      lp.screenOrientation = activityOrientation
      attrsChanged = true
    }
    val cutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    } else {
      WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    if (lp.layoutInDisplayCutoutMode != cutoutMode) {
      lp.layoutInDisplayCutoutMode = cutoutMode
      attrsChanged = true
    }
    if (attrsChanged) {
      w.attributes = lp
    }
  }

  private fun syncTouchAndBrightness() {
    val unlocked = touchGuard.isUnlocked(SystemClock.elapsedRealtime())
    if (uiState.touchUnlocked != unlocked) {
      uiState = uiState.copy(touchUnlocked = unlocked)
    }
    val target = DockPostureDetector.targetBrightness(
      posture = uiState.posture,
      manualDimOverride = uiState.manualDimOverride,
      touchUnlocked = unlocked,
    )
    val w = window ?: return
    val attrs = w.attributes
    if (attrs.screenBrightness != target) {
      attrs.screenBrightness = target
      w.attributes = attrs
    }
  }

  private fun flashFeedback(msg: String) {
    uiState = uiState.copy(statusFeedback = msg)
    dreamScope?.launch {
      delay(2_200L)
      if (uiState.statusFeedback == msg) {
        uiState = uiState.copy(statusFeedback = null)
      }
    }
  }

  private fun startPostureSensor() {
    val sm = (getSystemService(Context.SENSOR_SERVICE) as? SensorManager) ?: return
    sensorManager = sm
    val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
      ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
      ?: return
    postureSensor = sensor
    sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
  }

  private fun stopPostureSensor() {
    sensorManager?.unregisterListener(this)
    postureSensor = null
  }

  private fun registerBatteryReceiver() {
    if (batteryReceiverRegistered) return
    val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
    } else {
      registerReceiver(batteryReceiver, filter)
    }
    batteryReceiverRegistered = true
  }

  private fun unregisterBatteryReceiver() {
    if (!batteryReceiverRegistered) return
    runCatching { unregisterReceiver(batteryReceiver) }
    batteryReceiverRegistered = false
  }
}

private class DreamComposeLifecycleOwner :
  LifecycleOwner,
  ViewModelStoreOwner,
  SavedStateRegistryOwner {
  private val lifecycleRegistry = LifecycleRegistry(this)
  private val store = ViewModelStore()
  private val savedStateController = SavedStateRegistryController.create(this)

  override val lifecycle: Lifecycle get() = lifecycleRegistry
  override val viewModelStore: ViewModelStore get() = store
  override val savedStateRegistry: SavedStateRegistry
    get() = savedStateController.savedStateRegistry

  fun onCreate() {
    savedStateController.performRestore(null)
    lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
  }

  fun onStart() {
    lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
  }

  fun onResume() {
    lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
  }

  fun onDestroy() {
    lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
    lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
    lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    store.clear()
  }
}
