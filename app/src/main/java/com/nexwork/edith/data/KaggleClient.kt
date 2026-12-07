package com.nexwork.edith.data

import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request

data class AcceleratorQuota(
  val label: String,
  val usedHours: Double,
  val limitHours: Double,
) {
  val remainingHours: Double get() = (limitHours - usedHours).coerceAtLeast(0.0)
  val usedFraction: Float get() = if (limitHours > 0.0) (usedHours / limitHours).toFloat().coerceIn(0f, 1f) else 0f
}

enum class KaggleJobState(val badge: String) {
  RUNNING("RUN"),
  QUEUED("QUEUE"),
  ERROR("ERR"),
  COMPLETE("DONE"),
  UNKNOWN("IDLE"),
}

data class KaggleJobItem(
  val ref: String,
  val title: String,
  val accelerator: String, // GPU, TPU, CPU
  val state: KaggleJobState,
  val lastRunTime: String,
  val failureMessage: String = "",
) {
  val webUrl: String get() = "https://www.kaggle.com/code/$ref"
}

data class KaggleDashboardSnapshot(
  val configured: Boolean = false,
  val username: String = "",
  val gpuQuota: AcceleratorQuota? = null,
  val tpuQuota: AcceleratorQuota? = null,
  val quotaUnavailableNote: String? = null,
  val jobs: List<KaggleJobItem> = emptyList(),
  val lastUpdatedMs: Long = 0L,
  val error: String? = null,
)

/**
 * Lightweight Kaggle REST v1 client for fetching user notebooks/sessions and accelerator quota.
 */
class KaggleClient(
  private val httpClient: OkHttpClient = defaultHttpClient(),
) {

  suspend fun fetchDashboard(creds: KaggleCredentials): KaggleDashboardSnapshot = withContext(Dispatchers.IO) {
    val authHeader = buildAuthHeader(creds)
    val listResult = runCatching {
      val listJson = getText(buildKernelsListUrl(creds.username), authHeader)
      parseKernelsListJson(listJson)
    }

    if (listResult.isFailure) {
      val msg = listResult.exceptionOrNull()?.message ?: "Kaggle request failed"
      return@withContext KaggleDashboardSnapshot(
        configured = true,
        username = creds.username,
        lastUpdatedMs = System.currentTimeMillis(),
        error = msg,
      )
    }

    val rawJobs = listResult.getOrDefault(emptyList())
    // Query live run status for the top 6 most recent kernels so running/queued states are up-to-date.
    val enrichedJobs = rawJobs.mapIndexed { idx, job ->
      if (idx >= 6 || !job.ref.contains('/')) {
        job
      } else {
        val parts = job.ref.split('/', limit = 2)
        val statusUrl = "$API_BASE/kernels/status?userName=${enc(parts[0])}&kernelSlug=${enc(parts[1])}"
        val statusRes = runCatching { getText(statusUrl, authHeader) }.getOrNull()
        if (statusRes != null) applyKernelStatus(job, statusRes) else job
      }
    }.sortedWith(
      compareBy<KaggleJobItem>(
        { stateSortPriority(it.state) },
        { it.title.lowercase() },
      )
    )

    // Attempt Kaggle accelerator quota lookup if exposed to API-key auth; degrade gracefully if not.
    val (gpuQuota, tpuQuota, quotaNote) = fetchAcceleratorQuotas(authHeader)

    KaggleDashboardSnapshot(
      configured = true,
      username = creds.username,
      gpuQuota = gpuQuota,
      tpuQuota = tpuQuota,
      quotaUnavailableNote = quotaNote,
      jobs = enrichedJobs,
      lastUpdatedMs = System.currentTimeMillis(),
      error = null,
    )
  }

  private fun fetchAcceleratorQuotas(authHeader: String): Triple<AcceleratorQuota?, AcceleratorQuota?, String?> {
    val body = runCatching { getText("$API_BASE/users/quota", authHeader) }.getOrNull()
      ?: runCatching { getText("$API_BASE/accelerators/quota", authHeader) }.getOrNull()
    if (body.isNullOrBlank()) {
      return Triple(null, null, "Quota API requires web session; showing live GPU/TPU jobs")
    }
    return parseQuotaJson(body) ?: Triple(null, null, "Quota format unrecognized; showing live jobs")
  }

  private fun getText(url: String, authHeader: String): String {
    val req = Request.Builder()
      .url(url)
      .header("Authorization", authHeader)
      .header("Accept", "application/json")
      .header("Cache-Control", "no-cache")
      .get()
      .build()
    httpClient.newCall(req).execute().use { resp ->
      val body = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IOException("Kaggle HTTP ${resp.code}")
      }
      return body
    }
  }

  companion object {
    private const val API_BASE = "https://www.kaggle.com/api/v1"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(15, TimeUnit.SECONDS)
      .callTimeout(20, TimeUnit.SECONDS)
      .build()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    internal fun buildAuthHeader(creds: KaggleCredentials): String {
      val cleanKey = creds.key.trim()
      return if (cleanKey.startsWith("KGAT_")) {
        "Bearer $cleanKey"
      } else {
        Credentials.basic(creds.username.trim(), cleanKey)
      }
    }

    internal fun buildKernelsListUrl(username: String): String {
      return "$API_BASE/kernels/list?user=${enc(username.trim())}&sortBy=dateRun&pageSize=12"
    }

    private fun stateSortPriority(state: KaggleJobState): Int = when (state) {
      KaggleJobState.RUNNING -> 0
      KaggleJobState.QUEUED -> 1
      KaggleJobState.ERROR -> 2
      KaggleJobState.COMPLETE -> 3
      KaggleJobState.UNKNOWN -> 4
    }

    fun parseKernelsListJson(rawJson: String): List<KaggleJobItem> {
      val trimmed = rawJson.trim()
      if (trimmed.isEmpty()) return emptyList()
      val arr: JsonArray = json.parseToJsonElement(trimmed).jsonArray
      return arr.mapNotNull { elem ->
        val obj = elem.jsonObject
        val ref = obj["ref"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (ref.isEmpty()) return@mapNotNull null
        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim()
          ?.ifEmpty { null } ?: ref.substringAfter('/')
        val enableGpu = obj["enableGpu"]?.jsonPrimitive?.booleanOrNull == true ||
          obj["hasGpu"]?.jsonPrimitive?.booleanOrNull == true
        val enableTpu = obj["enableTpu"]?.jsonPrimitive?.booleanOrNull == true ||
          obj["hasTpu"]?.jsonPrimitive?.booleanOrNull == true
        val accel = when {
          enableTpu -> "TPU"
          enableGpu -> "GPU"
          else -> "CPU"
        }
        val lastRun = obj["lastRunTime"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val rawStatus = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty()
        KaggleJobItem(
          ref = ref,
          title = title,
          accelerator = accel,
          state = mapJobState(rawStatus),
          lastRunTime = formatShortTimestamp(lastRun),
        )
      }
    }

    fun applyKernelStatus(base: KaggleJobItem, rawStatusJson: String): KaggleJobItem {
      return runCatching {
        val obj: JsonObject = json.parseToJsonElement(rawStatusJson).jsonObject
        val statusStr = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val failMsg = obj["failureMessage"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        base.copy(
          state = mapJobState(statusStr),
          failureMessage = failMsg,
        )
      }.getOrDefault(base)
    }

    fun parseQuotaJson(rawJson: String): Triple<AcceleratorQuota?, AcceleratorQuota?, String?>? {
      return runCatching {
        val obj = json.parseToJsonElement(rawJson).jsonObject
        val gpuObj = obj["gpu"]?.jsonObject ?: obj["gpuQuota"]?.jsonObject
        val tpuObj = obj["tpu"]?.jsonObject ?: obj["tpuQuota"]?.jsonObject
        val gpu = gpuObj?.let {
          val used = it["usedHours"]?.jsonPrimitive?.doubleOrNull
            ?: it["used"]?.jsonPrimitive?.doubleOrNull ?: 0.0
          val limit = it["limitHours"]?.jsonPrimitive?.doubleOrNull
            ?: it["limit"]?.jsonPrimitive?.doubleOrNull ?: 30.0
          AcceleratorQuota("GPU", used, limit)
        }
        val tpu = tpuObj?.let {
          val used = it["usedHours"]?.jsonPrimitive?.doubleOrNull
            ?: it["used"]?.jsonPrimitive?.doubleOrNull ?: 0.0
          val limit = it["limitHours"]?.jsonPrimitive?.doubleOrNull
            ?: it["limit"]?.jsonPrimitive?.doubleOrNull ?: 20.0
          AcceleratorQuota("TPU", used, limit)
        }
        if (gpu == null && tpu == null) null else Triple(gpu, tpu, null)
      }.getOrNull()
    }

    internal fun mapJobState(raw: String): KaggleJobState {
      return when (raw.trim().lowercase()) {
        "running" -> KaggleJobState.RUNNING
        "queued", "pending" -> KaggleJobState.QUEUED
        "error", "failed" -> KaggleJobState.ERROR
        "complete", "completed", "cancelacknowledged" -> KaggleJobState.COMPLETE
        else -> KaggleJobState.UNKNOWN
      }
    }

    private fun formatShortTimestamp(iso: String): String {
      if (iso.isEmpty()) return ""
      // e.g. "2026-12-07T04:15:00Z" -> "12-07 04:15"
      return if (iso.length >= 16 && iso[10] == 'T') {
        "${iso.substring(5, 10)} ${iso.substring(11, 16)}"
      } else {
        iso.take(16)
      }
    }
  }
}
