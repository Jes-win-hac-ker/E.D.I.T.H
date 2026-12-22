package com.nexwork.edith.wallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.SurfaceHolder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Option A — Native Hardware-Accelerated 3D Wireframe Earth Live Wallpaper.
 *
 * Renders directly onto the WallpaperService [SurfaceHolder] via `lockHardwareCanvas()` with
 * ZERO [android.hardware.display.VirtualDisplay], ZERO [android.app.Presentation], and ZERO
 * Chromium WebView process—eliminating the Android 15 `DisplayPowerController` / `displayGroupId 0`
 * wake-from-sleep stall while matching E.D.I.T.H's 54% horizon apex, 23.4° axial tilt, continent
 * landmass clusters, 3D SLERP orbital arcs, and pure monochrome surface with Stark Crimson
 * (`#E01432` -> `#FF4D5E`) flaring exclusively as the radar wave passes.
 */
class EdithEarthWallpaperService : WallpaperService() {

  override fun onCreateEngine(): Engine = NativeEarthEngine()

  private inner class NativeEarthEngine : Engine(), Choreographer.FrameCallback {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var visible = false
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var lastFrameNanos = 0L
    private var rotationRad = 0.65f
    private var wavePhase = 0f

    // 3D unit-sphere landmass dots sampled from real continental lat/lon polygons
    private val landX: FloatArray
    private val landY: FloatArray
    private val landZ: FloatArray
    private val landCount: Int

    // Major global hub beacons + 3D SLERP great-circle arcs
    private val hubX: FloatArray
    private val hubY: FloatArray
    private val hubZ: FloatArray
    private val arcPairs = arrayOf(
      intArrayOf(0, 1), // NYC -> London
      intArrayOf(1, 2), // London -> Mumbai
      intArrayOf(2, 3), // Mumbai -> Tokyo
      intArrayOf(3, 4), // Tokyo -> SF
      intArrayOf(4, 0), // SF -> NYC
      intArrayOf(1, 5), // London -> Cape Town
      intArrayOf(2, 6), // Mumbai -> Sydney
      intArrayOf(0, 7), // NYC -> Sao Paulo
    )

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
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.9f
    }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2.0f
    }
    private val reusablePath = Path()

    init {
      val candidates = 1800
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
      setTouchEventsEnabled(false)
    }

    override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
      super.onSurfaceChanged(holder, format, width, height)
      surfaceWidth = width
      surfaceHeight = height
      rebuildGlowShader()
      if (visible) drawFrame()
    }

    override fun onVisibilityChanged(visible: Boolean) {
      this.visible = visible
      if (visible) {
        rebuildGlowShader()
        lastFrameNanos = 0L
        mainHandler.post {
          Choreographer.getInstance().removeFrameCallback(this)
          Choreographer.getInstance().postFrameCallback(this)
        }
      } else {
        mainHandler.post {
          Choreographer.getInstance().removeFrameCallback(this)
        }
      }
    }

    override fun onSurfaceDestroyed(holder: SurfaceHolder) {
      visible = false
      mainHandler.post {
        Choreographer.getInstance().removeFrameCallback(this)
      }
      super.onSurfaceDestroyed(holder)
    }

    override fun onDestroy() {
      visible = false
      mainHandler.post {
        Choreographer.getInstance().removeFrameCallback(this)
      }
      super.onDestroy()
    }

    override fun doFrame(frameTimeNanos: Long) {
      if (!visible) return
      val dt = if (lastFrameNanos == 0L) {
        0.016f
      } else {
        ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
      }
      lastFrameNanos = frameTimeNanos
      rotationRad = (rotationRad + dt * 0.14f) % (2f * PI.toFloat())
      wavePhase = (wavePhase + dt * 0.28f) % 1f

      drawFrame()
      if (visible) {
        Choreographer.getInstance().postFrameCallback(this)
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
      val holder = surfaceHolder ?: return
      if (surfaceWidth <= 0 || surfaceHeight <= 0) return
      var canvas: Canvas? = null
      try {
        canvas = holder.lockHardwareCanvas()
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

    private fun renderEarth(canvas: Canvas) {
      val w = canvas.width.toFloat()
      val h = canvas.height.toFloat()
      val (cx, cy, radius) = computeGlobeGeometry(w, h)
      val apexY = cy - radius

      // 1. Deep void background + atmospheric limb glow + planetary occluder core
      canvas.drawRect(0f, 0f, w, h, bgPaint)
      canvas.drawCircle(cx, cy, radius * 1.14f, glowPaint)
      canvas.drawCircle(cx, cy, radius * 0.995f, corePaint)

      val cosRot = cos(rotationRad)
      val sinRot = sin(rotationRad)
      // 23.4° axial tilt + subtle forward camera pitch
      val tiltZ = 0.24f
      val cosZ = cos(tiltZ)
      val sinZ = sin(tiltZ)
      val pitchX = 0.16f
      val cosX = cos(pitchX)
      val sinX = sin(pitchX)

      fun project(x: Float, y: Float, z: Float): FloatArray {
        val rx = x * cosRot + z * sinRot
        val rz0 = -x * sinRot + z * cosRot
        val tx = rx * cosZ - y * sinZ
        val ty = rx * sinZ + y * cosZ
        val py = ty * cosX - rz0 * sinX
        val pz = ty * sinX + rz0 * cosX
        return floatArrayOf(cx + tx * radius, cy - py * radius, pz, py)
      }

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
          val p = project(clat * sl, sin(lat), clat * cl)
          if (p[2] > 0.02f && p[1] <= h + 40f) {
            if (prevOk) {
              graticulePaint.color = Color.argb((34 + (p[2] * 62).toInt()).coerceIn(22, 108), 100, 116, 139)
              canvas.drawLine(px, py, p[0], p[1], graticulePaint)
            }
            px = p[0]
            py = p[1]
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
          val p = project(clat * sin(lon), slat, clat * cos(lon))
          if (p[2] > 0.02f && p[1] <= h + 40f) {
            if (prevOk) {
              graticulePaint.color = Color.argb((28 + (p[2] * 56).toInt()).coerceIn(20, 96), 100, 116, 139)
              canvas.drawLine(px, py, p[0], p[1], graticulePaint)
            }
            px = p[0]
            py = p[1]
            prevOk = true
          } else {
            prevOk = false
          }
        }
      }

      // 3. Continental landmass point cloud (monochrome silver; crimson exclusively on wave pass)
      val waveY = 1.05f - wavePhase * 1.55f
      for (i in 0 until landCount) {
        val p = project(landX[i], landY[i], landZ[i])
        val pz = p[2]
        if (pz <= 0.05f) continue
        val sx = p[0]
        val sy = p[1]
        if (sy > h + 16f || sy < apexY - 24f) continue

        val waveBoost = (1f - (abs(p[3] - waveY) / 0.18f).coerceIn(0f, 1f))
        val alpha = ((78f + pz * 135f + waveBoost * 85f).toInt()).coerceIn(40, 255)
        landPaint.color = if (waveBoost <= 0.02f) {
          Color.argb(alpha, 203, 213, 225)
        } else {
          // Linearly blend monochrome silver (203, 213, 225) -> Stark Crimson #E01432 (224, 20, 50)
          // and push crest toward AA Crimson Bright #FF4D5E (255, 77, 94) above 0.65f.
          val baseT = (waveBoost / 0.65f).coerceIn(0f, 1f)
          val r0 = (203f + (224f - 203f) * baseT)
          val g0 = (213f + (20f - 213f) * baseT)
          val b0 = (225f + (50f - 225f) * baseT)
          val crestT = if (waveBoost > 0.65f) ((waveBoost - 0.65f) / 0.35f).coerceIn(0f, 1f) else 0f
          val r = (r0 + (255f - r0) * crestT).toInt().coerceIn(0, 255)
          val g = (g0 + (77f - g0) * crestT).toInt().coerceIn(0, 255)
          val b = (b0 + (94f - b0) * crestT).toInt().coerceIn(0, 255)
          Color.argb(alpha, r, g, b)
        }
        val dotR = 1.8f + pz * 1.5f + waveBoost * 1.4f
        canvas.drawCircle(sx, sy, dotR, landPaint)
      }

      // 4. 3D SLERP great-circle arcs + travelling telemetry pulses
      val arcSegs = 20
      for (idx in arcPairs.indices) {
        val a = arcPairs[idx][0]
        val b = arcPairs[idx][1]
        val ax = hubX[a]; val ay = hubY[a]; val az = hubZ[a]
        val bx = hubX[b]; val by = hubY[b]; val bz = hubZ[b]
        val dot = (ax * bx + ay * by + az * bz).coerceIn(-0.999f, 0.999f)
        val omega = acos(dot)
        val sinOmega = sin(omega).coerceAtLeast(0.001f)

        reusablePath.reset()
        var started = false
        var pulseX = 0f
        var pulseY = 0f
        var pulseSphereY = 0f
        var pulseVisible = false
        val pulseT = (wavePhase + idx * 0.13f) % 1f
        val pulseSeg = (pulseT * arcSegs).toInt().coerceIn(0, arcSegs)

        for (s in 0..arcSegs) {
          val t = s.toFloat() / arcSegs
          val w0 = sin((1f - t) * omega) / sinOmega
          val w1 = sin(t * omega) / sinOmega
          val alt = 1f + sin(t * PI.toFloat()) * 0.14f
          val p = project((ax * w0 + bx * w1) * alt, (ay * w0 + by * w1) * alt, (az * w0 + bz * w1) * alt)
          if (p[2] > 0.04f && p[1] <= h + 40f) {
            if (!started) {
              reusablePath.moveTo(p[0], p[1])
              started = true
            } else {
              reusablePath.lineTo(p[0], p[1])
            }
            if (s == pulseSeg) {
              pulseX = p[0]
              pulseY = p[1]
              pulseSphereY = p[3]
              pulseVisible = true
            }
          } else {
            started = false
          }
        }
        arcPaint.color = Color.argb(95, 148, 163, 184)
        canvas.drawPath(reusablePath, arcPaint)
        if (pulseVisible) {
          if (abs(pulseSphereY - waveY) < 0.18f) {
            pulsePaint.color = Color.argb(120, 224, 20, 50)
            canvas.drawCircle(pulseX, pulseY, 5.8f, pulsePaint)
            pulsePaint.color = Color.argb(250, 255, 77, 94)
            canvas.drawCircle(pulseX, pulseY, 3.2f, pulsePaint)
          } else {
            pulsePaint.color = Color.argb(235, 248, 250, 252)
            canvas.drawCircle(pulseX, pulseY, 3.2f, pulsePaint)
          }
        }
      }

      // 5. Hub beacon nodes (monochrome resting; Stark Crimson flash when wave crosses)
      for (i in hubX.indices) {
        val p = project(hubX[i], hubY[i], hubZ[i])
        if (p[2] > 0.08f && p[1] <= h + 20f && p[1] >= apexY - 20f) {
          if (abs(p[3] - waveY) < 0.18f) {
            pulsePaint.color = Color.argb(125, 224, 20, 50)
            canvas.drawCircle(p[0], p[1], 7.5f, pulsePaint)
            pulsePaint.color = Color.argb(250, 255, 77, 94)
            canvas.drawCircle(p[0], p[1], 2.8f, pulsePaint)
          } else {
            pulsePaint.color = Color.argb(72, 203, 213, 225)
            canvas.drawCircle(p[0], p[1], 6.5f, pulsePaint)
            pulsePaint.color = Color.argb(235, 248, 250, 252)
            canvas.drawCircle(p[0], p[1], 2.5f, pulsePaint)
          }
        }
      }

      // 6. Planetary rim (monochrome silver)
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
