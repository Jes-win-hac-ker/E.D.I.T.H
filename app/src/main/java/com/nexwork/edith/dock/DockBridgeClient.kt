package com.nexwork.edith.dock

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

@Serializable
data class DockMediaInfo(
  val status: String = "Stopped",
  val title: String = "",
  val artist: String = "",
  val album: String = "",
  val trackNumber: Int = 0,
  val positionSecs: Double = 0.0,
  val lengthSecs: Double = 0.0,
  val canSeek: Boolean = false,
  val isAd: Boolean = false,
)

@Serializable
data class DockRunCommand(
  val key: String = "",
  val name: String = "",
)

@Serializable
data class DockAntigravityEvent(
  val time: String = "",
  val tag: String = "",
  val summary: String = "",
  val status: String = "",
)

@Serializable
data class DockAntigravityInfo(
  val active: Boolean = false,
  val streaming: Boolean = false,
  val conversationId: String = "",
  val activeSessions: Int = 0,
  val model: String = "",
  val stepIndex: Int = 0,
  val todayTokens: Long = 0L,
  val todayInputTokens: Long = 0L,
  val todayCacheTokens: Long = 0L,
  val todayOutputTokens: Long = 0L,
  val todayCostUsd: Double = 0.0,
  val sessionTokens: Long = 0L,
  val sessionCostUsd: Double = 0.0,
  val events: List<DockAntigravityEvent> = emptyList(),
)

@Serializable
data class DockWorkstationStatus(
  val hostname: String = "",
  val timestampMs: Long = 0L,
  val kdeConnected: Boolean = false,
  val kdeDeviceName: String = "",
  val cpuPercent: Int = 0,
  val cpuHistory: List<Int> = emptyList(),
  val ramHistory: List<Int> = emptyList(),
  val gpuHistory: List<Int> = emptyList(),
  val ramUsedGb: Double? = null,
  val ramTotalGb: Double? = null,
  val gpuPercent: Int? = null,
  val gpuTempC: Int? = null,
  val vramUsedGb: Double? = null,
  val vramTotalGb: Double? = null,
  val batteryPercent: Int? = null,
  val acOnline: Boolean? = null,
  val volumePercent: Int? = null,
  val volumeMuted: Boolean = false,
  val media: DockMediaInfo = DockMediaInfo(),
  val runCommands: List<DockRunCommand> = emptyList(),
  val antigravity: DockAntigravityInfo = DockAntigravityInfo(),
)

@Serializable
data class DockAgentStat(
  val id: String = "",
  val name: String = "",
  val sessions: Int = 0,
  val tokens: Long = 0L,
  val costUsd: Double = 0.0,
  val tokenPercent: Double = 0.0,
  val costPercent: Double = 0.0,
)

@Serializable
data class DockDailyPoint(
  val date: String = "",
  val agyTokens: Long = 0L,
  val ccTokens: Long = 0L,
  val codexTokens: Long = 0L,
  val agyCost: Double = 0.0,
  val ccCost: Double = 0.0,
  val codexCost: Double = 0.0,
)

@Serializable
data class DockAgentAnalytics(
  val totalTokens: Long = 0L,
  val totalCostUsd: Double = 0.0,
  val totalSessions: Int = 0,
  val cachedInputTokens: Long = 0L,
  val uncachedInputTokens: Long = 0L,
  val outputTokens: Long = 0L,
  val cacheSavingsUsd: Double = 0.0,
  val inputCostUsd: Double = 0.0,
  val cacheCostUsd: Double = 0.0,
  val outputCostUsd: Double = 0.0,
  val agents: List<DockAgentStat> = emptyList(),
  val daily: List<DockDailyPoint> = emptyList(),
)

@Serializable
private data class DockActionRequest(
  val action: String,
  val text: String? = null,
  val positionSecs: Double? = null,
  val volumePercent: Int? = null,
)

@Serializable
private data class DockDiscoveryResponse(
  val service: String = "",
  val host: String = "",
  val port: Int = 17190,
  val hostname: String = "",
)

/**
 * Lightweight LAN HTTP + UDP-discovery client for `edith-dock-bridge`.
 * Uses short timeouts so away-from-home Standalone Mode degrades cleanly without blocking.
 */
class DockBridgeClient(context: Context) {
  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
  }
  private val http = OkHttpClient.Builder()
    .connectTimeout(1800L, TimeUnit.MILLISECONDS)
    .readTimeout(1800L, TimeUnit.MILLISECONDS)
    .writeTimeout(1800L, TimeUnit.MILLISECONDS)
    .build()

  private var lastDiscoveryAttemptMs: Long = 0L

  private fun cachedHost(): String = prefs.getString(KEY_HOST, DEFAULT_HOST) ?: DEFAULT_HOST
  private fun cachedPort(): Int = prefs.getInt(KEY_PORT, DEFAULT_PORT)

  private fun saveEndpoint(host: String, port: Int) {
    prefs.edit()
      .putString(KEY_HOST, host)
      .putInt(KEY_PORT, port)
      .apply()
  }

  private fun baseUrl(): String = "http://${cachedHost()}:${cachedPort()}"

  suspend fun fetchStatus(): DockWorkstationStatus? = withContext(Dispatchers.IO) {
    val first = tryFetch(baseUrl())
    if (first != null) return@withContext first

    val now = System.currentTimeMillis()
    if (now - lastDiscoveryAttemptMs >= DISCOVERY_COOLDOWN_MS) {
      lastDiscoveryAttemptMs = now
      val discovered = discoverBridge()
      if (discovered != null && discovered.host.isNotBlank() && discovered.port in 1..65535) {
        saveEndpoint(discovered.host, discovered.port)
        val res = tryFetch("http://${discovered.host}:${discovered.port}")
        if (res != null) return@withContext res
      }
    }

    // Quick localhost fallback for `adb reverse tcp:17190 tcp:17190`.
    tryFetch("http://127.0.0.1:$DEFAULT_PORT")
  }

  private fun tryFetch(rootUrl: String): DockWorkstationStatus? = runCatching {
    val req = Request.Builder()
      .url("$rootUrl/api/status")
      .get()
      .build()
    http.newCall(req).execute().use { resp ->
      if (!resp.isSuccessful) return@use null
      val body = resp.body?.string() ?: return@use null
      json.decodeFromString<DockWorkstationStatus>(body)
    }
  }.getOrNull()

  suspend fun fetchAnalytics(): DockAgentAnalytics? = withContext(Dispatchers.IO) {
    runCatching {
      val req = Request.Builder()
        .url("${baseUrl()}/api/analytics")
        .get()
        .build()
      http.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val body = resp.body?.string() ?: return@use null
        json.decodeFromString<DockAgentAnalytics>(body)
      }
    }.getOrNull()
  }

  suspend fun sendAction(
    action: String,
    text: String? = null,
    positionSecs: Double? = null,
    volumePercent: Int? = null,
  ): Boolean = withContext(Dispatchers.IO) {
    runCatching {
      val payload = json.encodeToString(
        DockActionRequest(
          action = action,
          text = text,
          positionSecs = positionSecs,
          volumePercent = volumePercent,
        ),
      )
      val req = Request.Builder()
        .url("${baseUrl()}/api/action")
        .post(payload.toRequestBody(JSON_MEDIA_TYPE))
        .build()
      http.newCall(req).execute().use { resp -> resp.isSuccessful }
    }.getOrDefault(false)
  }

  private fun discoverBridge(): DockDiscoveryResponse? = runCatching {
    val targets = linkedSetOf<InetAddress>()
    runCatching {
      val ifaces = NetworkInterface.getNetworkInterfaces()
      while (ifaces != null && ifaces.hasMoreElements()) {
        val nif = ifaces.nextElement()
        if (!nif.isUp || nif.isLoopback) continue
        for (addr in nif.interfaceAddresses) {
          val bcast = addr.broadcast
          if (bcast is Inet4Address) {
            targets.add(bcast)
          }
        }
      }
    }
    runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }

    DatagramSocket().use { socket ->
      socket.broadcast = true
      socket.soTimeout = 1200
      val msg = DISCOVERY_PAYLOAD.toByteArray(Charsets.US_ASCII)
      for (target in targets) {
        runCatching {
          val packet = DatagramPacket(msg, msg.size, target, UDP_DISCOVERY_PORT)
          socket.send(packet)
        }
      }
      val buf = ByteArray(1024)
      val reply = DatagramPacket(buf, buf.size)
      socket.receive(reply)
      val raw = String(reply.data, 0, reply.length, Charsets.UTF_8)
      val parsed = json.decodeFromString<DockDiscoveryResponse>(raw)
      if (parsed.service == "edith-dock-bridge") parsed else null
    }
  }.getOrNull()

  companion object {
    private const val PREFS_NAME = "edith_dock_prefs"
    private const val KEY_HOST = "bridge_host"
    private const val KEY_PORT = "bridge_port"
    private const val DEFAULT_HOST = "192.168.220.51"
    private const val DEFAULT_PORT = 17190
    private const val UDP_DISCOVERY_PORT = 17191
    private const val DISCOVERY_PAYLOAD = "EDITH_DOCK_DISCOVER"
    private const val DISCOVERY_COOLDOWN_MS = 3_000L
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
  }
}
