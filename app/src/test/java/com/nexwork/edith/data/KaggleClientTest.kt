package com.nexwork.edith.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class KaggleClientTest {

  @Test
  fun parseKaggleJson_extractsCredentialsCleanly() {
    val creds = KaggleVault.parseKaggleJson("""{"username":"alice","key":"secret_token_123"}""")
    assertNotNull(creds)
    assertEquals("alice", creds?.username)
    assertEquals("secret_token_123", creds?.key)

    assertNull(KaggleVault.parseKaggleJson("""{"username":"","key":"abc"}"""))
    assertNull(KaggleVault.parseKaggleJson("not json"))
  }

  @Test
  fun parseKernelsListJson_extractsAcceleratorAndStatus() {
    val sample = """
      [
        {
          "ref": "alice/train-yolo",
          "title": "Train YOLO",
          "enableGpu": true,
          "lastRunTime": "2026-12-07T04:15:00Z",
          "status": "running"
        },
        {
          "ref": "alice/tpu-bert",
          "title": "TPU BERT",
          "enableTpu": true,
          "lastRunTime": "2026-12-06T18:30:00Z",
          "status": "queued"
        }
      ]
    """.trimIndent()

    val jobs = KaggleClient.parseKernelsListJson(sample)
    assertEquals(2, jobs.size)
    assertEquals("GPU", jobs[0].accelerator)
    assertEquals(KaggleJobState.RUNNING, jobs[0].state)
    assertEquals("12-07 04:15", jobs[0].lastRunTime)

    assertEquals("TPU", jobs[1].accelerator)
    assertEquals(KaggleJobState.QUEUED, jobs[1].state)
  }

  @Test
  fun applyKernelStatus_updatesJobStateAndFailureMessage() {
    val base = KaggleJobItem(
      ref = "alice/exp",
      title = "Exp",
      accelerator = "GPU",
      state = KaggleJobState.UNKNOWN,
      lastRunTime = "12-07 04:00",
    )
    val updated = KaggleClient.applyKernelStatus(
      base,
      """{"status":"error","failureMessage":"OutOfMemoryError"}""",
    )
    assertEquals(KaggleJobState.ERROR, updated.state)
    assertEquals("OutOfMemoryError", updated.failureMessage)
  }

  @Test
  fun buildAuthHeader_usesBearerForKgatTokensAndBasicOtherwise() {
    val kgatHeader = KaggleClient.buildAuthHeader(KaggleCredentials("alice", "KGAT_sample_token"))
    assertEquals("Bearer KGAT_sample_token", kgatHeader)

    val basicHeader = KaggleClient.buildAuthHeader(KaggleCredentials("alice", "legacy_hex_key"))
    assertEquals("Basic YWxpY2U6bGVnYWN5X2hleF9rZXk=", basicHeader)
  }

  @Test
  fun buildKernelsListUrl_usesUserParamInsteadOfMine() {
    val url = KaggleClient.buildKernelsListUrl("alice")
    assertEquals("https://www.kaggle.com/api/v1/kernels/list?user=alice&sortBy=dateRun&pageSize=12", url)
  }

  @Test
  fun parseQuotaJson_parsesKaggleProtobufDurationObjects() {
    val sample = """
      {
        "quotaRefreshTime": "2026-12-12T00:00:00Z",
        "gpuQuota": {
          "timeUsed": {"seconds": 54000, "nanos": 0},
          "totalTimeAllowed": {"seconds": 162000, "nanos": 0}
        },
        "tpuQuota": {
          "timeUsed": {"seconds": 0, "nanos": 0},
          "totalTimeAllowed": {"seconds": 72000, "nanos": 0}
        }
      }
    """.trimIndent()

    val parsed = KaggleClient.parseQuotaJson(sample)
    assertNotNull(parsed)
    val (gpu, tpu, note) = parsed!!
    assertNull(note)
    assertEquals(15.0, gpu!!.usedHours, 0.01)
    assertEquals(45.0, gpu.limitHours, 0.01)
    assertEquals(30.0, gpu.remainingHours, 0.01)

    assertEquals(0.0, tpu!!.usedHours, 0.01)
    assertEquals(20.0, tpu.limitHours, 0.01)
    assertEquals(20.0, tpu.remainingHours, 0.01)
  }

  @Test
  fun parseCompetitionSubmissionsJson_marksPendingScoringAsRunning() {
    val sample = """
      [
        {
          "ref": 59474437,
          "description": "GGA Prototype v14",
          "status": "pending",
          "date": "2026-12-07T04:25:26.307Z",
          "url": "/code/alice/gga-prototype-v14?scriptVersionId=379216920"
        },
        {
          "ref": 59470000,
          "description": "Older complete",
          "status": "complete",
          "publicScore": "0.125",
          "date": "2026-12-06T12:00:00Z",
          "url": "/code/alice/gga-v11"
        }
      ]
    """.trimIndent()

    val jobs = KaggleClient.parseCompetitionSubmissionsJson("generalist-gaming-agent", sample)
    assertEquals(1, jobs.size)
    assertEquals(KaggleJobState.RUNNING, jobs[0].state)
    assertEquals("SCORE", jobs[0].accelerator)
    assertEquals("https://www.kaggle.com/code/alice/gga-prototype-v14?scriptVersionId=379216920", jobs[0].webUrl)
  }
}
