package com.recipesnap.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.recipesnap.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GeminiSettings(
    val effectiveApiKey: String,
    val customApiKey: String,
    val hasBuildConfigKey: Boolean,
    val model: String
) {
    val hasApiKey: Boolean
        get() = effectiveApiKey.isNotBlank()

    val isUsingBuildConfigKey: Boolean
        get() = customApiKey.isBlank() && hasBuildConfigKey
}

class ApiKeyStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<GeminiSettings> = _settings.asStateFlow()

    private fun readSettings(): GeminiSettings {
        val customKey = prefs.getString(KEY_API_KEY, "")?.trim().orEmpty()
        val buildKey = BuildConfig.GEMINI_API_KEY.trim()
        val model = prefs.getString(KEY_MODEL, DEFAULT_MODEL)
            ?.trim()
            ?.takeIf { SUPPORTED_MODELS.contains(it) }
            ?: DEFAULT_MODEL
        val effectiveKey = customKey.ifBlank { buildKey }
        return GeminiSettings(
            effectiveApiKey = effectiveKey,
            customApiKey = customKey,
            hasBuildConfigKey = buildKey.isNotBlank(),
            model = model
        )
    }

    fun saveCustomApiKey(apiKey: String) {
        prefs.edit().putString(KEY_API_KEY, apiKey.trim()).apply()
        _settings.value = readSettings()
    }

    fun clearCustomApiKey() {
        prefs.edit().remove(KEY_API_KEY).apply()
        _settings.value = readSettings()
    }

    fun setModel(model: String) {
        val validated = if (SUPPORTED_MODELS.contains(model)) model else DEFAULT_MODEL
        prefs.edit().putString(KEY_MODEL, validated).apply()
        _settings.value = readSettings()
    }

    companion object {
        private const val PREFS_NAME = "recipesnap_settings"
        private const val KEY_API_KEY = "gemini_api_key"
        private const val KEY_MODEL = "gemini_model"
        const val DEFAULT_MODEL = "gemini-4-hydrogen"
        val SUPPORTED_MODELS: List<String> = listOf(
            DEFAULT_MODEL,
            "gemini-4-neon",
            "gemini-3.5-flash-lite"
        )
    }
}
