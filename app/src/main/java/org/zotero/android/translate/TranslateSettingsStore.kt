package org.zotero.android.translate

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.zotero.android.translate.data.TranslateSettings
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists selection translation settings in a dedicated SharedPreferences file, field by field,
 * so that newly added fields fall back to their defaults.
 */
@Singleton
class TranslateSettingsStore @Inject constructor(
    context: Context,
) {
    private val sharedPreferences: SharedPreferences =
        context.getSharedPreferences("ZoteroTranslatePrefs", Context.MODE_PRIVATE)

    fun get(): TranslateSettings {
        val defaults = TranslateSettings()
        return TranslateSettings(
            serviceId = string(KEY_SERVICE, defaults.serviceId),
            targetLanguageCode = string(KEY_TARGET_LANGUAGE, defaults.targetLanguageCode),
            deeplApiKey = string(KEY_DEEPL_API_KEY, defaults.deeplApiKey),
            deeplxEndpoint = string(KEY_DEEPLX_ENDPOINT, defaults.deeplxEndpoint),
        )
    }

    fun set(settings: TranslateSettings) {
        sharedPreferences.edit {
            putString(KEY_SERVICE, settings.serviceId)
            putString(KEY_TARGET_LANGUAGE, settings.targetLanguageCode)
            putString(KEY_DEEPL_API_KEY, settings.deeplApiKey.trim())
            putString(KEY_DEEPLX_ENDPOINT, settings.deeplxEndpoint.trim())
        }
    }

    private fun string(key: String, default: String): String {
        return sharedPreferences.getString(key, null) ?: default
    }

    private companion object {
        const val KEY_SERVICE = "service"
        const val KEY_TARGET_LANGUAGE = "targetLanguage"
        const val KEY_DEEPL_API_KEY = "deeplApiKey"
        const val KEY_DEEPLX_ENDPOINT = "deeplxEndpoint"
    }
}
