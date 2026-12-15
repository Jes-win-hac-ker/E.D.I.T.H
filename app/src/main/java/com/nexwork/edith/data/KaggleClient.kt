package com.nexwork.edith.data

import androidx.compose.runtime.Immutable
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

@Immutable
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

@Immutable
data class KaggleJobItem(
  val ref: String,
  val title: String,
  val accelerator: String, // GPU, TPU, CPU, SCORE
  val state: KaggleJobState,
  val lastRunTime: String,
  val failureMessage: String = "",
  val customWebUrl: String = "",
) {
  val webUrl: String get() = customWebUrl.ifEmpty { "https://www.kaggle.com/code/$ref" }
}

@Immutable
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
    coroutineScope {
      val authHeader = buildAuthHeader(creds)
      val listDeferred = async {
        runCatching {
          val listJson = getText(buildKernelsListUrl(creds.username), authHeader)
          parseKernelsListJson(listJson)
        }
      }
      val submissionsDeferred = async {
        runCatching { fetchCompetitionSubmissions(authHeader) }.getOrDefault(emptyList())
      }
      val quotaDeferred = async {
        fetchAcceleratorQuotas(authHeader)
      }

      val listResult = listDeferred.await()
      if (listResult.isFailure) {
        val msg = listResult.exceptionOrNull()?.message ?: "Kaggle request failed"
        val (gpuQuota, tpuQuota, quotaNote) = quotaDeferred.await()
        return@coroutineScope KaggleDashboardSnapshot(
          configured = true,
          username = creds.username,
          gpuQuota = gpuQuota,
          tpuQuota = tpuQuota,
          quotaUnavailableNote = quotaNote,
          jobs = submissionsDeferred.await(),
          lastUpdatedMs = System.currentTimeMillis(),
          error = msg,
        )
      }

      val rawJobs = listResult.getOrDefault(emptyList())
      // Fan out live run status queries for the top 6 most recent kernels in parallel.
      val enrichedJobs = rawJobs.mapIndexed { idx, job ->
        if (idx >= 6 || !job.ref.contains('/')) {
          async { job }
        } else {
          async {
            val parts = job.ref.split('/', limit = 2)
            val statusUrl = "$API_BASE/kernels/status?userName=${enc(parts[0])}&kernelSlug=${enc(parts[1])}"
            val statusRes = runCatching { getText(statusUrl, authHeader) }.getOrNull()
            if (statusRes != null) applyKernelStatus(job, statusRes) else job
          }
        }
      }.awaitAll()

      val submissionJobs = submissionsDeferred.await()
      val (gpuQuota, tpuQuota, quotaNote) = quotaDeferred.await()

      val allJobs = (enrichedJobs + submissionJobs).sortedWith(
        compareBy<KaggleJobItem>(
          { stateSortPriority(it.state) },
          { it.title.lowercase() },
        )
      )

      KaggleDashboardSnapshot(
        configured = true,
        username = creds.username,
        gpuQuota = gpuQuota,
        tpuQuota = tpuQuota,
        quotaUnavailableNote = quotaNote,
        jobs = allJobs,
        lastUpdatedMs = System.currentTimeMillis(),
        error = null,
      )
    }
  }

  private suspend fun fetchCompetitionSubmissions(authHeader: String): List<KaggleJobItem> = coroutineScope {
    val compsJson = getText("$API_BASE/competitions/list?group=entered", authHeader)
    val slugs = parseEnteredCompetitionSlugs(compsJson).take(6)
    slugs.map { slug ->
      async {
        val subJson = runCatching {
          getText("$API_BASE/competitions/submissions/list/${enc(slug)}", authHeader)
        }.getOrNull() ?: return@async emptyList()
        parseCompetitionSubmissionsJson(slug, subJson)
      }
    }.awaitAll().flatten()
  }

  private fun fetchAcceleratorQuotas(authHeader: String): Triple<AcceleratorQuota?, AcceleratorQuota?, String?> {
    val body = runCatching { getText("$API_BASE/kernels/quota", authHeader) }.getOrNull()
      ?: runCatching { getText("$API_BASE/users/quota", authHeader) }.getOrNull()
      ?: runCatching { getText("$API_BASE/accelerators/quota", authHeader) }.getOrNull()
    if (body.isNullOrBlank()) {
      return Triple(null, null, "Quota API unavailable")
    }
    return parseQuotaJson(body) ?: Triple(null, null, "Quota format unrecognized")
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

    fun parseEnteredCompetitionSlugs(rawJson: String): List<String> {
      val trimmed = rawJson.trim()
      if (trimmed.isEmpty()) return emptyList()
      return runCatching {
        json.parseToJsonElement(trimmed).jsonArray.mapNotNull { elem ->
          val obj = elem.jsonObject
          val rawUrl = obj["urlNullable"]?.jsonPrimitive?.contentOrNull
            ?: obj["ref"]?.jsonPrimitive?.contentOrNull
            ?: return@mapNotNull null
          rawUrl.trimEnd('/').substringAfterLast('/').takeIf { it.isNotEmpty() }
        }.distinct()
      }.getOrDefault(emptyList())
    }

    fun parseCompetitionSubmissionsJson(competitionSlug: String, rawJson: String): List<KaggleJobItem> {
      val trimmed = rawJson.trim()
      if (trimmed.isEmpty()) return emptyList()
      return runCatching {
        val arr = json.parseToJsonElement(trimmed).jsonArray
        // Keep all active/scoring submissions plus the single most recent completed/failed one per competition.
        val parsed = arr.mapIndexedNotNull { idx, elem ->
          val obj = elem.jsonObject
          val refId = obj["ref"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
          if (refId.isEmpty()) return@mapIndexedNotNull null
          val statusStr = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty().trim().lowercase()
          val state = when (statusStr) {
            "pending", "running", "scoring" -> KaggleJobState.RUNNING
            "error", "failed" -> KaggleJobState.ERROR
            "complete", "completed" -> KaggleJobState.COMPLETE
            else -> KaggleJobState.UNKNOWN
          }
          if (state != KaggleJobState.RUNNING && idx > 0) return@mapIndexedNotNull null
          val desc = obj["description"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.ifEmpty { null }
            ?: obj["descriptionNullable"]?.jsonPrimitive?.contentOrNull?.trim()?.ifEmpty { null }
            ?: obj["fileName"]?.jsonPrimitive?.contentOrNull?.trim()?.ifEmpty { null }
            ?: "Submission #$refId"
          val date = obj["date"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
          val err = obj["errorDescription"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
          val score = obj["publicScore"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
          val titlePrefix = competitionSlug.replace('-', ' ').uppercase()
          val title = if (score.isNotEmpty()) "$titlePrefix ($score) // $desc" else "$titlePrefix // $desc"
          val rawPath = obj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
          val webUrl = if (rawPath.startsWith("/")) {
            "https://www.kaggle.com$rawPath"
          } else {
            "https://www.kaggle.com/competitions/$competitionSlug/submissions"
          }
          KaggleJobItem(
            ref = "sub/$competitionSlug/$refId",
            title = title,
            accelerator = "SCORE",
            state = state,
            lastRunTime = formatShortTimestamp(date),
            failureMessage = err,
            customWebUrl = webUrl,
          )
        }
        parsed
      }.getOrDefault(emptyList())
    }

    private fun parseDurationHours(obj: JsonObject, durationKey: String, hoursKey: String, altHoursKey: String, defaultHours: Double? = null): Double? {
      obj[hoursKey]?.jsonPrimitive?.doubleOrNull?.let { return it }
      obj[altHoursKey]?.jsonPrimitive?.doubleOrNull?.let { return it }
      val elem = obj[durationKey] ?: return defaultHours
      if (elem is JsonObject) {
        val sec = elem["seconds"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        val nanos = elem["nanos"]?.jsonPrimitive?.doubleOrNull ?: 0.0
        return (sec + nanos / 1_000_000_000.0) / 3600.0
      }
      val str = elem.jsonPrimitive.contentOrNull?.trim()?.removeSuffix("s")?.toDoubleOrNull()
      if (str != null) return str / 3600.0
      return defaultHours
    }

    fun parseQuotaJson(rawJson: String): Triple<AcceleratorQuota?, AcceleratorQuota?, String?>? {
      return runCatching {
        val obj = json.parseToJsonElement(rawJson.trim()).jsonObject
        val gpuObj = obj["gpuQuota"]?.jsonObject ?: obj["gpu"]?.jsonObject
        val tpuObj = obj["tpuQuota"]?.jsonObject ?: obj["tpu"]?.jsonObject
        val gpu = gpuObj?.let {
          val used = parseDurationHours(it, "timeUsed", "usedHours", "used", 0.0) ?: 0.0
          val limit = parseDurationHours(it, "totalTimeAllowed", "limitHours", "limit", 30.0) ?: 30.0
          AcceleratorQuota("GPU", used, limit)
        }
        val tpu = tpuObj?.let {
          val used = parseDurationHours(it, "timeUsed", "usedHours", "used", 0.0) ?: 0.0
          val limit = parseDurationHours(it, "totalTimeAllowed", "limitHours", "limit", 20.0) ?: 20.0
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
