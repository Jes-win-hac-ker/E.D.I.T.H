package com.nexwork.edith.wallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.SurfaceHolder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Native hardware-accelerated Stark-HUD 3D Wireframe Earth Live Wallpaper.
 *
 * Aligns the Earth horizon apex to the exact 54% screen-height anchor used by E.D.I.T.H's home
 * screen so unlocking flows seamlessly from lockscreen into the launcher. Pauses its Choreographer
 * loop completely when invisible for zero background battery draw.
 */
class EdithEarthWallpaperService : WallpaperService() {

  override fun onCreateEngine(): Engine = EarthEngine()

  private inner class EarthEngine : Engine(), Choreographer.FrameCallback {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var visible = false
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var lastFrameNanos = 0L
    private var rotationRad = 0f
    private var wavePhase = 0f

    // Fibonacci sphere points for crisp Stark-HUD planetary telemetry nodes
    private val nodeCount = 260
    private val nodeX = FloatArray(nodeCount)
    private val nodeY = FloatArray(nodeCount)
    private val nodeZ = FloatArray(nodeCount)

    private val bgPaint = Paint().apply {
      color = Color.parseColor("#0B0D12")
      style = Paint.Style.FILL
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val graticulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 1.6f
      color = Color.argb(68, 226, 232, 240)
    }
    private val horizonArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2.4f
      color = Color.argb(185, 248, 250, 252)
    }
    private val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = 2.2f
      color = Color.argb(115, 203, 213, 225)
    }

    init {
      val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()
      for (i in 0 until nodeCount) {
        val y = 1f - (i.toFloat() / (nodeCount - 1)) * 2f
        val r = sqrt((1f - y * y).coerceAtLeast(0f))
        val theta = goldenAngle * i
        nodeX[i] = cos(theta) * r
        nodeY[i] = y
        nodeZ[i] = sin(theta) * r
      }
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

    override fun doFrame(frameTimeNanos: Long) {
      if (!visible) return
      val dt = if (lastFrameNanos == 0L) {
        0.016f
      } else {
        ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
      }
      lastFrameNanos = frameTimeNanos
      rotationRad = (rotationRad + dt * 0.18f) % (2f * PI.toFloat())
      wavePhase = (wavePhase + dt * 0.42f) % 1f

      drawFrame()
      if (visible) {
        Choreographer.getInstance().postFrameCallback(this)
      }
    }

    private fun rebuildGlowShader() {
      val w = surfaceWidth.toFloat().coerceAtLeast(1f)
      val h = surfaceHeight.toFloat().coerceAtLeast(1f)
      val radius = w * 0.78f
      val cx = w * 0.5f
      val apexY = h * 0.54f
      val cy = apexY + radius
      glowPaint.shader = RadialGradient(
        cx,
        cy,
        radius * 1.18f,
        intArrayOf(
          Color.argb(46, 226, 232, 240),
          Color.argb(20, 148, 163, 184),
          Color.TRANSPARENT,
        ),
        floatArrayOf(0.76f, 0.90f, 1.0f),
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
      val cx = w * 0.5f
      val apexY = h * 0.54f
      val radius = w * 0.78f
      val cy = apexY + radius

      // 1. Deep Stark obsidian void
      canvas.drawRect(0f, 0f, w, h, bgPaint)

      // 2. Subtle atmospheric limb halo behind the horizon dome
      canvas.drawCircle(cx, cy, radius * 1.18f, glowPaint)

      val cosRot = cos(rotationRad)
      val sinRot = sin(rotationRad)
      val tilt = 0.24f
      val cosTilt = cos(tilt)
      val sinTilt = sin(tilt)

      // 3. Longitude meridians (front hemisphere only)
      val meridianSteps = 28
      val meridianCount = 12
      for (m in 0 until meridianCount) {
        val lon = (m.toFloat() / meridianCount) * (2f * PI.toFloat()) + rotationRad
        val cosLon = cos(lon)
        val sinLon = sin(lon)
        var prevValid = false
        var prevX = 0f
        var prevY = 0f
        for (s in 0..meridianSteps) {
          val lat = (-0.5f + s.toFloat() / meridianSteps) * PI.toFloat()
          val cl = cos(lat)
          val x0 = cl * sinLon
          val y0 = sin(lat)
          val z0 = cl * cosLon
          val y1 = y0 * cosTilt - z0 * sinTilt
          val z1 = y0 * sinTilt + z0 * cosTilt
          if (z1 > 0f) {
            val sx = cx + x0 * radius
            val sy = cy - y1 * radius
            if (prevValid && sy <= h + 40f) {
              graticulePaint.alpha = (28 + (z1 * 56).toInt()).coerceIn(18, 92)
              canvas.drawLine(prevX, prevY, sx, sy, graticulePaint)
            }
            prevX = sx
            prevY = sy
            prevValid = true
          } else {
            prevValid = false
          }
        }
      }

      // 4. Latitude parallels (upper visible hemisphere)
      val latBands = intArrayOf(15, 30, 45, 60, 75)
      val lonSteps = 36
      for (deg in latBands) {
        val lat = Math.toRadians(deg.toDouble()).toFloat()
        val cl = cos(lat)
        val sl = sin(lat)
        var prevValid = false
        var prevX = 0f
        var prevY = 0f
        for (s in 0..lonSteps) {
          val lon = (s.toFloat() / lonSteps) * (2f * PI.toFloat()) + rotationRad
          val x0 = cl * sin(lon)
          val y0 = sl
          val z0 = cl * cos(lon)
          val y1 = y0 * cosTilt - z0 * sinTilt
          val z1 = y0 * sinTilt + z0 * cosTilt
          if (z1 > 0f) {
            val sx = cx + x0 * radius
            val sy = cy - y1 * radius
            if (prevValid && sy <= h + 40f) {
              graticulePaint.alpha = (24 + (z1 * 54).toInt()).coerceIn(18, 86)
              canvas.drawLine(prevX, prevY, sx, sy, graticulePaint)
            }
            prevX = sx
            prevY = sy
            prevValid = true
          } else {
            prevValid = false
          }
        }
      }

      // 5. Fibonacci orbital nodes + sweeping radar wave highlight
      val waveY = 1f - wavePhase * 1.45f
      for (i in 0 until nodeCount) {
        val rx = nodeX[i] * cosRot + nodeZ[i] * sinRot
        val rz0 = -nodeX[i] * sinRot + nodeZ[i] * cosRot
        val ry = nodeY[i] * cosTilt - rz0 * sinTilt
        val rz = nodeY[i] * sinTilt + rz0 * cosTilt
        if (rz <= 0.04f) continue
        val sx = cx + rx * radius
        val sy = cy - ry * radius
        if (sy > h + 16f || sy < apexY - 20f) continue

        val waveDist = kotlin.math.abs(ry - waveY)
        val waveBoost = (1f - (waveDist / 0.18f).coerceIn(0f, 1f))
        val alpha = ((55f + rz * 130f + waveBoost * 70f).toInt()).coerceIn(30, 255)
        nodePaint.color = Color.argb(alpha, 248, 250, 252)
        val dotR = 2.0f + rz * 1.8f + waveBoost * 1.6f
        canvas.drawCircle(sx, sy, dotR, nodePaint)
      }

      // 6. Crisp planetary limb & orbital crown arc
      canvas.drawCircle(cx, cy, radius, rimPaint)
      canvas.drawCircle(cx, cy, radius + 14f, horizonArcPaint.apply { alpha = 42 })
    }
  }
}
