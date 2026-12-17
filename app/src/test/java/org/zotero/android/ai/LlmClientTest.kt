package org.zotero.android.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LlmClientTest {

    @Test
    fun resolvesChatCompletionsUrl() {
        // Full URL (Baidu Qianfan uses /v2).
        assertEquals(
            "https://qianfan.baidubce.com/v2/chat/completions",
            LlmClient.chatCompletionsUrl("https://qianfan.baidubce.com/v2/chat/completions")
        )
        // Versioned base URL.
        assertEquals(
            "https://qianfan.baidubce.com/v2/chat/completions",
            LlmClient.chatCompletionsUrl("https://qianfan.baidubce.com/v2/")
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            LlmClient.chatCompletionsUrl("https://api.deepseek.com/v1")
        )
        // Bare host: zotero-gpt default `https://api.openai.com` gets /v1.
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            LlmClient.chatCompletionsUrl("https://api.openai.com")
        )
        // Other paths (e.g. OpenRouter /api/v1, Ollama /v1) are kept.
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            LlmClient.chatCompletionsUrl("https://openrouter.ai/api/v1")
        )
    }

    @Test
    fun parsesSseLines() {
        assertEquals(
            LlmClient.SseLine.Delta("你好"),
            LlmClient.parseSseLine("""data: {"choices":[{"index":0,"delta":{"content":"你好"}}]}""")
        )
        assertEquals(LlmClient.SseLine.Done, LlmClient.parseSseLine("data: [DONE]"))
        assertEquals(
            LlmClient.SseLine.Ignored,
            LlmClient.parseSseLine("""data: {"choices":[{"delta":{"reasoning_content":"..."}}]}""")
        )
        assertEquals(LlmClient.SseLine.Ignored, LlmClient.parseSseLine(": keep-alive"))
        assertThrows(LlmException::class.java) {
            LlmClient.parseSseLine("""{"error":{"code":"invalid_api_key","message":"bad key"}}""")
        }
    }
}
