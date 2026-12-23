package com.nexwork.edith.wallpaper

import android.view.Display
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WallpaperWakeInvariantTest {

  private fun resolveMainFile(relativeFromMain: String): File {
    val direct = File("src/main/$relativeFromMain")
    if (direct.exists()) return direct
    val fromRoot = File("app/src/main/$relativeFromMain")
    if (fromRoot.exists()) return fromRoot
    error("Could not locate src/main/$relativeFromMain from ${File(".").absolutePath}")
  }

  private fun stripComments(source: String): String {
    val noBlock = source.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
    return noBlock.lines().joinToString("\n") { line ->
      val idx = line.indexOf("//")
      if (idx >= 0) line.substring(0, idx) else line
    }
  }

  @Test
  fun powerGateBlocksAllNonAwakeDisplayStates() {
    val nonOnStates = listOf(
      Display.STATE_UNKNOWN,
      Display.STATE_OFF,
      Display.STATE_DOZE,
      Display.STATE_DOZE_SUSPEND,
    )
    for (state in nonOnStates) {
      assertFalse(
        "Expected displayState=$state to block rendering",
        WallpaperPowerGate.shouldRender(
          destroyed = false,
          visible = true,
          surfaceReady = true,
          isPreview = false,
          isInteractive = true,
          displayState = state,
        ),
      )
    }

    assertFalse(
      "Expected non-interactive power state to block rendering",
      WallpaperPowerGate.shouldRender(
        destroyed = false,
        visible = true,
        surfaceReady = true,
        isPreview = false,
        isInteractive = false,
        displayState = Display.STATE_ON,
      ),
    )
    assertFalse(
      "Expected invisible engine to block rendering",
      WallpaperPowerGate.shouldRender(
        destroyed = false,
        visible = false,
        surfaceReady = true,
        isPreview = false,
        isInteractive = true,
        displayState = Display.STATE_ON,
      ),
    )
    assertFalse(
      "Expected unready surface to block rendering",
      WallpaperPowerGate.shouldRender(
        destroyed = false,
        visible = true,
        surfaceReady = false,
        isPreview = false,
        isInteractive = true,
        displayState = Display.STATE_ON,
      ),
    )
    assertFalse(
      "Expected destroyed engine to block rendering",
      WallpaperPowerGate.shouldRender(
        destroyed = true,
        visible = true,
        surfaceReady = true,
        isPreview = false,
        isInteractive = true,
        displayState = Display.STATE_ON,
      ),
    )
  }

  @Test
  fun powerGateAllowsOnlyFullyAwakeOrPreview() {
    assertTrue(
      WallpaperPowerGate.shouldRender(
        destroyed = false,
        visible = true,
        surfaceReady = true,
        isPreview = false,
        isInteractive = true,
        displayState = Display.STATE_ON,
      ),
    )
    assertTrue(
      WallpaperPowerGate.shouldRender(
        destroyed = false,
        visible = true,
        surfaceReady = true,
        isPreview = true,
        isInteractive = false,
        displayState = Display.STATE_OFF,
      ),
    )
    assertFalse(
      WallpaperPowerGate.shouldRender(
        destroyed = true,
        visible = true,
        surfaceReady = true,
        isPreview = true,
        isInteractive = true,
        displayState = Display.STATE_ON,
      ),
    )
  }

  @Test
  fun manifestIsolatesWallpaperProcessAndForbidsAccessibility() {
    val manifest = resolveMainFile("AndroidManifest.xml").readText()
    assertFalse(
      "BIND_ACCESSIBILITY_SERVICE is strictly forbidden in AndroidManifest.xml",
      manifest.contains("BIND_ACCESSIBILITY_SERVICE"),
    )

    val serviceRegex = Regex(
      "<service[^>]*android:name=\"\\.wallpaper\\.EdithEarthWallpaperService\"[\\s\\S]*?</service>",
    )
    val serviceBlock = serviceRegex.find(manifest)?.value
    assertTrue("EdithEarthWallpaperService declaration must exist in AndroidManifest.xml", serviceBlock != null)
    assertTrue(
      "EdithEarthWallpaperService must run in isolated :wallpaper process",
      serviceBlock!!.contains("android:process=\":wallpaper\""),
    )
  }

  @Test
  fun wallpaperServiceForbidsHardwareCanvasVirtualDisplayWebViewAndMainThreadRender() {
    val code = stripComments(
      resolveMainFile("java/com/nexwork/edith/wallpaper/EdithEarthWallpaperService.kt").readText(),
    )
    val forbidden = listOf(
      "lockHardwareCanvas",
      "VirtualDisplay",
      "Presentation",
      "WebView",
      "Choreographer",
      "Looper.getMainLooper",
    )
    for (token in forbidden) {
      assertFalse(
        "EdithEarthWallpaperService.kt must not use forbidden token '$token'",
        code.contains(token),
      )
    }
    assertTrue("EdithEarthWallpaperService.kt must render on a dedicated HandlerThread", code.contains("HandlerThread"))
    assertTrue("EdithEarthWallpaperService.kt must use software lockCanvas()", code.contains("lockCanvas()"))
  }

  @Test
  fun mainScreenDefersPackageRefreshWhenPaused() {
    val code = stripComments(
      resolveMainFile("java/com/nexwork/edith/ui/main/MainScreen.kt").readText(),
    )
    val receiverIdx = code.indexOf("val packageReceiver = object : BroadcastReceiver()")
    assertTrue("packageReceiver must exist in MainScreen.kt", receiverIdx >= 0)
    val snippet = code.substring(receiverIdx, (receiverIdx + 400).coerceAtMost(code.length))
    assertTrue(
      "packageReceiver must guard refreshLauncherData behind `if (!currentIsResumed) return`",
      snippet.contains("if (!currentIsResumed) return") && snippet.contains("refreshLauncherData"),
    )
  }
}
