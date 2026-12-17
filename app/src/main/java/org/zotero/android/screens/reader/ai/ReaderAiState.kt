package org.zotero.android.screens.reader.ai

import org.zotero.android.ai.data.AiSettings

/** State of the AI assistant bottom sheet. `null` in the reader view state means hidden. */
data class ReaderAiState(
    /** Text selected in the document when the assistant was opened (context for prompts). */
    val selection: String? = null,
    val messages: List<ReaderAiMessage> = emptyList(),
    val isStreaming: Boolean = false,
    val fulltext: FulltextStatus = FulltextStatus.NotLoaded,
    /** Whether the full text is pinned into the system context (set by "AskPDF"). */
    val includeFulltext: Boolean = false,
    val settings: AiSettings,
    val isEditingSettings: Boolean = false,
    /** Non-message error, e.g. a tag that had nothing to work on. */
    val notice: String? = null,
)

data class ReaderAiMessage(
    val id: Long,
    val isUser: Boolean,
    /** What is shown in the chat bubble. */
    val display: String,
    /** What is sent to the model (expanded tag prompt for user messages). */
    val content: String,
    val tagLabel: String? = null,
    val isError: Boolean = false,
    val isStreaming: Boolean = false,
)

sealed interface FulltextStatus {
    data object NotLoaded : FulltextStatus
    data object Loading : FulltextStatus
    data class Loaded(val pages: Int, val chars: Int, val truncated: Boolean) : FulltextStatus
    data class Failed(val message: String) : FulltextStatus
    data object Unsupported : FulltextStatus
}
