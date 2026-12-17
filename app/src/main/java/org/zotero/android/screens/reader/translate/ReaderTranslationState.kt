package org.zotero.android.screens.reader.translate

import org.zotero.android.ai.data.LlmConfig
import org.zotero.android.translate.data.TranslateSettings

/** State of the selection translation bottom sheet. `null` in [org.zotero.android.screens.reader.ReaderViewState] means hidden. */
data class ReaderTranslationState(
    val sourceText: String,
    val settings: TranslateSettings,
    /** Shared LLM configuration (used by the LLM translation service). */
    val llm: LlmConfig,
    val result: String? = null,
    val error: String? = null,
    val isLoading: Boolean = false,
    val isEditingSettings: Boolean = false,
)
