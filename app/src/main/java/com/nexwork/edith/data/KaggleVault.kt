package com.nexwork.edith.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class KaggleCredentials(
  val username: String,
  val key: String,
)

/**
 * Hardware-backed Keystore vault for Kaggle API credentials (`username` + `key`).
 * Never logs or exposes raw keys; automatically imports and deletes any staged
 * `filesDir/kaggle.json` on first read.
 */
class KaggleVault(context: Context) {

  private val appCtx = context.applicationContext

  private val prefs: SharedPreferences by lazy {
    val masterKey = MasterKey.Builder(appCtx)
      .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
      .build()
    EncryptedSharedPreferences.create(
      appCtx,
      PREFS_NAME,
      masterKey,
      EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
      EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
  }

  fun getCredentials(): KaggleCredentials? {
    importStagedFileIfPresent()
    val user = prefs.getString(KEY_USERNAME, null)?.trim().orEmpty()
    val apiKey = prefs.getString(KEY_API_TOKEN, null)?.trim().orEmpty()
    if (user.isEmpty() || apiKey.isEmpty()) return null
    return KaggleCredentials(username = user, key = apiKey)
  }

  fun saveFromJson(rawJson: String): Boolean {
    val parsed = parseKaggleJson(rawJson) ?: return false
    saveCredentials(parsed.username, parsed.key)
    return true
  }

  fun saveCredentials(username: String, key: String) {
    val cleanUser = username.trim()
    val cleanKey = key.trim()
    if (cleanUser.isEmpty() || cleanKey.isEmpty()) return
    prefs.edit()
      .putString(KEY_USERNAME, cleanUser)
      .putString(KEY_API_TOKEN, cleanKey)
      .apply()
  }

  fun clear() {
    prefs.edit().clear().apply()
    runCatching { File(appCtx.filesDir, STAGED_FILENAME).delete() }
  }

  private fun importStagedFileIfPresent() {
    val staged = File(appCtx.filesDir, STAGED_FILENAME)
    if (!staged.exists() || !staged.isFile) return
    runCatching {
      val content = staged.readText()
      val parsed = parseKaggleJson(content)
      if (parsed != null) {
        saveCredentials(parsed.username, parsed.key)
      }
    }
    runCatching { staged.delete() }
  }

  companion object {
    private const val PREFS_NAME = "edith_kaggle_vault"
    private const val KEY_USERNAME = "kaggle_username"
    private const val KEY_API_TOKEN = "kaggle_api_key"
    const val STAGED_FILENAME = "kaggle.json"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parseKaggleJson(raw: String): KaggleCredentials? {
      val trimmed = raw.trim()
      if (trimmed.isEmpty()) return null
      return runCatching {
        val obj = json.parseToJsonElement(trimmed).jsonObject
        val user = obj["username"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val key = obj["key"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (user.isNotEmpty() && key.isNotEmpty()) KaggleCredentials(user, key) else null
      }.getOrNull()
    }
  }
}
