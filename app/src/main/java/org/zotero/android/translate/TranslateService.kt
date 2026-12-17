package org.zotero.android.translate

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.zotero.android.ai.AiSettingsStore
import org.zotero.android.ai.LlmClient
import org.zotero.android.ai.data.ChatMessage
import org.zotero.android.translate.data.TranslateLanguage
import org.zotero.android.translate.data.TranslateServiceType
import org.zotero.android.translate.data.TranslateSettings
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

class TranslateException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Native (Kotlin) port of a subset of the translation services from
 * windingwind/zotero-pdf-translate (AGPL-3.0). Requests are made directly with OkHttp, so there are
 * no WebView CORS restrictions.
 */
@Singleton
class TranslateService @Inject constructor(
    private val llmClient: LlmClient,
    private val aiSettingsStore: AiSettingsStore,
) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun translate(rawText: String, settings: TranslateSettings): String =
        withContext(Dispatchers.IO) {
            val text = normalizeSelection(rawText).take(MAX_TEXT_LENGTH)
            if (text.isBlank()) {
                throw TranslateException("Empty selection")
            }
            val target = settings.targetLanguage
            val result = when (settings.service) {
                TranslateServiceType.GOOGLE -> google(text, target)
                TranslateServiceType.DEEPL -> deepl(text, target, settings.deeplApiKey.trim())
                TranslateServiceType.DEEPLX -> deeplx(text, target, settings.deeplxEndpoint.trim())
                TranslateServiceType.OPENAI_COMPATIBLE -> llm(text, target)
            }
            result.trim().ifEmpty { throw TranslateException("Empty response") }
        }

    // region services

    /** Port of `google.ts` (uses the `translate.googleapis.com` gtx endpoint which needs no token). */
    private fun google(text: String, target: TranslateLanguage): String {
        val url = "https://translate.googleapis.com/translate_a/single".toHttpUrl().newBuilder()
            .addQueryParameter("client", "gtx")
            .addQueryParameter("sl", "auto")
            .addQueryParameter("tl", target.code)
            .addQueryParameter("dt", "t")
            .build()
        val request = Request.Builder()
            .url(url)
            .post(
                "q=${java.net.URLEncoder.encode(text, "UTF-8")}"
                    .toRequestBody("application/x-www-form-urlencoded; charset=utf-8".toMediaType())
            )
            .build()
        val body = execute(request)
        if (body.trimStart().startsWith("<")) {
            // Google answers with an HTML "Sorry..." page when it rate limits or blocks the network.
            throw TranslateException(
                "Google returned an HTML page instead of a translation (rate limited or blocked " +
                        "on this network). Try another service."
            )
        }
        val sentences = parseJson(body).asJsonArray.get(0)
        if (sentences == null || !sentences.isJsonArray) {
            throw TranslateException("Unexpected Google response")
        }
        return (sentences as JsonArray).joinToString(separator = "") { sentence ->
            val part = sentence.takeIf { it.isJsonArray }?.asJsonArray?.get(0)
            if (part != null && part.isJsonPrimitive) part.asString else ""
        }
    }

    /** Port of `deepl.ts`. Free API keys end with `:fx`. */
    private fun deepl(text: String, target: TranslateLanguage, apiKey: String): String {
        val url = if (apiKey.endsWith(":fx")) {
            "https://api-free.deepl.com/v2/translate"
        } else {
            "https://api.deepl.com/v2/translate"
        }
        val payload = JsonObject().apply {
            add("text", JsonArray().apply { add(text) })
            addProperty("target_lang", deeplTargetLanguage(target))
        }
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "DeepL-Auth-Key $apiKey")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        val response = parseJson(execute(request)).asJsonObject
        return response.getAsJsonArray("translations")
            ?.firstOrNull()?.asJsonObject?.get("text")?.asString
            ?: throw TranslateException("Unexpected DeepL response")
    }

    /** Port of `deeplcustom.ts`: a self-hosted DeepLX server endpoint, e.g. `http://host:1188/translate`. */
    private fun deeplx(text: String, target: TranslateLanguage, endpoint: String): String {
        val payload = JsonObject().apply {
            addProperty("text", text)
            addProperty("source_lang", "auto")
            addProperty("target_lang", target.code.substringBefore("-").uppercase())
        }
        val request = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        val response = parseJson(execute(request)).asJsonObject
        val data = response.get("data")
        if (data == null || !data.isJsonPrimitive) {
            throw TranslateException("Unexpected DeepLX response")
        }
        return data.asString
    }

    /** Port of the chat-completions path of `gpt.ts`, using the plugin's default academic prompt. */
    private suspend fun llm(text: String, target: TranslateLanguage): String {
        return llmClient.complete(
            config = aiSettingsStore.getLlm(),
            messages = llmMessages(text, target),
            temperature = 0.3,
        )
    }

    // endregion

    // region helpers

    private fun execute(request: Request): String {
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    throw TranslateException("HTTP ${response.code}: ${body.take(300)}")
                }
                return body
            }
        } catch (e: TranslateException) {
            throw e
        } catch (e: Exception) {
            throw TranslateException(e.message ?: e.javaClass.simpleName, e)
        }
    }

    private fun parseJson(body: String) = try {
        JsonParser.parseString(body)
    } catch (e: Exception) {
        throw TranslateException("Invalid JSON response: ${body.take(200)}", e)
    }

    private fun deeplTargetLanguage(target: TranslateLanguage): String {
        return when (target.code) {
            "zh-CN" -> "ZH-HANS"
            "zh-TW" -> "ZH-HANT"
            "en" -> "EN-US"
            else -> target.code.substringBefore("-").uppercase()
        }
    }

    // endregion

    companion object {
        private const val MAX_TEXT_LENGTH = 5000

        private val hyphenatedLineBreak = Regex("(\\p{L})-\\s*\\n\\s*(\\p{Ll})")
        private val hyphenBeforeCapitalLineBreak = Regex("(\\p{L})-\\s*\\n\\s*(\\p{Lu})")
        private val cjkLineBreak = Regex("(\\p{IsHan})\\s*\\n\\s*(\\p{IsHan})")
        private val lineBreak = Regex("\\s*\\n\\s*")
        private val multipleSpaces = Regex("[ \\t]{2,}")

        /** Chat messages used by the LLM translation service. */
        fun llmMessages(text: String, target: TranslateLanguage): List<ChatMessage> = listOf(
            ChatMessage(ChatMessage.Role.SYSTEM, systemPrompt(target)),
            ChatMessage(ChatMessage.Role.USER, text),
        )

        private fun systemPrompt(target: TranslateLanguage): String {
            // Adapted from the plugin's default `chatGPT.prompt`, split into system/user parts the same
            // way as `buildPromptParts()` in `src/utils/llmPrompt.ts`.
            return "As an academic expert with specialized knowledge in various fields, please provide " +
                    "a proficient and precise translation into ${target.englishName} of the academic " +
                    "text given by the user. It is crucial to maintain the original phrase or sentence " +
                    "and ensure accuracy while utilizing the appropriate language. Provide only the " +
                    "translated result without any additional explanation."
        }

        /** Same as `stripThinkingTags()` in the plugin's `src/utils/str.ts`. */
        fun stripThinkingTags(text: String): String = LlmClient.stripThinkingTags(text)

        /**
         * PDF text selections contain hard line breaks and hyphenation from the page layout.
         * Join them into running text before translation.
         */
        fun normalizeSelection(text: String): String {
            return text
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace(hyphenatedLineBreak, "$1$2")
                .replace(hyphenBeforeCapitalLineBreak, "$1-$2")
                .replace(cjkLineBreak, "$1$2")
                .replace(lineBreak, " ")
                .replace(multipleSpaces, " ")
                .trim()
        }
    }
}
