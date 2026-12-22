package com.nexwork.edith.ui.hud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Controller driving live touch rotation, radial shockwaves, search/horizon transitions,
 * zoom, and accent theming into [NativeHomeEarthView].
 * Preserves the exact public API and StateFlow gates expected by MainScreen and GlobeControllerTest.
 */
class GlobeController {
  private var viewRef: NativeHomeEarthView? = null
  private var lastSearchActive = false
  private var lastAmbientCentered = false
  private var lastSettingsBackdropActive = false
  private var lastAccentHex: Int = 0xE01432
  private var lastWaveR: Float = 1.65f
  private var lastWaveG: Float = 0.08f
  private var lastWaveB: Float = 0.20f
  private var lastGraticuleHex: Int = 0x64748B
  private val _isGlobeAtHorizon = MutableStateFlow(true)
  val isGlobeAtHorizon: StateFlow<Boolean> = _isGlobeAtHorizon.asStateFlow()
  private val _isStartupComplete = MutableStateFlow(false)
  val isStartupComplete: StateFlow<Boolean> = _isStartupComplete.asStateFlow()

  internal fun attach(view: NativeHomeEarthView) {
    viewRef = view
    view.controller = this
    view.setAccentTheme(lastAccentHex, lastWaveR, lastWaveG, lastWaveB, lastGraticuleHex)
    view.setSettingsBackdropActive(lastSettingsBackdropActive)
    view.setSearchActive(lastSearchActive)
    markStartupComplete()
  }

  internal fun detach() {
    viewRef?.controller = null
    viewRef = null
  }

  fun rotate(dx: Float, dy: Float) {
    viewRef?.rotateBy(dx, dy)
  }

  fun tap(x: Float, y: Float) {
    viewRef?.spawnPing(x, y)
  }

  fun playStartupAnimation() {
    _isStartupComplete.value = false
    val v = viewRef
    if (v != null) {
      v.playStartupSweep()
    }
  }

  fun markStartupComplete() {
    _isStartupComplete.value = true
  }

  fun finishStartupAnimation() {
    _isStartupComplete.value = true
    viewRef?.finishStartupSweep()
  }

  fun setLocation(lat: Double, lon: Double) {
    viewRef?.setLocation(lat, lon)
  }

  fun setSearchActive(active: Boolean) {
    val wasSearch = lastSearchActive
    lastSearchActive = active
    if (active || wasSearch) {
      _isGlobeAtHorizon.value = false
    }
    viewRef?.setSearchActive(active)
  }

  fun setAmbientCentered(centered: Boolean) {
    val wasCentered = lastAmbientCentered
    lastAmbientCentered = centered
    if (centered || wasCentered) {
      _isGlobeAtHorizon.value = false
    }
  }

  fun setSettingsBackdropActive(active: Boolean) {
    if (lastSettingsBackdropActive == active) return
    lastSettingsBackdropActive = active
    viewRef?.setSettingsBackdropActive(active)
  }

  fun setAccentTheme(
    accentHex: Int,
    waveR: Float,
    waveG: Float,
    waveB: Float,
    graticuleHex: Int,
  ) {
    lastAccentHex = accentHex
    lastWaveR = waveR
    lastWaveG = waveG
    lastWaveB = waveB
    lastGraticuleHex = graticuleHex
    viewRef?.setAccentTheme(accentHex, waveR, waveG, waveB, graticuleHex)
  }

  fun markHorizonSettled() {
    _isGlobeAtHorizon.value = true
  }

  fun zoom(factor: Float) {
    if (factor > 0f) {
      viewRef?.applyZoom(factor)
    }
  }

  fun resetZoom() {
    viewRef?.resetZoom()
  }
}

/**
 * Hardware-accelerated 120Hz native Canvas 3D wireframe Earth matching EdithEarthWallpaperService:
 * 6,400-candidate dense monochrome Fibonacci-sphere continental point cloud, 12-meridian /
 * 5-parallel slate graticule, 8 hub beacons, radial wave/tap shockwaves, atmospheric limb glow,
 * `#070A0F` occluder core, and planetary rim — zero WebView overhead and zero per-frame allocations.
 */
internal class NativeHomeEarthView(context: Context) : View(context), Choreographer.FrameCallback {
  var controller: GlobeController? = null

  private var isRunning = false
  private var lastFrameNanos = 0L
  private var rotationRad = 0.65f
  private var userPitchOffset = 0f
  private var rotVelY = 0f
  private var rotVelX = 0f
  private var wavePhase = 0f
  private var wakeBoostTimer = 0f
  private var startupSweepActive = false
  private var startupSweepElapsedMs = 0f

  // Smooth pose state (horizon <-> search, zoom, settings dim)
  private var searchActive = false
  private var pendingHorizonSettle = false
  private var searchBlend = 0f
  private var userZoom = 1f
  private var targetZoom = 1f
  private var settingsBackdropActive = false
  private var currentAlpha = 1f
  private var targetAlpha = 1f

  // Active wave/accent palette (defaults to Stark Crimson #E01432 -> #FF4D5E)
  private var waveColorR = 224f
  private var waveColorG = 20f
  private var waveColorB = 50f
  private var waveCrestR = 255f
  private var waveCrestG = 77f
  private var waveCrestB = 94f
  private var gratR = 100
  private var gratG = 116
  private var gratB = 139

  // Pre-allocated scratch buffer for zero-allocation 120Hz rendering
  private val projOut = FloatArray(4)
  private var lastGlowCx = -1f
  private var lastGlowCy = -1f
  private var lastGlowR = -1f

  // Fixed-size pool of 3D kinetic geodesic levitation touch waves (matching POOL_SIZE = 4)
  private val maxPings = 4
  private val pingActive = BooleanArray(maxPings)
  private val pingX = FloatArray(maxPings)
  private val pingY = FloatArray(maxPings)
  private val pingZ = FloatArray(maxPings)
  private val pingProgress = FloatArray(maxPings)
  private val pingTheta = FloatArray(maxPings)
  private val pingWidth = FloatArray(maxPings)
  private val pingEnv = FloatArray(maxPings)
  private val pingMinDot = FloatArray(maxPings)
  private val pingMaxDot = FloatArray(maxPings)
  private var nextPingSlot = 0
  private var lastPingMs = 0L

  // 3D unit-sphere landmass dots sampled from real continental lat/lon polygons
  private val landX: FloatArray
  private val landY: FloatArray
  private val landZ: FloatArray
  private val landCount: Int

  // Major global hub beacons
  private val hubX: FloatArray
  private val hubY: FloatArray
  private val hubZ: FloatArray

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
    setLayerType(LAYER_TYPE_HARDWARE, null)
    isClickable = false
    isFocusable = false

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
      val latDeg = Math.toDegrees(asin(y.toDouble())).toFloat()
      val lonDeg = Math.toDegrees(atan2(x.toDouble(), z.toDouble())).toFloat()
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

  fun startLoop() {
    if (isRunning) return
    isRunning = true
    lastFrameNanos = 0L
    Choreographer.getInstance().removeFrameCallback(this)
    Choreographer.getInstance().postFrameCallback(this)
  }

  fun stopLoop() {
    if (!isRunning) return
    isRunning = false
    Choreographer.getInstance().removeFrameCallback(this)
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    startLoop()
  }

  override fun onDetachedFromWindow() {
    stopLoop()
    super.onDetachedFromWindow()
  }

  fun setLocation(lat: Double, lon: Double) {
    // Kept for API parity; rotates globe gently toward user longitude on demand.
    val lonRad = Math.toRadians(lon).toFloat()
    rotationRad = (-lonRad + 0.65f)
    invalidate()
  }

  fun setSearchActive(active: Boolean) {
    val wasSearch = searchActive
    searchActive = active
    pendingHorizonSettle = !active && wasSearch
    invalidate()
  }

  fun setSettingsBackdropActive(active: Boolean) {
    settingsBackdropActive = active
    targetAlpha = if (active) 0.55f else 1f
    invalidate()
  }

  fun setAccentTheme(
    @Suppress("UNUSED_PARAMETER") accentHex: Int,
    waveR: Float,
    waveG: Float,
    waveB: Float,
    graticuleHex: Int,
  ) {
    val maxC = max(waveR, max(waveG, waveB)).coerceAtLeast(1f)
    waveColorR = ((waveR / maxC) * 230f).coerceIn(0f, 255f)
    waveColorG = ((waveG / maxC) * 230f).coerceIn(0f, 255f)
    waveColorB = ((waveB / maxC) * 230f).coerceIn(0f, 255f)
    waveCrestR = (waveColorR + 55f).coerceIn(0f, 255f)
    waveCrestG = (waveColorG + 55f).coerceIn(0f, 255f)
    waveCrestB = (waveColorB + 55f).coerceIn(0f, 255f)
    gratR = ((graticuleHex shr 16) and 0xFF).coerceIn(60, 210)
    gratG = ((graticuleHex shr 8) and 0xFF).coerceIn(60, 210)
    gratB = (graticuleHex and 0xFF).coerceIn(60, 210)
    invalidate()
  }

  fun rotateBy(dx: Float, dy: Float) {
    // Immediate 1:1 rotation matching window.rotateGlobe in globe/index.html
    val twoPi = 2f * PI.toFloat()
    rotationRad = (rotationRad + dx * 0.005f) % twoPi
    if (rotationRad < 0f) rotationRad += twoPi
    userPitchOffset = (userPitchOffset + dy * 0.003f).coerceIn(-0.6f, 0.6f)
    // Smooth post-release momentum
    rotVelY = (dx * 0.18f).coerceIn(-4.5f, 4.5f)
    rotVelX = (dy * 0.09f).coerceIn(-2.2f, 2.2f)
    invalidate()
  }

  fun applyZoom(factor: Float) {
    targetZoom = (targetZoom * factor).coerceIn(0.75f, 1.45f)
  }

  fun resetZoom() {
    targetZoom = 1f
  }

  fun playStartupSweep() {
    wavePhase = 0f
    wakeBoostTimer = 1.0f
    startupSweepActive = true
    startupSweepElapsedMs = 0f
    startLoop()
  }

  fun finishStartupSweep() {
    startupSweepActive = false
    wakeBoostTimer = 0f
  }

  private fun computeGeometry(w: Float, h: Float, out: FloatArray) {
    val isLandscape = w > h
    val aspect = w / h.coerceAtLeast(1f)
    val tanHalfFov = tan(Math.toRadians(22.5)).toFloat()
    val halfH = 280f * tanHalfFov
    val apexWorldY = -10f - 0.10f * halfH
    val horizonScale = (aspect * 2.18f).coerceIn(0.86f, 1.22f)
    val globeWorldRadius = 75f * horizonScale
    val globeWorldY = apexWorldY - globeWorldRadius
    val dyCam = globeWorldY - 15f
    val zCam = -dyCam * 0.08893f + 280f * 0.99604f
    val baseRadius = (globeWorldRadius / zCam) * (h * 0.5f / tanHalfFov)

    if (isLandscape) {
      val landRadius = (h * 0.46f) * userZoom
      out[0] = w * 0.88f
      out[1] = h * 0.50f
      out[2] = landRadius
    } else {
      val horizonCx = w * 0.5f
      val horizonApexY = h * 0.54f
      val horizonCy = horizonApexY + baseRadius
      val searchR = baseRadius * 0.60f
      val searchCy = h * 0.40f
      val cx = horizonCx
      val cy = horizonCy + (searchCy - horizonCy) * searchBlend
      val r = (baseRadius + (searchR - baseRadius) * searchBlend) * userZoom
      out[0] = cx
      out[1] = cy
      out[2] = r
    }
  }

  fun spawnPing(x: Float, y: Float) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return
    val nowMs = System.currentTimeMillis()
    if (nowMs - lastPingMs < 180L) return
    lastPingMs = nowMs

    // MainScreen passes normalized [0..1] coordinates; support both normalized and raw pixels
    val screenX = if (x in 0f..1f && y in 0f..1f) x * w else x
    val screenY = if (x in 0f..1f && y in 0f..1f) y * h else y

    computeGeometry(w, h, projOut)
    val cx = projOut[0]
    val cy = projOut[1]
    val radius = projOut[2]
    var nx = (screenX - cx) / radius
    var ny = (cy - screenY) / radius
    val r2 = nx * nx + ny * ny
    if (r2 > 0.99f) {
      // Clamp onto nearest rim point (matching index.html fallback ray projection)
      val invLen = 0.995f / sqrt(r2)
      nx *= invLen
      ny *= invLen
    }
    val nz = sqrt((1f - nx * nx - ny * ny).coerceAtLeast(0f))

    val cosRot = cos(rotationRad)
    val sinRot = sin(rotationRad)
    val tiltZ = 0.24f
    val cosZ = cos(tiltZ)
    val sinZ = sin(tiltZ)
    val pitchX = 0.16f + userPitchOffset
    val cosX = cos(pitchX)
    val sinX = sin(pitchX)

    // Inverse rotation: -pitchX, -tiltZ, -rotationRad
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
    pingTheta[slot] = 0f
    pingWidth[slot] = 0.18f
    pingEnv[slot] = 0f
    pingMinDot[slot] = 1f
    pingMaxDot[slot] = 1f
    pingActive[slot] = true
    invalidate()
  }

  override fun doFrame(frameTimeNanos: Long) {
    if (!isRunning) return
    val dt = if (lastFrameNanos == 0L) {
      0.016f
    } else {
      ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
    }
    lastFrameNanos = frameTimeNanos

    // Smooth search/horizon transition
    val targetSearch = if (searchActive) 1f else 0f
    val blendLerp = (dt * 7.5f).coerceIn(0f, 1f)
    searchBlend += (targetSearch - searchBlend) * blendLerp
    if (abs(targetSearch - searchBlend) < 0.005f) {
      searchBlend = targetSearch
      if (pendingHorizonSettle && !searchActive) {
        pendingHorizonSettle = false
        controller?.markHorizonSettled()
      }
    }

    // Smooth zoom & settings backdrop alpha
    userZoom += (targetZoom - userZoom) * (dt * 10f).coerceIn(0f, 1f)
    currentAlpha += (targetAlpha - currentAlpha) * (dt * 9f).coerceIn(0f, 1f)

    // Wake-up / startup crimson ignition sweep (420ms gate)
    if (startupSweepActive) {
      startupSweepElapsedMs += dt * 1000f
      if (startupSweepElapsedMs >= 420f) {
        startupSweepActive = false
        controller?.markStartupComplete()
      }
    }
    if (wakeBoostTimer > 0f) {
      wakeBoostTimer = (wakeBoostTimer - dt * 0.85f).coerceAtLeast(0f)
    }
    val waveSpeed = 0.28f + wakeBoostTimer * 0.18f
    wavePhase = (wavePhase + dt * waveSpeed) % 1f

    // Smooth post-release momentum decay
    val decay = exp(-dt * 3.7f)
    rotVelY *= decay
    rotVelX *= decay
    if (abs(rotVelY) < 0.002f) rotVelY = 0f
    if (abs(rotVelX) < 0.002f) rotVelX = 0f
    val twoPi = 2f * PI.toFloat()
    rotationRad = (rotationRad + dt * (0.14f + rotVelY)) % twoPi
    if (rotationRad < 0f) rotationRad += twoPi
    userPitchOffset = (userPitchOffset + dt * rotVelX).coerceIn(-0.6f, 0.6f)

    // Advance active 2.8s 3D kinetic geodesic levitation pulses
    val pi = PI.toFloat()
    for (i in 0 until maxPings) {
      if (pingActive[i]) {
        val next = pingProgress[i] + dt / 2.8f
        if (next >= 1f) {
          pingActive[i] = false
        } else {
          pingProgress[i] = next
          val fluidProgress = 0.25f * next + 0.75f * next * next
          val theta = fluidProgress * pi
          val width = 0.18f + sin(next * pi) * 0.06f
          pingTheta[i] = theta
          pingWidth[i] = width
          pingEnv[i] = sin(next * pi).coerceAtLeast(0f).pow(0.65f)
          pingMinDot[i] = cos((theta + width).coerceAtMost(pi))
          pingMaxDot[i] = cos((theta - width).coerceAtLeast(0f))
        }
      }
    }

    invalidate()
    if (isRunning) {
      Choreographer.getInstance().postFrameCallback(this)
    }
  }

  private fun ensureGlowShader(cx: Float, cy: Float, radius: Float) {
    if (abs(cx - lastGlowCx) < 1f && abs(cy - lastGlowCy) < 1f && abs(radius - lastGlowR) < 1f) {
      return
    }
    lastGlowCx = cx
    lastGlowCy = cy
    lastGlowR = radius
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

  private fun pingTintAt(x: Float, y: Float, z: Float): Float {
    var best = 0f
    for (p in 0 until maxPings) {
      if (!pingActive[p]) continue
      val dot = x * pingX[p] + y * pingY[p] + z * pingZ[p]
      if (dot < pingMinDot[p] || dot > pingMaxDot[p]) continue
      val angle = acos(dot.coerceIn(-1f, 1f))
      val d = abs(angle - pingTheta[p])
      val w = pingWidth[p]
      if (d < w) {
        val nd = d / w
        val shape = 1f - nd * nd
        val tint = shape.pow(0.65f) * pingEnv[p] * 0.95f
        if (tint > best) best = tint
      }
    }
    return best
  }

  override fun onDraw(canvas: Canvas) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return

    computeGeometry(w, h, projOut)
    val cx = projOut[0]
    val cy = projOut[1]
    val radius = projOut[2]
    val apexY = cy - radius
    val alphaScale = currentAlpha

    ensureGlowShader(cx, cy, radius)
    glowPaint.alpha = (255f * alphaScale).toInt()
    canvas.drawCircle(cx, cy, radius * 1.14f, glowPaint)
    corePaint.alpha = (255f * alphaScale).toInt()
    canvas.drawCircle(cx, cy, radius * 0.995f, corePaint)

    val cosRot = cos(rotationRad)
    val sinRot = sin(rotationRad)
    val tiltZ = 0.24f
    val cosZ = cos(tiltZ)
    val sinZ = sin(tiltZ)
    val pitchX = 0.16f + userPitchOffset
    val cosX = cos(pitchX)
    val sinX = sin(pitchX)

    // Wireframe graticule (12 meridians + 5 upper parallels)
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
            val a = ((34 + (projOut[2] * 62).toInt()).coerceIn(22, 108) * alphaScale).toInt()
            graticulePaint.color = Color.argb(a, gratR, gratG, gratB)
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
            val a = ((28 + (projOut[2] * 56).toInt()).coerceIn(20, 96) * alphaScale).toInt()
            graticulePaint.color = Color.argb(a, gratR, gratG, gratB)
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

    // Continental landmass point cloud (monochrome silver; crimson on wave or tap shockwave)
    val waveY = 1.05f - wavePhase * 1.55f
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

      var liftOffset = 0f
      var sizeSwell = 0f
      var bestPingTint = 0f
      if (anyPingActive) {
        for (p in 0 until maxPings) {
          if (!pingActive[p]) continue
          val dot = lx * pingX[p] + ly * pingY[p] + lz * pingZ[p]
          if (dot < pingMinDot[p] || dot > pingMaxDot[p]) continue
          val angle = acos(dot.coerceIn(-1f, 1f))
          val d = abs(angle - pingTheta[p])
          val pw = pingWidth[p]
          if (d < pw) {
            val nd = d / pw
            val shape = 1f - nd * nd
            val env = pingEnv[p]
            liftOffset += 0.065f * shape * env
            sizeSwell += shape * 0.85f * env
            val tint = shape.pow(0.65f) * env * 0.95f
            if (tint > bestPingTint) bestPingTint = tint
          }
        }
      }

      val scaleL = 1f + liftOffset
      project(
        lx * scaleL,
        ly * scaleL,
        lz * scaleL,
        cosRot,
        sinRot,
        cosZ,
        sinZ,
        cosX,
        sinX,
        cx,
        cy,
        radius,
      )
      val pz = projOut[2]
      if (pz <= 0.05f) continue
      val sx = projOut[0]
      val sy = projOut[1]
      if (sy > h + 28f || sy < apexY - 40f) continue

      val waveBoost = (1f - (abs(projOut[3] - waveY) / 0.18f).coerceIn(0f, 1f))
      val crimsonBoost = max(waveBoost, bestPingTint)
      val alpha = (((78f + pz * 135f + crimsonBoost * 85f).coerceIn(40f, 255f)) * alphaScale).toInt()
      landPaint.color = if (crimsonBoost <= 0.02f) {
        Color.argb(alpha, 203, 213, 225)
      } else {
        val baseT = (crimsonBoost / 0.65f).coerceIn(0f, 1f)
        val r0 = 203f + (waveColorR - 203f) * baseT
        val g0 = 213f + (waveColorG - 213f) * baseT
        val b0 = 225f + (waveColorB - 225f) * baseT
        val crestT = if (crimsonBoost > 0.65f) ((crimsonBoost - 0.65f) / 0.35f).coerceIn(0f, 1f) else 0f
        val r = (r0 + (waveCrestR - r0) * crestT).toInt().coerceIn(0, 255)
        val g = (g0 + (waveCrestG - g0) * crestT).toInt().coerceIn(0, 255)
        val b = (b0 + (waveCrestB - b0) * crestT).toInt().coerceIn(0, 255)
        Color.argb(alpha, r, g, b)
      }
      val dotR = 1.35f + pz * 1.15f + waveBoost * 1.15f + sizeSwell
      canvas.drawCircle(sx, sy, dotR, landPaint)
    }

    // Hub beacon nodes
    for (i in hubX.indices) {
      val hx = hubX[i]
      val hy = hubY[i]
      val hz = hubZ[i]
      project(hx, hy, hz, cosRot, sinRot, cosZ, sinZ, cosX, sinX, cx, cy, radius)
      if (projOut[2] > 0.08f && projOut[1] <= h + 20f && projOut[1] >= apexY - 20f) {
        val hubPing = if (anyPingActive) pingTintAt(hx, hy, hz) else 0f
        if (abs(projOut[3] - waveY) < 0.18f || hubPing > 0.12f) {
          pulsePaint.color = Color.argb((125 * alphaScale).toInt(), waveColorR.toInt(), waveColorG.toInt(), waveColorB.toInt())
          canvas.drawCircle(projOut[0], projOut[1], 7.5f, pulsePaint)
          pulsePaint.color = Color.argb((250 * alphaScale).toInt(), waveCrestR.toInt(), waveCrestG.toInt(), waveCrestB.toInt())
          canvas.drawCircle(projOut[0], projOut[1], 2.8f, pulsePaint)
        } else {
          pulsePaint.color = Color.argb((72 * alphaScale).toInt(), 203, 213, 225)
          canvas.drawCircle(projOut[0], projOut[1], 6.5f, pulsePaint)
          pulsePaint.color = Color.argb((235 * alphaScale).toInt(), 248, 250, 252)
          canvas.drawCircle(projOut[0], projOut[1], 2.5f, pulsePaint)
        }
      }
    }

    // Planetary rim
    rimPaint.color = Color.argb((135 * alphaScale).toInt(), 203, 213, 225)
    canvas.drawCircle(cx, cy, radius, rimPaint)
  }

  private fun isApproxLand(lat: Float, lon: Float): Boolean {
    return (lat in 24f..68f && lon in -132f..-60f) ||
      (lat in 8f..24f && lon in -106f..-78f) ||
      (lat in -54f..12f && lon in -80f..-35f) ||
      (lat in 36f..70f && lon in -10f..45f) ||
      (lat in -35f..36f && lon in -18f..51f) ||
      (lat in 8f..72f && lon in 45f..145f) ||
      (lat in -10f..22f && lon in 95f..140f) ||
      (lat in -40f..-11f && lon in 113f..154f) ||
      (lat in 60f..82f && lon in -54f..-18f)
  }
}

@Composable
fun InteractiveWireframeGlobe(
  modifier: Modifier = Modifier,
  controller: GlobeController? = null,
) {
  val context = LocalContext.current
  val globeView = remember {
    NativeHomeEarthView(context).apply {
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )
    }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    globeView.startLoop()
  }

  LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
    globeView.stopLoop()
  }

  DisposableEffect(globeView, controller) {
    controller?.attach(globeView)
    onDispose {
      globeView.stopLoop()
      controller?.detach()
    }
  }

  AndroidView(
    factory = { globeView },
    modifier = modifier.fillMaxSize(),
  )
}
