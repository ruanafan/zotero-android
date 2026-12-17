package org.zotero.android.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.zotero.android.BuildConfig
import org.zotero.android.ai.data.AiSettings
import org.zotero.android.ai.data.LlmConfig
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the shared LLM connection and AI assistant settings. Values the user has never set
 * fall back to optional build-time defaults from the git-ignored `local.properties`.
 */
@Singleton
class AiSettingsStore @Inject constructor(
    context: Context,
) {
    private val sharedPreferences: SharedPreferences =
        context.getSharedPreferences("ZoteroAiPrefs", Context.MODE_PRIVATE)

    fun get(): AiSettings {
        return AiSettings(
            llm = LlmConfig(
                endpoint = string(KEY_ENDPOINT, BuildConfig.AI_DEFAULT_ENDPOINT),
                apiKey = string(KEY_API_KEY, BuildConfig.AI_DEFAULT_API_KEY),
                model = string(KEY_MODEL, BuildConfig.AI_DEFAULT_MODEL),
                temperature = sharedPreferences.getFloat(
                    KEY_TEMPERATURE,
                    LlmConfig.DEFAULT_TEMPERATURE.toFloat()
                ).toDouble(),
            ),
            historyMessages = sharedPreferences.getInt(
                KEY_HISTORY_MESSAGES,
                AiSettings.DEFAULT_HISTORY_MESSAGES
            ),
            maxFulltextChars = sharedPreferences.getInt(
                KEY_MAX_FULLTEXT_CHARS,
                AiSettings.DEFAULT_MAX_FULLTEXT_CHARS
            ),
        )
    }

    fun getLlm(): LlmConfig = get().llm

    fun set(settings: AiSettings) {
        sharedPreferences.edit {
            putLlm(settings.llm)
            putInt(KEY_HISTORY_MESSAGES, settings.historyMessages.coerceIn(0, 40))
            putInt(KEY_MAX_FULLTEXT_CHARS, settings.maxFulltextChars.coerceIn(2_000, 1_000_000))
        }
    }

    fun setLlm(llm: LlmConfig) {
        sharedPreferences.edit { putLlm(llm) }
    }

    private fun SharedPreferences.Editor.putLlm(llm: LlmConfig) {
        putString(KEY_ENDPOINT, llm.endpoint.trim())
        putString(KEY_API_KEY, llm.apiKey.trim())
        putString(KEY_MODEL, llm.model.trim())
        putFloat(KEY_TEMPERATURE, llm.temperature.coerceIn(0.0, 2.0).toFloat())
    }

    private fun string(key: String, default: String): String {
        return sharedPreferences.getString(key, null) ?: default
    }

    private companion object {
        const val KEY_ENDPOINT = "llmEndpoint"
        const val KEY_API_KEY = "llmApiKey"
        const val KEY_MODEL = "llmModel"
        const val KEY_TEMPERATURE = "llmTemperature"
        const val KEY_HISTORY_MESSAGES = "historyMessages"
        const val KEY_MAX_FULLTEXT_CHARS = "maxFulltextChars"
    }
}
