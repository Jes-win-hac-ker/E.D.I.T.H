package com.nexwork.edith.wallpaper

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import android.view.View
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.nexwork.edith.data.LauncherRepository
import com.nexwork.edith.theme.toGlobePalette

/**
 * Option B — True Three.js WebGL Live Wallpaper rendering the exact `globe/index.html` scene
 * onto the lockscreen/home wallpaper surface via a hardware-backed [VirtualDisplay] + [Presentation].
 *
 * Syncs automatically with E.D.I.T.H's active launcher accent preset and pauses WebView JS/WebGL
 * rendering whenever the wallpaper surface is hidden.
 */
class EdithEarthWallpaperService : WallpaperService() {

  override fun onCreateEngine(): Engine = ThreeJsEarthEngine()

  private inner class ThreeJsEarthEngine : Engine() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var webView: WebView? = null
    private var pageLoaded = false
    private var isVisible = false
    private var currentWidth = 0
    private var currentHeight = 0

    override fun onCreate(surfaceHolder: SurfaceHolder) {
      super.onCreate(surfaceHolder)
      setTouchEventsEnabled(false)
    }

    override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
      super.onSurfaceChanged(holder, format, width, height)
      if (width <= 0 || height <= 0) return
      if (width == currentWidth && height == currentHeight && presentation != null) {
        return
      }
      currentWidth = width
      currentHeight = height
      mainHandler.post {
        teardownRenderer()
        setupRenderer(holder, width, height)
      }
    }

    override fun onVisibilityChanged(visible: Boolean) {
      super.onVisibilityChanged(visible)
      isVisible = visible
      mainHandler.post {
        val wv = webView ?: return@post
        if (visible) {
          wv.onResume()
          if (pageLoaded) syncGlobeThemeAndLocation(wv)
        } else {
          wv.onPause()
        }
      }
    }

    override fun onSurfaceDestroyed(holder: SurfaceHolder) {
      isVisible = false
      mainHandler.post { teardownRenderer() }
      super.onSurfaceDestroyed(holder)
    }

    override fun onDestroy() {
      isVisible = false
      mainHandler.post { teardownRenderer() }
      super.onDestroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupRenderer(holder: SurfaceHolder, width: Int, height: Int) {
      val surface = holder.surface
      if (surface == null || !surface.isValid) return

      val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
      val dpi = resources.displayMetrics.densityDpi.coerceAtLeast(160)
      val vd = runCatching {
        dm.createVirtualDisplay(
          "edith_orbital_earth_wallpaper",
          width,
          height,
          dpi,
          surface,
          DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
      }.getOrNull() ?: return
      virtualDisplay = vd

      val pres = object : Presentation(this@EdithEarthWallpaperService, vd.display) {}
      val wv = WebView(pres.context).apply {
        layoutParams = ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(Color.parseColor("#0B0D12"))
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        isClickable = false
        isFocusable = false
        settings.apply {
          javaScriptEnabled = true
          domStorageEnabled = true
          allowFileAccess = true
          allowContentAccess = true
          @Suppress("DEPRECATION")
          allowFileAccessFromFileURLs = true
          @Suppress("DEPRECATION")
          allowUniversalAccessFromFileURLs = true
          cacheMode = WebSettings.LOAD_DEFAULT
        }
        webViewClient = object : WebViewClient() {
          override fun onPageFinished(view: WebView?, url: String?) {
            pageLoaded = true
            if (view != null) {
              syncGlobeThemeAndLocation(view)
              if (!isVisible) view.onPause()
            }
          }
        }
      }

      pres.setContentView(
        wv,
        ViewGroup.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.MATCH_PARENT,
        ),
      )
      presentation = pres
      webView = wv
      pageLoaded = false

      runCatching { pres.show() }
      wv.loadUrl("file:///android_asset/globe/index.html")
      if (isVisible) wv.onResume() else wv.onPause()
    }

    private fun syncGlobeThemeAndLocation(wv: WebView) {
      val settings = runCatching {
        LauncherRepository(applicationContext).getLauncherSettings()
      }.getOrNull()
      val palette = settings?.accentPreset?.toGlobePalette()

      val (lat, lon) = resolveLastKnownLocation()
      val script = buildString {
        append("if(window.setUserLocation) window.setUserLocation($lat, $lon);")
        append("if(window.finishStartupAnimation) window.finishStartupAnimation();")
        if (palette != null) {
          append(
            "if(window.setHudAccentColor) window.setHudAccentColor(" +
              "${palette.accentHex}, ${palette.waveR}, ${palette.waveG}, ${palette.waveB}, ${palette.graticuleHex});",
          )
        }
      }
      wv.evaluateJavascript(script, null)
    }

    private fun resolveLastKnownLocation(): Pair<Double, Double> {
      val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
      val lastKnown = try {
        lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
          ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
          ?: lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
      } catch (_: SecurityException) {
        null
      }
      return (lastKnown?.latitude ?: 10.516) to (lastKnown?.longitude ?: 76.2157)
    }

    private fun teardownRenderer() {
      pageLoaded = false
      webView?.let { wv ->
        runCatching {
          wv.onPause()
          wv.loadUrl("about:blank")
          wv.destroy()
        }
      }
      webView = null
      presentation?.let { pres ->
        runCatching { pres.dismiss() }
      }
      presentation = null
      virtualDisplay?.let { vd ->
        runCatching { vd.release() }
      }
      virtualDisplay = null
      currentWidth = 0
      currentHeight = 0
    }
  }
}
