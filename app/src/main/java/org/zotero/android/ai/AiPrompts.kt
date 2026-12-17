package org.zotero.android.ai

/**
 * Prompt "tags" of the AI assistant, ported from the default tags of MuiseDestiny/zotero-gpt
 * (AGPL-3.0), `src/modules/base.ts`. Prompt wording and Chinese trigger expressions follow the
 * plugin. `#Items` (multi-item library search) is not ported.
 *
 * Differences on Android:
 * - `AskPDF`: instead of embeddings retrieval (`/v1/embeddings` + cosine similarity), the PDF
 *   full text extracted on-device is placed into the system context (bounded by
 *   `maxFulltextChars`), so any OpenAI-compatible chat model works without an embeddings API.
 * - Tags can be tapped as chips; when the question box is empty a default question is used.
 */
enum class AiPromptTag(
    val label: String,
    private val trigger: Regex,
    /** Whether the prompt needs the PDF full text in the context. */
    val needsFulltext: Boolean = false,
) {
    ASK_PDF("🪐AskPDF", Regex("^(本文|这篇文章|论文)"), needsFulltext = true),
    TRANSLATE("🌟Translate", Regex("^翻译")),
    IMPROVE_WRITING("✨Improve writing", Regex("^润色")),
    CLIPBOARD("Clipboard", Regex("(剪贴板|复制内容)")),
    ANNOTATIONS("Annotations", Regex("(选中|选择的|选择|所选)?(注释|高亮|标注)")),
    SELECTION("Selection", Regex("^(这段|选中)(文本|话|文字|描述)")),
    ITEM("Item", Regex("这篇(文献|论文|文章)"));

    fun matches(input: String): Boolean = trigger.containsMatchIn(input)

    companion object {
        /** Same order as the plugin's `position` values: first matching trigger wins. */
        fun matchTrigger(input: String): AiPromptTag? {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return null
            return entries.firstOrNull { it.matches(trimmed) }
        }
    }
}

/** Everything a prompt may reference, collected by the reader. */
data class AiPromptContext(
    val selection: String? = null,
    val clipboard: String? = null,
    /** PDF annotations as plain text, one per entry. */
    val annotations: List<String> = emptyList(),
    /** Item metadata (JSON) of the parent item. */
    val itemJson: String? = null,
    /** First user message of the conversation (plugin fallback `views.messages[0].content`). */
    val firstMessage: String? = null,
    /** Target language name for "Translate", e.g. "简体中文". */
    val translateTarget: String = "简体中文",
    /** Reply language for "AskPDF" (plugin uses `Zotero.locale`). */
    val replyLocale: String = "zh-CN",
)

object AiPrompts {

    /** Question used when a tag chip is tapped with an empty question box. */
    fun defaultQuestion(tag: AiPromptTag): String = when (tag) {
        AiPromptTag.ASK_PDF -> "请概括这篇论文的研究问题、核心方法、关键实验结果和局限性。"
        AiPromptTag.TRANSLATE, AiPromptTag.IMPROVE_WRITING -> ""
        AiPromptTag.CLIPBOARD -> "请解释这段内容。"
        AiPromptTag.ANNOTATIONS -> "请总结这些标注的要点。"
        AiPromptTag.SELECTION -> "请解释这段内容。"
        AiPromptTag.ITEM -> "请介绍这篇文献。"
    }

    /**
     * Expands [tag] into the prompt sent to the model, mirroring the plugin's tag templates.
     * Returns null when the tag has nothing to work on (e.g. "Translate" without text).
     */
    fun build(tag: AiPromptTag, rawInput: String, context: AiPromptContext): String? {
        val input = rawInput.trim().ifEmpty { defaultQuestion(tag) }
        return when (tag) {
            AiPromptTag.ASK_PDF -> """
                |You are a helpful assistant. The full text of the paper is provided in the system context, with page markers like [p.3].
                |Using the provided context information, write a comprehensive reply to the given query. Make sure to cite the pages using [p.N] notation after the reference. Use prior knowledge only if the given context didn't provide enough information.
                |
                |Answer the question: $input
                |
                |Reply in ${context.replyLocale}
            """.trimMargin()

            AiPromptTag.TRANSLATE -> {
                val text = rawInput.trim().removePrefix("翻译").trim()
                    .ifEmpty { context.selection.orEmpty().trim() }
                    .ifEmpty { context.firstMessage.orEmpty().trim() }
                if (text.isEmpty()) return null
                "Translate these content to ${context.translateTarget}:\n$text"
            }

            AiPromptTag.IMPROVE_WRITING -> {
                val text = rawInput.trim().removePrefix("润色").trim()
                    .ifEmpty { context.selection.orEmpty().trim() }
                    .ifEmpty { context.firstMessage.orEmpty().trim() }
                if (text.isEmpty()) return null
                "Below is a paragraph from an academic paper. Polish the writing to meet the " +
                        "academic style, improve the spelling, grammar, clarity, concision and " +
                        "overall readability. When necessary, rewrite the whole sentence. " +
                        "Furthermore, list all modification and explain the reasons to do so in " +
                        "markdown table. Paragraph: \"$text\""
            }

            AiPromptTag.CLIPBOARD -> {
                val clipboard = context.clipboard?.trim().orEmpty()
                if (clipboard.isEmpty()) return null
                "This is the content in my clipboard:\n$clipboard\n---\n$input"
            }

            AiPromptTag.ANNOTATIONS -> {
                if (context.annotations.isEmpty()) return null
                val numbered = context.annotations.mapIndexed { index, text -> "[${index + 1}] $text" }
                "These are PDF Annotation contents:\n${numbered.joinToString("\n")}\n\n" +
                        "Please answer me in the language of my question. Make sure to cite results " +
                        "using [number] notation after the reference. \nMy question is: $input"
            }

            AiPromptTag.SELECTION -> {
                val text = context.selection?.trim().orEmpty()
                    .ifEmpty { context.firstMessage.orEmpty().trim() }
                if (text.isEmpty()) return null
                "Read these content:\n$text\n---\n" +
                        "Answer me in the language of my question. This is my question: $input"
            }

            AiPromptTag.ITEM -> {
                val json = context.itemJson?.trim().orEmpty()
                if (json.isEmpty()) return null
                "This is a Zotero item presented in JSON format:\n$json\n\nBase on this JSON: $input"
            }
        }
    }

    /** System message: assistant persona, paper metadata and (optionally) the full text. */
    fun systemPrompt(paperSummary: String?, fulltext: String?): String {
        val builder = StringBuilder(
            "You are a helpful research assistant inside the Zotero reader on Android. " +
                    "Answer concisely and accurately. Unless asked otherwise, answer in the " +
                    "language of the user's question."
        )
        if (!paperSummary.isNullOrBlank()) {
            builder.append("\n\nThe user is reading this document:\n").append(paperSummary.trim())
        }
        if (!fulltext.isNullOrBlank()) {
            builder.append("\n\nFull text of the document:\n<<<\n").append(fulltext.trim()).append("\n>>>")
        }
        return builder.toString()
    }

    /**
     * Formats document-worker full text (pages separated by form feeds) with `[p.N]` markers and
     * truncates it to [maxChars]. Returns the text and whether it was truncated.
     */
    fun formatFulltext(rawText: String, maxChars: Int): Pair<String, Boolean> {
        val pages = rawText.split('\u000C')
        val builder = StringBuilder()
        var truncated = false
        for ((index, page) in pages.withIndex()) {
            val chunk = "[p.${index + 1}]\n${page.trim()}\n\n"
            if (builder.length + chunk.length > maxChars) {
                val remaining = maxChars - builder.length
                if (remaining > 200) {
                    builder.append(chunk, 0, remaining)
                }
                truncated = true
                break
            }
            builder.append(chunk)
        }
        return builder.toString().trim() to truncated
    }

    /**
     * Parses LLM connection settings pasted from the clipboard. Accepts `KEY=VALUE` / `KEY: VALUE`
     * lines (e.g. `DEEPSEEK_URL=...`, `OPENAI_BASE_URL=...`, `*_MODEL=...`, `*_KEY=...`) or a JSON
     * object with `url`/`endpoint`/`base_url`, `model`, `key`/`api_key`.
     */
    fun parseConnectionText(text: String): Triple<String?, String?, String?> {
        var endpoint: String? = null
        var model: String? = null
        var apiKey: String? = null
        val pairs = Regex("""["']?([A-Za-z_][A-Za-z0-9_\-]*)["']?\s*[:=]\s*["']?([^"'\s,}]+)["']?""")
        for (match in pairs.findAll(text)) {
            val key = match.groupValues[1].uppercase().replace('-', '_')
            val value = match.groupValues[2].trim()
            if (value.isEmpty()) continue
            when {
                key.endsWith("URL") || key.endsWith("ENDPOINT") || key == "API_BASE" || key == "BASE" ->
                    if (value.startsWith("http")) endpoint = endpoint ?: value

                key.endsWith("MODEL") -> model = model ?: value
                key.endsWith("KEY") || key.endsWith("TOKEN") || key.endsWith("SECRET") ->
                    apiKey = apiKey ?: value
            }
        }
        return Triple(endpoint, model, apiKey)
    }
}
