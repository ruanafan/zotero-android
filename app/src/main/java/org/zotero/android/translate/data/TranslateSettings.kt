package org.zotero.android.translate.data

import org.zotero.android.ai.data.LlmConfig

/**
 * Translation services available for selection translation in the reader.
 *
 * Ported (request formats, language mapping, default prompt) from
 * windingwind/zotero-pdf-translate (AGPL-3.0), `src/modules/services/{google,deepl,deeplcustom,gpt}.ts`.
 */
enum class TranslateServiceType(val id: String) {
    /** Unofficial Google Translate web endpoint (`client=gtx`), no key required. */
    GOOGLE("google"),

    /** Official DeepL API (Free keys end with `:fx`). */
    DEEPL("deepl"),

    /** Self-hosted DeepLX server (`POST {text, source_lang, target_lang}` -> `{data}`). */
    DEEPLX("deeplx"),

    /** The shared OpenAI-compatible LLM configured for the AI assistant (OpenAI, DeepSeek, Qianfan, ...). */
    OPENAI_COMPATIBLE("openai");

    companion object {
        fun fromId(id: String?): TranslateServiceType {
            return entries.firstOrNull { it.id == id } ?: GOOGLE
        }
    }
}

/**
 * A target/source language. [code] follows the plugin's convention (BCP-47-ish, e.g. `zh-CN`),
 * [englishName] is used in LLM prompts.
 */
data class TranslateLanguage(val code: String, val englishName: String, val nativeName: String) {
    companion object {
        val AUTO = TranslateLanguage("auto", "the source language", "Auto")

        val targets = listOf(
            TranslateLanguage("zh-CN", "Simplified Chinese", "简体中文"),
            TranslateLanguage("zh-TW", "Traditional Chinese", "繁體中文"),
            TranslateLanguage("en", "English", "English"),
            TranslateLanguage("ja", "Japanese", "日本語"),
            TranslateLanguage("ko", "Korean", "한국어"),
            TranslateLanguage("fr", "French", "Français"),
            TranslateLanguage("de", "German", "Deutsch"),
            TranslateLanguage("es", "Spanish", "Español"),
            TranslateLanguage("ru", "Russian", "Русский"),
        )

        fun fromCode(code: String?): TranslateLanguage {
            return targets.firstOrNull { it.code == code } ?: targets.first()
        }
    }
}

data class TranslateSettings(
    val serviceId: String = TranslateServiceType.GOOGLE.id,
    val targetLanguageCode: String = "zh-CN",
    val deeplApiKey: String = "",
    val deeplxEndpoint: String = "",
) {
    val service: TranslateServiceType get() = TranslateServiceType.fromId(serviceId)
    val targetLanguage: TranslateLanguage get() = TranslateLanguage.fromCode(targetLanguageCode)

    /**
     * Returns null when the selected service is usable, otherwise a reason it is not configured.
     * [llm] is the shared LLM configuration used by [TranslateServiceType.OPENAI_COMPATIBLE].
     */
    fun missingConfiguration(llm: LlmConfig): MissingConfiguration? {
        return when (service) {
            TranslateServiceType.GOOGLE -> null
            TranslateServiceType.DEEPL -> if (deeplApiKey.isBlank()) MissingConfiguration.API_KEY else null
            TranslateServiceType.DEEPLX -> if (deeplxEndpoint.isBlank()) MissingConfiguration.ENDPOINT else null
            TranslateServiceType.OPENAI_COMPATIBLE -> when {
                llm.endpoint.isBlank() -> MissingConfiguration.ENDPOINT
                llm.model.isBlank() -> MissingConfiguration.MODEL
                else -> null
            }
        }
    }

    enum class MissingConfiguration { API_KEY, ENDPOINT, MODEL }
}
