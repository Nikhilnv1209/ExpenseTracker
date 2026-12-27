package com.expensetracker.app.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AiSettingsStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = createPrefs(appContext)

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

    /** Parses incoming bank SMS with the on-device model; regex is the fallback. */
    var localSmsParsing: Boolean
        get() = prefs.getBoolean(KEY_LOCAL_SMS_PARSING, true)
        set(value) = prefs.edit().putBoolean(KEY_LOCAL_SMS_PARSING, value).apply()

    var provider: String
        get() = prefs.getString(KEY_PROVIDER, PROVIDER_OPENAI_COMPATIBLE) ?: PROVIDER_OPENAI_COMPATIBLE
        set(value) = prefs.edit().putString(KEY_PROVIDER, value).apply()

    var baseUrl: String
        get() = prefs.getString(KEY_BASE_URL, "https://api.openai.com/v1/") ?: "https://api.openai.com/v1/"
        set(value) = prefs.edit().putString(KEY_BASE_URL, value).apply()

    var model: String
        get() = prefs.getString(KEY_MODEL, "gpt-4o-mini") ?: "gpt-4o-mini"
        set(value) = prefs.edit().putString(KEY_MODEL, value).apply()

    var reasoningEffort: String
        get() = prefs.getString(KEY_REASONING_EFFORT, REASONING_EFFORT_AUTO) ?: REASONING_EFFORT_AUTO
        set(value) = prefs.edit().putString(KEY_REASONING_EFFORT, value).apply()

    /**
     * Thinking budget is a per-chat choice, and different models accept different
     * levels, so it is remembered against the model id instead of globally.
     */
    fun reasoningEffortFor(modelId: String): String {
        val key = modelKey(modelId)
        return prefs.getString(key, reasoningEffort) ?: reasoningEffort
    }

    fun setReasoningEffortFor(modelId: String, effort: String) {
        prefs.edit()
            .putString(modelKey(modelId), effort)
            .putString(KEY_REASONING_EFFORT, effort)
            .apply()
    }

    private fun modelKey(modelId: String) = "$KEY_REASONING_EFFORT::$modelId"

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_API_KEY, value).apply()

    fun clear() {
        prefs.edit().clear().apply()
    }

    fun isConfigured(): Boolean {
        if (!isEnabled) return false
        if (provider == PROVIDER_LOCAL) return LocalModelStore.anyDownloaded(appContext)
        return baseUrl.isNotBlank() && model.isNotBlank() &&
            (apiKey.isNotBlank() || provider == PROVIDER_OLLAMA)
    }

    suspend fun isConfiguredAsync(): Boolean = withContext(Dispatchers.IO) { isConfigured() }

    companion object {
        const val PROVIDER_OPENAI_COMPATIBLE = "OpenAI-Compatible"
        const val PROVIDER_OLLAMA = "ollama"
        const val PROVIDER_LOCAL = "local"
        const val KEY_ENABLED = "enabled"
        const val KEY_RESPONSE_STREAMING = "response_streaming"
        const val KEY_TOOLS_ENABLED = "tools_enabled"
        const val KEY_LOCAL_SMS_PARSING = "local_sms_parsing"
        const val KEY_PROVIDER = "provider"
        const val KEY_BASE_URL = "base_url"
        const val KEY_MODEL = "model"
        const val KEY_REASONING_EFFORT = "reasoning_effort"
        const val KEY_API_KEY = "api_key"
        const val REASONING_EFFORT_AUTO = "auto"
    }
}
