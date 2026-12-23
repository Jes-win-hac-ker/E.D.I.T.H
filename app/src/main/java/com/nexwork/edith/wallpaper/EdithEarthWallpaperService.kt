package com.nexwork.edith.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.Display
import android.view.MotionEvent
import android.view.SurfaceHolder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Option A — Native Software-Canvas 3D Wireframe Earth Live Wallpaper.
 *
 * Runs in an isolated `:wallpaper` process on a dedicated [HandlerThread] and renders directly onto
 * the WallpaperService [SurfaceHolder] via software `lockCanvas()` with ZERO
 * [android.hardware.display.VirtualDisplay], ZERO [android.app.Presentation], ZERO Chromium WebView,
 * and ZERO GPU/EGL `HardwareRenderer` fences—eliminating Android 15 `DisplayPowerController` /
 * `displayGroupId 0` wake-from-sleep stalls while matching E.D.I.T.H's 54% horizon apex, 23.4° axial
 * tilt, continent landmass clusters, and pure monochrome surface with Stark Crimson
 * (`#E01432` -> `#FF4D5E`) flaring exclusively on reactive tap shockwaves.
 */
internal object WallpaperPowerGate {
  fun shouldRender(
    destroyed: Boolean,
    visible: Boolean,
    surfaceReady: Boolean,
    isPreview: Boolean,
    isInteractive: Boolean,
    displayState: Int,
  ): Boolean {
    if (destroyed || !visible || !surfaceReady) return false
    if (isPreview) return true
    return isInteractive && displayState == Display.STATE_ON
  }
}

class EdithEarthWallpaperService : WallpaperService() {

  override fun onCreateEngine(): Engine = NativeEarthEngine()

  private inner class NativeEarthEngine : Engine(), SensorEventListener {
    private val surfaceLock = Any()
    private val sensorLock = Any()
    private var renderThread: HandlerThread? = null
    @Volatile private var renderHandler: Handler? = null

    @Volatile private var visible = false
    @Volatile private var surfaceReady = false
    @Volatile private var surfaceWidth = 0
    @Volatile private var surfaceHeight = 0
    @Volatile private var fullyAwakeActive = false
    @Volatile private var destroyed = false

    private var lastFrameNanos = 0L
    private var rotationRad = 0.65f
    private val targetFrameMs = 16L

    // Partial-awake / doze gating: 0 FPS + 0 sensors + 0 draws unless fully awake (interactive + STATE_ON)
    private val powerManager: PowerManager? by lazy {
      getSystemService(Context.POWER_SERVICE) as? PowerManager
    }
    private val displayManager: DisplayManager? by lazy {
      getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
    }
    private var displayListenerRegistered = false
    private var receiverRegistered = false

    private val frameRunnable = object : Runnable {
      override fun run() {
        if (destroyed || !fullyAwakeActive || !visible || !surfaceReady) return
        val frameStartNanos = System.nanoTime()
        val dt = if (lastFrameNanos == 0L) {
          0.016f
        } else {
          ((frameStartNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        }
        lastFrameNanos = frameStartNanos

        stepSimulation(dt)
        drawFrame()

        if (!destroyed && fullyAwakeActive && visible && surfaceReady) {
          val elapsedMs = (System.nanoTime() - frameStartNanos) / 1_000_000L
          val delayMs = (targetFrameMs - elapsedMs).coerceAtLeast(1L)
          renderHandler?.postDelayed(this, delayMs)
        }
      }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
      override fun onDisplayAdded(displayId: Int) = Unit
      override fun onDisplayRemoved(displayId: Int) = Unit
      override fun onDisplayChanged(displayId: Int) {
        if (displayId == Display.DEFAULT_DISPLAY) {
          renderHandler?.post { updatePowerMode() }
        }
      }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
      override fun onReceive(context: Context?, intent: Intent?) {
        when (intent?.action) {
          Intent.ACTION_SCREEN_ON -> {
            renderHandler?.post { updatePowerMode() }
          }
          Intent.ACTION_SCREEN_OFF -> {
            // Never call drawFrame() / lockCanvas() while the screen is turning off.
            fullyAwakeActive = false
            val h = renderHandler
            if (h != null) {
              h.removeCallbacks(frameRunnable)
              h.post {
                stopSensors()
                angularVelocity = 0f
                pingActive.fill(false)
              }
            } else {
              stopSensors()
            }
          }
        }
      }
    }

    // Pre-allocated scratch buffers for zero-allocation 120Hz render/sensor loops
    private val projOut = FloatArray(4)
    private val rotMatrix = FloatArray(9)
    private val orientation = FloatArray(3)

    // Visible-only gyroscope 3D parallax state
    private val sensorManager: SensorManager? by lazy {
      getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }
    private var parallaxSensor: Sensor? = null
    private var sensorRegistered = false
    private var hasSensorBaseline = false
    private var basePitch = 0f
    private var baseRoll = 0f
    private var targetTiltOffset = 0f
    private var targetPitchOffset = 0f
    private var targetYawOffset = 0f
    private var smoothTiltOffset = 0f
    private var smoothPitchOffset = 0f
    private var smoothYawOffset = 0f

    // Touch spin inertia + fixed-size ring buffer of 3D tap shockwaves
    private var downTouchX = 0f
    private var downTouchY = 0f
    private var lastTouchX = 0f
    private var isDragging = false
    private var angularVelocity = 0f

    private val maxPings = 3
    private val pingActive = BooleanArray(maxPings)
    private val pingX = FloatArray(maxPings)
    private val pingY = FloatArray(maxPings)
    private val pingZ = FloatArray(maxPings)
    private val pingProgress = FloatArray(maxPings)
    private var nextPingSlot = 0

    // 3D unit-sphere landmass dots sampled from real continental lat/lon polygons
    private val landX: FloatArray
    private val landY: FloatArray
    private val landZ: FloatArray
    private val landCount: Int

    // Major global hub beacons
    private val hubX: FloatArray
    private val hubY: FloatArray
    private val hubZ: FloatArray

    private val bgPaint = Paint().apply {
      color = Color.parseColor("#05070A")
      style = Paint.Style.FILL
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#070A0F")
      style = Paint.Style.FILL
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val graticulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.3f
    }
    private val landPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2.0f
    }

    init {
      val candidates = 6400
      val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()
      val tmpX = FloatArray(candidates)
      val tmpY = FloatArray(candidates)
      val tmpZ = FloatArray(candidates)
      var count = 0
      for (i in 0 until candidates) {
        val y = 1f - (i.toFloat() / (candidates - 1)) * 2f
        val r = sqrt((1f - y * y).coerceAtLeast(0f))
        val theta = goldenAngle * i
        val x = cos(theta) * r
        val z = sin(theta) * r
        val latDeg = Math.toDegrees(kotlin.math.asin(y.toDouble())).toFloat()
        val lonDeg = Math.toDegrees(kotlin.math.atan2(x.toDouble(), z.toDouble())).toFloat()
        if (isApproxLand(latDeg, lonDeg)) {
          tmpX[count] = x
          tmpY[count] = y
          tmpZ[count] = z
          count++
        }
      }
      landCount = count
      landX = tmpX.copyOf(count)
      landY = tmpY.copyOf(count)
      landZ = tmpZ.copyOf(count)

      // Hub coordinates (lat, lon): NYC, London, Mumbai, Tokyo, SF, Cape Town, Sydney, Sao Paulo
      val hubs = arrayOf(
        floatArrayOf(40.7f, -74.0f),
        floatArrayOf(51.5f, -0.1f),
        floatArrayOf(19.0f, 72.8f),
        floatArrayOf(35.7f, 139.7f),
        floatArrayOf(37.7f, -122.4f),
        floatArrayOf(-33.9f, 18.4f),
        floatArrayOf(-33.8f, 151.2f),
        floatArrayOf(-23.5f, -46.6f),
      )
      hubX = FloatArray(hubs.size)
      hubY = FloatArray(hubs.size)
      hubZ = FloatArray(hubs.size)
      for (i in hubs.indices) {
        val lat = Math.toRadians(hubs[i][0].toDouble()).toFloat()
        val lon = Math.toRadians(hubs[i][1].toDouble()).toFloat()
        hubX[i] = cos(lat) * sin(lon)
        hubY[i] = sin(lat)
        hubZ[i] = cos(lat) * cos(lon)
      }
    }

    override fun onCreate(surfaceHolder: SurfaceHolder) {
      super.onCreate(surfaceHolder)
      destroyed = false
      val thread = HandlerThread("EdithWallpaperRender")
      thread.start()
      renderThread = thread
      renderHandler = Handler(thread.looper)
      setTouchEventsEnabled(true)
      registerScreenReceiver()
    }

    override fun onSurfaceCreated(holder: SurfaceHolder) {
      super.onSurfaceCreated(holder)
      synchronized(surfaceLock) {
        surfaceReady = true
      }
    }

    override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
      super.onSurfaceChanged(holder, format, width, height)
      synchronized(surfaceLock) {
        surfaceWidth = width
        surfaceHeight = height
        surfaceReady = width > 0 && height > 0
      }
      renderHandler?.post {
        rebuildGlowShader()
        updatePowerMode()
      }
    }

    override fun onVisibilityChanged(visible: Boolean) {
      this.visible = visible
      if (visible) {
        startDisplayListener()
        renderHandler?.post { updatePowerMode() }
      } else {
        stopDisplayListener()
        fullyAwakeActive = false
        val h = renderHandler
        if (h != null) {
          h.removeCallbacks(frameRunnable)
          h.post { stopSensors() }
        } else {
          stopSensors()
        }
      }
    }

    override fun onCommand(
      action: String?,
      x: Int,
      y: Int,
      z: Int,
      extras: Bundle?,
      resultRequested: Boolean,
    ): Bundle? {
      when (action) {
        "android.wallpaper.wakingup" -> {
          renderHandler?.post { updatePowerMode() }
        }
        "android.wallpaper.goingtosleep" -> {
          // Never call drawFrame() / lockCanvas() while going to sleep.
          fullyAwakeActive = false
          val h = renderHandler
          if (h != null) {
            h.removeCallbacks(frameRunnable)
            h.post {
              stopSensors()
              angularVelocity = 0f
              pingActive.fill(false)
            }
          } else {
            stopSensors()
          }
        }
      }
      return super.onCommand(action, x, y, z, extras, resultRequested)
    }

    override fun onSurfaceDestroyed(holder: SurfaceHolder) {
      visible = false
      fullyAwakeActive = false
      synchronized(surfaceLock) {
        surfaceReady = false
      }
      stopDisplayListener()
      val h = renderHandler
      if (h != null) {
        h.removeCallbacks(frameRunnable)
        h.post { stopSensors() }
      } else {
        stopSensors()
      }
      super.onSurfaceDestroyed(holder)
    }

    override fun onDestroy() {
      destroyed = true
      visible = false
      fullyAwakeActive = false
      synchronized(surfaceLock) {
        surfaceReady = false
      }
      stopDisplayListener()
      unregisterScreenReceiver()
      stopSensors()
      renderHandler?.removeCallbacksAndMessages(null)
      renderThread?.quitSafely()
      renderHandler = null
      renderThread = null
      super.onDestroy()
    }

    private fun isFullyAwake(): Boolean {
      val displayState = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_UNKNOWN
      return WallpaperPowerGate.shouldRender(
        destroyed = destroyed,
        visible = visible,
        surfaceReady = surfaceReady,
        isPreview = isPreview,
        isInteractive = powerManager?.isInteractive == true,
        displayState = displayState,
      )
    }

    private fun updatePowerMode() {
      val h = renderHandler ?: return
      if (isFullyAwake()) {
        if (!fullyAwakeActive) {
          fullyAwakeActive = true
          rebuildGlowShader()
          startSensors()
          lastFrameNanos = 0L
          h.removeCallbacks(frameRunnable)
          h.post(frameRunnable)
        }
      } else {
        // Sleep / Doze / Ambient / invisible / surface destroyed: 0 FPS, 0 sensors, 0 draws
        fullyAwakeActive = false
        h.removeCallbacks(frameRunnable)
        stopSensors()
        angularVelocity = 0f
        pingActive.fill(false)
      }
    }

    private fun startDisplayListener() {
      if (displayListenerRegistered) return
      displayManager?.registerDisplayListener(displayListener, renderHandler)
      displayListenerRegistered = true
    }

    private fun stopDisplayListener() {
      if (!displayListenerRegistered) return
      runCatching { displayManager?.unregisterDisplayListener(displayListener) }
      displayListenerRegistered = false
    }

    private fun registerScreenReceiver() {
      if (receiverRegistered) return
      val filter = IntentFilter().apply {
        addAction(Intent.ACTION_SCREEN_ON)
        addAction(Intent.ACTION_SCREEN_OFF)
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        registerReceiver(screenStateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
      } else {
        registerReceiver(screenStateReceiver, filter)
      }
      receiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
      if (!receiverRegistered) return
      runCatching { unregisterReceiver(screenStateReceiver) }
      receiverRegistered = false
    }

    private fun startSensors() {
      synchronized(sensorLock) {
        if (sensorRegistered || destroyed) return
        val h = renderHandler ?: return
        val sm = sensorManager ?: return
        val sensor = parallaxSensor
          ?: (sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sm.getDefaultSensor(Sensor.TYPE_GRAVITY)).also { parallaxSensor = it }
          ?: return
        hasSensorBaseline = false
        targetTiltOffset = 0f
        targetPitchOffset = 0f
        targetYawOffset = 0f
        sensorRegistered = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME, h)
      }
    }

    private fun stopSensors() {
      synchronized(sensorLock) {
        if (!sensorRegistered) return
        sensorManager?.unregisterListener(this)
        sensorRegistered = false
      }
    }

    override fun onSensorChanged(event: SensorEvent) {
      if (!visible || !fullyAwakeActive) return
      when (event.sensor.type) {
        Sensor.TYPE_GAME_ROTATION_VECTOR -> {
          SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
          SensorManager.getOrientation(rotMatrix, orientation)
          val pitch = orientation[1]
          val roll = orientation[2]
          if (!hasSensorBaseline) {
            basePitch = pitch
            baseRoll = roll
            hasSensorBaseline = true
            return
          }
          val dPitch = (pitch - basePitch).coerceIn(-0.45f, 0.45f)
          val dRoll = (roll - baseRoll).coerceIn(-0.45f, 0.45f)
          targetTiltOffset = (dRoll * 0.35f).coerceIn(-0.175f, 0.175f)
          targetPitchOffset = (dPitch * 0.35f).coerceIn(-0.175f, 0.175f)
          targetYawOffset = (dRoll * 0.22f).coerceIn(-0.14f, 0.14f)
        }
        Sensor.TYPE_GRAVITY -> {
          val gx = (event.values[0] / 9.81f).coerceIn(-1f, 1f)
          val gy = (event.values[1] / 9.81f).coerceIn(-1f, 1f)
          if (!hasSensorBaseline) {
            baseRoll = gx
            basePitch = gy
            hasSensorBaseline = true
            return
          }
          val dRoll = (gx - baseRoll).coerceIn(-0.45f, 0.45f)
          val dPitch = (gy - basePitch).coerceIn(-0.45f, 0.45f)
          targetTiltOffset = (dRoll * 0.35f).coerceIn(-0.175f, 0.175f)
          targetPitchOffset = (dPitch * 0.35f).coerceIn(-0.175f, 0.175f)
          targetYawOffset = (dRoll * 0.22f).coerceIn(-0.14f, 0.14f)
        }
      }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onTouchEvent(event: MotionEvent) {
      if (!visible || !fullyAwakeActive) return
      val h = renderHandler ?: return
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downTouchX = event.x
          downTouchY = event.y
          lastTouchX = event.x
          isDragging = false
        }
        MotionEvent.ACTION_MOVE -> {
          val dx = event.x - lastTouchX
          lastTouchX = event.x
          if (abs(event.x - downTouchX) > 14f) {
            isDragging = true
            h.post {
              if (fullyAwakeActive) {
                angularVelocity = (angularVelocity * 0.55f + dx * 0.045f).coerceIn(-3.2f, 3.2f)
              }
            }
          }
        }
        MotionEvent.ACTION_UP -> {
          if (!isDragging && abs(event.x - downTouchX) < 28f && abs(event.y - downTouchY) < 28f) {
            val tapX = event.x
            val tapY = event.y
            h.post {
              if (fullyAwakeActive) spawnPing(tapX, tapY)
            }
          }
        }
      }
    }

    private fun spawnPing(screenX: Float, screenY: Float) {
      if (surfaceWidth <= 0 || surfaceHeight <= 0) return
      val (cx, cy, radius) = computeGlobeGeometry(surfaceWidth.toFloat(), surfaceHeight.toFloat())
      var nx = (screenX - cx) / radius
      var ny = (cy - screenY) / radius
      val r2 = nx * nx + ny * ny
      if (r2 > 1.30f) return
      if (r2 > 0.99f) {
        val invLen = 0.995f / sqrt(r2)
        nx *= invLen
        ny *= invLen
      }
      val nz = sqrt((1f - nx * nx - ny * ny).coerceAtLeast(0f))

      val effectiveRot = rotationRad + smoothYawOffset
      val cosRot = cos(effectiveRot)
      val sinRot = sin(effectiveRot)
      val tiltZ = 0.24f + smoothTiltOffset
      val cosZ = cos(tiltZ)
      val sinZ = sin(tiltZ)
      val pitchX = 0.16f + smoothPitchOffset
      val cosX = cos(pitchX)
      val sinX = sin(pitchX)

      // Inverse rotation: -pitchX, -tiltZ, -effectiveRot
      val ty = ny * cosX + nz * sinX
      val rz0 = -ny * sinX + nz * cosX
      val rx = nx * cosZ + ty * sinZ
      val ly = -nx * sinZ + ty * cosZ
      val lx = rx * cosRot - rz0 * sinRot
      val lz = rx * sinRot + rz0 * cosRot

      val slot = nextPingSlot
      nextPingSlot = (nextPingSlot + 1) % maxPings
      pingX[slot] = lx
      pingY[slot] = ly
      pingZ[slot] = lz
      pingProgress[slot] = 0f
      pingActive[slot] = true
    }

    private fun stepSimulation(dt: Float) {
      // Smooth gyroscope parallax offsets
      val lerp = (dt * 8f).coerceIn(0f, 1f)
      smoothTiltOffset += (targetTiltOffset - smoothTiltOffset) * lerp
      smoothPitchOffset += (targetPitchOffset - smoothPitchOffset) * lerp
      smoothYawOffset += (targetYawOffset - smoothYawOffset) * lerp

      // Horizontal drag spin inertia
      angularVelocity *= exp(-dt * 2.8f)
      if (abs(angularVelocity) < 0.002f) angularVelocity = 0f
      val twoPi = 2f * PI.toFloat()
      rotationRad = (rotationRad + dt * (0.14f + angularVelocity)) % twoPi
      if (rotationRad < 0f) rotationRad += twoPi

      // Advance active tap-to-ping shockwaves
      for (i in 0 until maxPings) {
        if (pingActive[i]) {
          val next = pingProgress[i] + dt * 1.15f
          if (next >= 1f) {
            pingActive[i] = false
          } else {
            pingProgress[i] = next
          }
        }
      }
    }

    private fun computeGlobeGeometry(w: Float, h: Float): Triple<Float, Float, Float> {
      // Exact perspective projection matching globe/index.html (fov 45°, apexY = -10 - 0.10*halfH)
      val aspect = w / h.coerceAtLeast(1f)
      val tanHalfFov = tan(Math.toRadians(22.5)).toFloat()
      val halfH = 280f * tanHalfFov
      val apexWorldY = -10f - 0.10f * halfH
      val horizonScale = (aspect * 2.18f).coerceIn(0.86f, 1.22f)
      val globeWorldRadius = 75f * horizonScale
      val globeWorldY = apexWorldY - globeWorldRadius
      val dyCam = globeWorldY - 15f
      val zCam = -dyCam * 0.08893f + 280f * 0.99604f
      val screenRadius = (globeWorldRadius / zCam) * (h * 0.5f / tanHalfFov)
      val apexY = h * 0.54f
      return Triple(w * 0.5f, apexY + screenRadius, screenRadius)
    }

    private fun rebuildGlowShader() {
      if (surfaceWidth <= 0 || surfaceHeight <= 0) return
      val (cx, cy, radius) = computeGlobeGeometry(surfaceWidth.toFloat(), surfaceHeight.toFloat())
      glowPaint.shader = RadialGradient(
        cx,
        cy,
        radius * 1.14f,
        intArrayOf(
          Color.argb(46, 203, 213, 225),
          Color.argb(18, 148, 163, 184),
          Color.TRANSPARENT,
        ),
        floatArrayOf(0.82f, 0.92f, 1.0f),
        Shader.TileMode.CLAMP,
      )
    }

    private fun drawFrame() {
      synchronized(surfaceLock) {
        if (!fullyAwakeActive || !isFullyAwake()) {
          fullyAwakeActive = false
          stopSensors()
          return
        }
        val holder = surfaceHolder ?: return
        if (surfaceWidth <= 0 || surfaceHeight <= 0) return
        var canvas: Canvas? = null
        try {
          canvas = holder.lockCanvas()
          if (canvas != null) {
            renderEarth(canvas)
          }
        } catch (_: Throwable) {
          // Ignore transient surface release during lock/unlock transitions
        } finally {
          if (canvas != null) {
            runCatching { holder.unlockCanvasAndPost(canvas) }
          }
        }
      }
    }

    private fun project(
      x: Float,
      y: Float,
      z: Float,
      cosRot: Float,
      sinRot: Float,
      cosZ: Float,
      sinZ: Float,
      cosX: Float,
      sinX: Float,
      cx: Float,
      cy: Float,
      radius: Float,
    ) {
      val rx = x * cosRot + z * sinRot
      val rz0 = -x * sinRot + z * cosRot
      val tx = rx * cosZ - y * sinZ
      val ty = rx * sinZ + y * cosZ
      val py = ty * cosX - rz0 * sinX
      val pz = ty * sinX + rz0 * cosX
      projOut[0] = cx + tx * radius
      projOut[1] = cy - py * radius
      projOut[2] = pz
      projOut[3] = py
    }

    private fun pingBoostAt(x: Float, y: Float, z: Float): Float {
      var best = 0f
      for (p in 0 until maxPings) {
        if (!pingActive[p]) continue
        val dot = x * pingX[p] + y * pingY[p] + z * pingZ[p]
        val ringPos = pingProgress[p] * 1.35f
        val ringDist = abs((1f - dot) - ringPos)
        val boost = (1f - (ringDist / 0.16f).coerceIn(0f, 1f)) * (1f - pingProgress[p])
        if (boost > best) best = boost
      }
      return best
    }

    private fun renderEarth(canvas: Canvas) {
      val w = canvas.width.toFloat()
      val h = canvas.height.toFloat()
      val (cx, cy, radius) = computeGlobeGeometry(w, h)
      val apexY = cy - radius

      // 1. Deep void background + atmospheric limb glow + planetary occluder core
      canvas.drawRect(0f, 0f, w, h, bgPaint)
      glowPaint.alpha = 255
      canvas.drawCircle(cx, cy, radius * 1.14f, glowPaint)
      canvas.drawCircle(cx, cy, radius * 0.995f, corePaint)

      val effectiveRot = rotationRad + smoothYawOffset
      val cosRot = cos(effectiveRot)
      val sinRot = sin(effectiveRot)
      // 23.4° axial tilt + subtle forward camera pitch + gyro parallax offsets
      val tiltZ = 0.24f + smoothTiltOffset
      val cosZ = cos(tiltZ)
      val sinZ = sin(tiltZ)
      val pitchX = 0.16f + smoothPitchOffset
      val cosX = cos(pitchX)
      val sinX = sin(pitchX)

      // 2. Wireframe graticule (12 meridians + 5 upper parallels)
      val meridianCount = 12
      val steps = 26
      for (m in 0 until meridianCount) {
        val lon = (m.toFloat() / meridianCount) * (2f * PI.toFloat())
        val sl = sin(lon)
        val cl = cos(lon)
        var prevOk = false
        var px = 0f
        var py = 0f
        for (s in 0..steps) {
          val lat = (-0.4f + s.toFloat() / steps * 0.9f) * PI.toFloat()
          val clat = cos(lat)
          project(clat * sl, sin(lat), clat * cl, cosRot, sinRot, cosZ, sinZ, cosX, sinX, cx, cy, radius)
          if (projOut[2] > 0.02f && projOut[1] <= h + 40f) {
            if (prevOk) {
              val a = (34 + (projOut[2] * 62).toInt()).coerceIn(22, 108)
              graticulePaint.color = Color.argb(a, 100, 116, 139)
              canvas.drawLine(px, py, projOut[0], projOut[1], graticulePaint)
            }
            px = projOut[0]
            py = projOut[1]
            prevOk = true
          } else {
            prevOk = false
          }
        }
      }

      val latBands = intArrayOf(0, 20, 40, 60, 78)
      val lonSteps = 36
      for (deg in latBands) {
        val lat = Math.toRadians(deg.toDouble()).toFloat()
        val clat = cos(lat)
        val slat = sin(lat)
        var prevOk = false
        var px = 0f
        var py = 0f
        for (s in 0..lonSteps) {
          val lon = (s.toFloat() / lonSteps) * (2f * PI.toFloat())
          project(clat * sin(lon), slat, clat * cos(lon), cosRot, sinRot, cosZ, sinZ, cosX, sinX, cx, cy, radius)
          if (projOut[2] > 0.02f && projOut[1] <= h + 40f) {
            if (prevOk) {
              val a = (28 + (projOut[2] * 56).toInt()).coerceIn(20, 96)
              graticulePaint.color = Color.argb(a, 100, 116, 139)
              canvas.drawLine(px, py, projOut[0], projOut[1], graticulePaint)
            }
            px = projOut[0]
            py = projOut[1]
            prevOk = true
          } else {
            prevOk = false
          }
        }
      }

      // 3. Continental landmass point cloud (monochrome silver; crimson exclusively on tap shockwave)
      var anyPingActive = false
      for (p in 0 until maxPings) {
        if (pingActive[p]) {
          anyPingActive = true
          break
        }
      }
      for (i in 0 until landCount) {
        val lx = landX[i]
        val ly = landY[i]
        val lz = landZ[i]
        project(lx, ly, lz, cosRot, sinRot, cosZ, sinZ, cosX, sinX, cx, cy, radius)
        val pz = projOut[2]
        if (pz <= 0.05f) continue
        val sx = projOut[0]
        val sy = projOut[1]
        if (sy > h + 16f || sy < apexY - 24f) continue

        val crimsonBoost = if (!anyPingActive) 0f else pingBoostAt(lx, ly, lz)
        val alpha = (78f + pz * 135f + crimsonBoost * 85f).coerceIn(40f, 255f).toInt()
        landPaint.color = if (crimsonBoost <= 0.02f) {
          Color.argb(alpha, 203, 213, 225)
        } else {
          // Linearly blend monochrome silver (203, 213, 225) -> Stark Crimson #E01432 (224, 20, 50)
          // and push crest toward AA Crimson Bright #FF4D5E (255, 77, 94) above 0.65f.
          val baseT = (crimsonBoost / 0.65f).coerceIn(0f, 1f)
          val r0 = (203f + (224f - 203f) * baseT)
          val g0 = (213f + (20f - 213f) * baseT)
          val b0 = (225f + (50f - 225f) * baseT)
          val crestT = if (crimsonBoost > 0.65f) ((crimsonBoost - 0.65f) / 0.35f).coerceIn(0f, 1f) else 0f
          val r = (r0 + (255f - r0) * crestT).toInt().coerceIn(0, 255)
          val g = (g0 + (77f - g0) * crestT).toInt().coerceIn(0, 255)
          val b = (b0 + (94f - b0) * crestT).toInt().coerceIn(0, 255)
          Color.argb(alpha, r, g, b)
        }
        val dotR = 1.35f + pz * 1.15f + crimsonBoost * 1.15f
        canvas.drawCircle(sx, sy, dotR, landPaint)
      }

      // 4. Hub beacon nodes (monochrome resting; Stark Crimson flash on wave or tap shockwave)
      for (i in hubX.indices) {
        val hx = hubX[i]
        val hy = hubY[i]
        val hz = hubZ[i]
        project(hx, hy, hz, cosRot, sinRot, cosZ, sinZ, cosX, sinX, cx, cy, radius)
        if (projOut[2] > 0.08f && projOut[1] <= h + 20f && projOut[1] >= apexY - 20f) {
          val hubActive = anyPingActive && pingBoostAt(hx, hy, hz) > 0.12f
          if (hubActive) {
            pulsePaint.color = Color.argb(125, 224, 20, 50)
            canvas.drawCircle(projOut[0], projOut[1], 7.5f, pulsePaint)
            pulsePaint.color = Color.argb(250, 255, 77, 94)
            canvas.drawCircle(projOut[0], projOut[1], 2.8f, pulsePaint)
          } else {
            pulsePaint.color = Color.argb(72, 203, 213, 225)
            canvas.drawCircle(projOut[0], projOut[1], 6.5f, pulsePaint)
            pulsePaint.color = Color.argb(235, 248, 250, 252)
            canvas.drawCircle(projOut[0], projOut[1], 2.5f, pulsePaint)
          }
        }
      }

      // 5. Planetary rim (monochrome silver)
      rimPaint.color = Color.argb(135, 203, 213, 225)
      canvas.drawCircle(cx, cy, radius, rimPaint)
    }

    private fun isApproxLand(lat: Float, lon: Float): Boolean {
      return (lat in 24f..68f && lon in -132f..-60f) || // North America
        (lat in 8f..24f && lon in -106f..-78f) || // Central America
        (lat in -54f..12f && lon in -80f..-35f) || // South America
        (lat in 36f..70f && lon in -10f..45f) || // Europe
        (lat in -35f..36f && lon in -18f..51f) || // Africa
        (lat in 8f..72f && lon in 45f..145f) || // Asia & India
        (lat in -10f..22f && lon in 95f..140f) || // SE Asia
        (lat in -40f..-11f && lon in 113f..154f) || // Australia
        (lat in 60f..82f && lon in -54f..-18f) // Greenland
    }
  }
}
