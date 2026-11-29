package com.expensetracker.app.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AiSettingsStore(context: Context) {

    private val prefs: SharedPreferences = createPrefs(context.applicationContext)

    private fun createPrefs(appContext: Context): SharedPreferences {
        val name = "ai_settings_encrypted"
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return try {
            val p = EncryptedSharedPreferences.create(
                appContext,
                name,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
            p.all
            p
        } catch (e: Exception) {
            // The encrypted file was written under a previous install's Keystore key (e.g. after
            // uninstall+reinstall, or a device restore). It can no longer be decrypted, so drop
            // it and start fresh instead of crashing when the AI screen is opened.
            appContext.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().apply()
            File(appContext.dataDir, "shared_prefs/$name.xml").delete()
            try {
                val p = EncryptedSharedPreferences.create(
                    appContext,
                    name,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
                p.all
                p
            } catch (_: Exception) {
                // Last-resort throwaway prefs so the app stays usable.
                appContext.getSharedPreferences(name + "_fallback", Context.MODE_PRIVATE)
            }
        }
    }

    var isEnabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLED, value).apply()

    var responseStreaming: Boolean
        get() = prefs.getBoolean(KEY_RESPONSE_STREAMING, true)
        set(value) = prefs.edit().putBoolean(KEY_RESPONSE_STREAMING, value).apply()

    var toolsEnabled: Boolean
        get() = prefs.getBoolean(KEY_TOOLS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_TOOLS_ENABLED, value).apply()

    var provider: String
        get() = prefs.getString(KEY_PROVIDER, PROVIDER_OPENAI_COMPATIBLE) ?: PROVIDER_OPENAI_COMPATIBLE
        set(value) = prefs.edit().putString(KEY_PROVIDER, value).apply()

    var baseUrl: String
        get() = prefs.getString(KEY_BASE_URL, "https://api.openai.com/v1/") ?: "https://api.openai.com/v1/"
        set(value) = prefs.edit().putString(KEY_BASE_URL, value).apply()

    var model: String
        get() = prefs.getString(KEY_MODEL, "gpt-4o-mini") ?: "gpt-4o-mini"
        set(value) = prefs.edit().putString(KEY_MODEL, value).apply()

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_API_KEY, value).apply()

    fun clear() {
        prefs.edit().clear().apply()
    }

    fun isConfigured(): Boolean = isEnabled && baseUrl.isNotBlank() && model.isNotBlank() &&
        (apiKey.isNotBlank() || provider == PROVIDER_OLLAMA)

    suspend fun isConfiguredAsync(): Boolean = withContext(Dispatchers.IO) { isConfigured() }

    companion object {
        const val PROVIDER_OPENAI_COMPATIBLE = "OpenAI-Compatible"
        const val PROVIDER_OLLAMA = "ollama"
        const val KEY_ENABLED = "enabled"
        const val KEY_RESPONSE_STREAMING = "response_streaming"
        const val KEY_TOOLS_ENABLED = "tools_enabled"
        const val KEY_PROVIDER = "provider"
        const val KEY_BASE_URL = "base_url"
        const val KEY_MODEL = "model"
        const val KEY_API_KEY = "api_key"
    }
}
