package org.zotero.android.ai.data

/**
 * Connection settings for an OpenAI-compatible chat completions API. Shared by the AI assistant
 * (port of MuiseDestiny/zotero-gpt) and the LLM translation service (port of
 * windingwind/zotero-pdf-translate).
 */
data class LlmConfig(
    /**
     * Full `.../chat/completions` URL, a versioned base (`https://api.deepseek.com/v1`,
     * `https://qianfan.baidubce.com/v2`) or a bare host (`https://api.openai.com`, which gets `/v1`).
     */
    val endpoint: String = "",
    val apiKey: String = "",
    val model: String = "",
    val temperature: Double = DEFAULT_TEMPERATURE,
) {
    val isConfigured: Boolean get() = endpoint.isNotBlank() && model.isNotBlank()

    companion object {
        const val DEFAULT_TEMPERATURE = 0.7
    }
}

data class ChatMessage(val role: Role, val content: String) {
    enum class Role(val apiName: String) { SYSTEM("system"), USER("user"), ASSISTANT("assistant") }
}

/** Settings of the AI assistant screen. */
data class AiSettings(
    val llm: LlmConfig = LlmConfig(),
    /** Number of previous chat messages sent with each request (zotero-gpt `chatNumber`). */
    val historyMessages: Int = DEFAULT_HISTORY_MESSAGES,
    /** Upper bound of PDF full-text characters put into the context for "Ask PDF". */
    val maxFulltextChars: Int = DEFAULT_MAX_FULLTEXT_CHARS,
) {
    companion object {
        const val DEFAULT_HISTORY_MESSAGES = 6
        const val DEFAULT_MAX_FULLTEXT_CHARS = 60_000
    }
}
