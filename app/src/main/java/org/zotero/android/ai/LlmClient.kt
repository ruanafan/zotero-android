package org.zotero.android.ai

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.zotero.android.ai.data.ChatMessage
import org.zotero.android.ai.data.LlmConfig
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

class LlmException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Minimal OpenAI-compatible chat completions client (OpenAI, DeepSeek, Baidu Qianfan, Qwen,
 * Ollama, ...). Requests go through OkHttp, so there are no WebView CORS restrictions.
 */
@Singleton
class LlmClient @Inject constructor() {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /** Non-streaming request; returns the whole answer with `<think>` blocks removed. */
    suspend fun complete(
        config: LlmConfig,
        messages: List<ChatMessage>,
        temperature: Double = config.temperature,
    ): String = withContext(Dispatchers.IO) {
        val call = client.newCall(buildRequest(config, messages, temperature, stream = false))
        currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    throw LlmException(httpError(response.code, body))
                }
                val content = extractMessageContent(parseJson(body))
                stripThinkingTags(content).trim()
            }
        } catch (e: LlmException) {
            throw e
        } catch (e: Exception) {
            throw LlmException(e.message ?: e.javaClass.simpleName, e)
        }
    }

    /**
     * Streaming request (`stream: true`, server-sent events). Emits content deltas. Falls back to
     * a single emission when the server ignores `stream` and answers with plain JSON.
     */
    fun stream(
        config: LlmConfig,
        messages: List<ChatMessage>,
        temperature: Double = config.temperature,
    ): Flow<String> = flow {
        val call = client.newCall(buildRequest(config, messages, temperature, stream = true))
        currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
        val response = try {
            call.execute()
        } catch (e: Exception) {
            throw LlmException(e.message ?: e.javaClass.simpleName, e)
        }
        response.use {
            if (!response.isSuccessful) {
                throw LlmException(httpError(response.code, response.body.string()))
            }
            val contentType = response.header("Content-Type").orEmpty()
            if (!contentType.contains("event-stream")) {
                val body = response.body.string()
                if (!body.trimStart().startsWith("data:")) {
                    emit(extractMessageContent(parseJson(body)))
                    return@flow
                }
                for (line in body.lineSequence()) {
                    when (val delta = parseSseLine(line)) {
                        SseLine.Done -> return@flow
                        is SseLine.Delta -> emit(delta.text)
                        SseLine.Ignored -> Unit
                    }
                }
                return@flow
            }
            val source = response.body.source()
            while (true) {
                currentCoroutineContext().ensureActive()
                val line = try {
                    source.readUtf8Line()
                } catch (e: Exception) {
                    throw LlmException(e.message ?: e.javaClass.simpleName, e)
                } ?: break
                when (val delta = parseSseLine(line)) {
                    SseLine.Done -> break
                    is SseLine.Delta -> emit(delta.text)
                    SseLine.Ignored -> Unit
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun buildRequest(
        config: LlmConfig,
        messages: List<ChatMessage>,
        temperature: Double,
        stream: Boolean,
    ): Request {
        if (!config.isConfigured) {
            throw LlmException("LLM endpoint and model are not configured")
        }
        val payload = JsonObject().apply {
            addProperty("model", config.model.trim())
            addProperty("temperature", temperature)
            addProperty("stream", stream)
            add("messages", JsonArray().apply {
                messages.forEach { message ->
                    add(JsonObject().apply {
                        addProperty("role", message.role.apiName)
                        addProperty("content", message.content)
                    })
                }
            })
        }
        val builder = Request.Builder()
            .url(chatCompletionsUrl(config.endpoint))
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
        val apiKey = config.apiKey.trim()
        if (apiKey.isNotEmpty()) {
            builder.header("Authorization", "Bearer $apiKey")
        }
        return builder.build()
    }

    sealed interface SseLine {
        data class Delta(val text: String) : SseLine
        data object Done : SseLine
        data object Ignored : SseLine
    }

    companion object {
        private val thinkingTags = Regex("<think>[\\s\\S]*?(?:</think>|$)", RegexOption.IGNORE_CASE)
        private val versionSuffix = Regex("/v\\d+[a-z]*$")

        fun stripThinkingTags(text: String): String = text.replace(thinkingTags, "")

        /**
         * Accepts a full `/chat/completions` URL, a versioned base URL or a bare host.
         * zotero-gpt always appended `/v1/chat/completions`, which breaks non-`v1` APIs such as
         * Baidu Qianfan (`/v2`).
         */
        fun chatCompletionsUrl(endpoint: String): String {
            val trimmed = endpoint.trim().trimEnd('/')
            if (trimmed.endsWith("/chat/completions")) {
                return trimmed
            }
            if (versionSuffix.containsMatchIn(trimmed)) {
                return "$trimmed/chat/completions"
            }
            val afterScheme = trimmed.substringAfter("://", trimmed)
            val hasPath = afterScheme.contains('/')
            return if (hasPath) "$trimmed/chat/completions" else "$trimmed/v1/chat/completions"
        }

        fun parseSseLine(rawLine: String): SseLine {
            val line = rawLine.trim()
            if (!line.startsWith("data:")) {
                // Some gateways send a JSON error object instead of an event stream line.
                if (line.startsWith("{")) {
                    val json = runCatching { JsonParser.parseString(line) }.getOrNull()
                    if (json != null && json.isJsonObject) {
                        errorMessage(json.asJsonObject)?.let { throw LlmException(it) }
                    }
                }
                return SseLine.Ignored
            }
            val payload = line.removePrefix("data:").trim()
            if (payload == "[DONE]") {
                return SseLine.Done
            }
            val json = runCatching { JsonParser.parseString(payload) }.getOrNull()
                ?.takeIf { it.isJsonObject }?.asJsonObject
                ?: return SseLine.Ignored
            errorMessage(json)?.let { throw LlmException(it) }
            val content = json.getAsJsonArray("choices")
                ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonObject("delta")
                ?.get("content")
                ?.takeIf { it.isJsonPrimitive }
                ?.asString
            return if (content.isNullOrEmpty()) SseLine.Ignored else SseLine.Delta(content)
        }

        fun extractMessageContent(json: JsonElement): String {
            if (!json.isJsonObject) {
                throw LlmException("Unexpected LLM response")
            }
            val obj = json.asJsonObject
            errorMessage(obj)?.let { throw LlmException(it) }
            return obj.getAsJsonArray("choices")
                ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonObject("message")
                ?.get("content")
                ?.takeIf { it.isJsonPrimitive }
                ?.asString
                ?: throw LlmException("Unexpected LLM response: ${obj.toString().take(200)}")
        }

        private fun errorMessage(json: JsonObject): String? {
            val error = json.get("error") ?: return null
            if (error.isJsonNull) return null
            if (error.isJsonPrimitive) return error.asString
            if (!error.isJsonObject) return error.toString()
            val obj = error.asJsonObject
            val message = obj.get("message")?.takeIf { it.isJsonPrimitive }?.asString
            val code = obj.get("code")?.takeIf { it.isJsonPrimitive }?.asString
            return listOfNotNull(code, message).joinToString(": ").ifEmpty { obj.toString() }
        }

        private fun parseJson(body: String): JsonElement = try {
            JsonParser.parseString(body)
        } catch (e: Exception) {
            throw LlmException("Invalid JSON response: ${body.take(200)}", e)
        }

        private fun httpError(code: Int, body: String): String {
            val parsed = runCatching { JsonParser.parseString(body) }.getOrNull()
            val message = parsed?.takeIf { it.isJsonObject }?.asJsonObject?.let { errorMessage(it) }
            return "HTTP $code: ${message ?: body.take(300)}"
        }
    }
}
