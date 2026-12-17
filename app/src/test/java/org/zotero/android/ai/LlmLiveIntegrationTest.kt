package org.zotero.android.ai

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.zotero.android.ai.data.ChatMessage
import org.zotero.android.ai.data.LlmConfig
import org.zotero.android.translate.TranslateService
import org.zotero.android.translate.data.TranslateLanguage

/**
 * Live calls against a real OpenAI-compatible endpoint. Skipped unless `AI_TEST_URL`,
 * `AI_TEST_MODEL` and `AI_TEST_KEY` are set in the environment, e.g.
 *
 * ```
 * AI_TEST_URL=... AI_TEST_MODEL=... AI_TEST_KEY=... ./gradlew :app:testDevDebugUnitTest --tests '*LlmLive*'
 * ```
 */
class LlmLiveIntegrationTest {

    private val config: LlmConfig? = run {
        val url = System.getenv("AI_TEST_URL").orEmpty()
        val model = System.getenv("AI_TEST_MODEL").orEmpty()
        val key = System.getenv("AI_TEST_KEY").orEmpty()
        if (url.isBlank() || model.isBlank()) null else LlmConfig(url, key, model, 0.3)
    }

    private val client = LlmClient()

    @Test
    fun translatesWithLlm() = runBlocking {
        assumeTrue("AI_TEST_* not set", config != null)
        val result = client.complete(
            config!!,
            TranslateService.llmMessages(
                "Diffusion policies model the conditional action distribution.",
                TranslateLanguage.fromCode("zh-CN")
            ),
            temperature = 0.3,
        )
        println("LLM translation: $result")
        assertTrue(result.isNotBlank())
        assertTrue("expected Chinese output", result.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN })
    }

    @Test
    fun streamsChatAnswer() = runBlocking {
        assumeTrue("AI_TEST_* not set", config != null)
        val prompt = AiPrompts.build(
            AiPromptTag.SELECTION,
            "这段话的核心观点是什么？一句话回答。",
            AiPromptContext(selection = "Action chunking reduces compounding errors in imitation learning.")
        )!!
        val deltas = client.stream(
            config!!,
            listOf(
                ChatMessage(ChatMessage.Role.SYSTEM, AiPrompts.systemPrompt("Title: Test paper", null)),
                ChatMessage(ChatMessage.Role.USER, prompt),
            ),
        ).toList()
        val answer = LlmClient.stripThinkingTags(deltas.joinToString("")).trim()
        println("Streamed ${deltas.size} chunks: $answer")
        assertTrue(answer.isNotBlank())
    }

    @Test
    fun askPdfWithFulltextContext() = runBlocking {
        assumeTrue("AI_TEST_* not set", config != null)
        val (fulltext, _) = AiPrompts.formatFulltext(
            "Abstract. We present ToyBot, a robot that folds towels.\u000C" +
                    "Results. ToyBot reaches a 87% success rate on 50 towels.",
            maxChars = 10_000,
        )
        val answer = client.complete(
            config!!,
            listOf(
                ChatMessage(ChatMessage.Role.SYSTEM, AiPrompts.systemPrompt("Title: ToyBot", fulltext)),
                ChatMessage(
                    ChatMessage.Role.USER,
                    AiPrompts.build(AiPromptTag.ASK_PDF, "成功率是多少？", AiPromptContext(replyLocale = "zh-CN"))!!
                ),
            ),
        )
        println("AskPDF: $answer")
        assertTrue(answer.contains("87"))
    }
}
