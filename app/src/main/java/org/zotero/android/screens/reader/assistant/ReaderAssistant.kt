package org.zotero.android.screens.reader.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.zotero.android.ai.AiPromptContext
import org.zotero.android.ai.AiPromptTag
import org.zotero.android.ai.AiPrompts
import org.zotero.android.ai.AiSettingsStore
import org.zotero.android.ai.LlmClient
import org.zotero.android.ai.data.AiSettings
import org.zotero.android.ai.data.ChatMessage
import org.zotero.android.ai.data.LlmConfig
import org.zotero.android.database.objects.FieldKeys
import org.zotero.android.database.objects.RItem
import org.zotero.android.screens.reader.ai.FulltextStatus
import org.zotero.android.screens.reader.ai.ReaderAiMessage
import org.zotero.android.screens.reader.ai.ReaderAiState
import org.zotero.android.screens.reader.data.ReaderAnnotation
import org.zotero.android.screens.reader.translate.ReaderTranslationState
import org.zotero.android.translate.TranslateService
import org.zotero.android.translate.TranslateSettingsStore
import org.zotero.android.translate.data.TranslateSettings
import org.zotero.android.uicomponents.Strings
import timber.log.Timber
import javax.inject.Inject

/** What a reader screen provides to the translation and AI assistant sheets. */
interface ReaderAssistantHost {
    /**
     * Plain text of the open document for AskPDF, pages separated by form feeds (`\f`), or `null`
     * when the document type isn't supported. Throws when extraction fails.
     */
    suspend fun assistantFulltext(): ReaderAssistantFulltext?

    /** Annotation texts and comments, `(p.<label>) "text" Comment: …`, of the selected annotation only if [onlySelected]. */
    fun assistantAnnotationTexts(onlySelected: Boolean): List<String>

    /** The item the document belongs to, for the paper summary and the `Item` prompt. */
    fun assistantParentItem(): RItem?
}

data class ReaderAssistantFulltext(val text: String, val totalPages: Int)

/** This annotation as one [ReaderAssistantHost.assistantAnnotationTexts] line, or `null` without text or comment. */
fun ReaderAnnotation.assistantText(): String? {
    val parts = listOfNotNull(
        text?.trim()?.takeIf { it.isNotEmpty() }?.let { "\"$it\"" },
        comment.trim().takeIf { it.isNotEmpty() }?.let { "Comment: $it" },
    )
    return if (parts.isEmpty()) null else "(p.$pageLabel) " + parts.joinToString(" ")
}

/**
 * Selection translation (port of windingwind/zotero-pdf-translate) and AI assistant (port of
 * MuiseDestiny/zotero-gpt), shared by the web reader and the native PDF reader. Its state is shown by
 * [org.zotero.android.screens.reader.translate.ReaderTranslateView] and
 * [org.zotero.android.screens.reader.ai.ReaderAiView]; `null` means the sheet is hidden.
 *
 * Call [attach] once from the owning ViewModel. Not thread-safe: call it on the main thread.
 */
class ReaderAssistant @Inject constructor(
    private val context: Context,
    private val translateService: TranslateService,
    private val translateSettingsStore: TranslateSettingsStore,
    private val llmClient: LlmClient,
    private val aiSettingsStore: AiSettingsStore,
) {
    private lateinit var scope: CoroutineScope
    private lateinit var host: ReaderAssistantHost

    private val _translation = MutableStateFlow<ReaderTranslationState?>(null)
    val translation: StateFlow<ReaderTranslationState?> = _translation.asStateFlow()

    private val _ai = MutableStateFlow<ReaderAiState?>(null)
    val ai: StateFlow<ReaderAiState?> = _ai.asStateFlow()

    fun attach(scope: CoroutineScope, host: ReaderAssistantHost) {
        this.scope = scope
        this.host = host
    }

    // region Selection translation

    private var translationJob: Job? = null

    fun translate(text: String?) {
        val sourceText = text?.takeIf { it.isNotBlank() } ?: return
        val settings = translateSettingsStore.get()
        val llm = aiSettingsStore.getLlm()
        _translation.value = ReaderTranslationState(
            sourceText = sourceText,
            settings = settings,
            llm = llm,
            isEditingSettings = settings.missingConfiguration(llm) != null,
        )
        if (settings.missingConfiguration(llm) == null) {
            runTranslation()
        }
    }

    fun retryTranslation() {
        runTranslation()
    }

    fun toggleTranslationSettings() {
        val state = _translation.value ?: return
        _translation.value = state.copy(isEditingSettings = !state.isEditingSettings)
    }

    fun saveTranslationSettings(settings: TranslateSettings, llm: LlmConfig) {
        translateSettingsStore.set(settings)
        aiSettingsStore.setLlm(llm)
        val state = _translation.value ?: return
        val saved = translateSettingsStore.get()
        val savedLlm = aiSettingsStore.getLlm()
        _translation.value = state.copy(settings = saved, llm = savedLlm, isEditingSettings = false)
        if (saved.missingConfiguration(savedLlm) == null) {
            runTranslation()
        }
    }

    fun dismissTranslation() {
        translationJob?.cancel()
        translationJob = null
        _translation.value = null
    }

    fun copyTranslation() {
        val result = _translation.value?.result ?: return
        copyToClipboard("Translation", result)
    }

    private fun runTranslation() {
        val state = _translation.value ?: return
        translationJob?.cancel()
        _translation.value = state.copy(isLoading = true, error = null, result = null)
        translationJob = scope.launch {
            var translated: String? = null
            var errorMessage: String? = null
            try {
                translated = translateService.translate(state.sourceText, state.settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "ReaderAssistant: selection translation failed")
                errorMessage = e.message ?: e::class.java.simpleName
            }
            val current = _translation.value ?: return@launch
            _translation.value = current.copy(isLoading = false, result = translated, error = errorMessage)
        }
    }

    // endregion

    // region AI assistant

    private var aiJob: Job? = null
    private var aiMessageIdCounter = 0L
    private var aiFulltextCache: String? = null

    /** Keeps the conversation of this reader session when the sheet is closed and reopened. */
    private var lastClosedAiState: ReaderAiState? = null

    fun openAiAssistant(selection: String? = null) {
        val current = _ai.value ?: lastClosedAiState
        val settings = aiSettingsStore.get()
        val newSelection = selection?.takeIf { it.isNotBlank() } ?: current?.selection
        _ai.value = (current ?: ReaderAiState(settings = settings)).copy(
            selection = newSelection,
            settings = settings,
            isEditingSettings = !settings.llm.isConfigured,
            notice = null,
        )
    }

    fun dismissAiAssistant() {
        aiJob?.cancel()
        aiJob = null
        val state = _ai.value ?: return
        lastClosedAiState = state.copy(
            isStreaming = false,
            isEditingSettings = false,
            messages = state.messages.map { it.copy(isStreaming = false) },
        )
        _ai.value = null
    }

    fun clearAiSelection() {
        val state = _ai.value ?: return
        _ai.value = state.copy(selection = null)
    }

    fun clearAiConversation() {
        aiJob?.cancel()
        val state = _ai.value ?: return
        lastClosedAiState = null
        _ai.value = state.copy(
            messages = emptyList(),
            isStreaming = false,
            includeFulltext = false,
            notice = null,
        )
    }

    fun toggleAiSettings() {
        val state = _ai.value ?: return
        _ai.value = state.copy(isEditingSettings = !state.isEditingSettings)
    }

    fun saveAiSettings(settings: AiSettings) {
        aiSettingsStore.set(settings)
        if (aiFulltextCache != null && settings.maxFulltextChars != _ai.value?.settings?.maxFulltextChars) {
            aiFulltextCache = null
        }
        val state = _ai.value ?: return
        val saved = aiSettingsStore.get()
        _ai.value = state.copy(
            settings = saved,
            isEditingSettings = false,
            fulltext = if (aiFulltextCache == null && state.fulltext is FulltextStatus.Loaded) {
                FulltextStatus.NotLoaded
            } else {
                state.fulltext
            },
        )
    }

    fun stopAiResponse() {
        aiJob?.cancel()
        aiJob = null
        val state = _ai.value ?: return
        _ai.value = state.copy(
            isStreaming = false,
            messages = state.messages.map { it.copy(isStreaming = false) },
        )
    }

    fun copyAiMessage(id: Long) {
        val message = _ai.value?.messages?.firstOrNull { it.id == id } ?: return
        copyToClipboard("AI answer", message.display)
    }

    /**
     * Sends [input] to the model. [tag] comes from a tapped chip; otherwise the plugin's trigger
     * expressions are matched against the input (e.g. "翻译 ...", "润色 ...", "本文 ...").
     */
    fun sendAiMessage(input: String, tag: AiPromptTag? = null) {
        val state = _ai.value ?: return
        if (state.isStreaming) return
        if (!state.settings.llm.isConfigured) {
            _ai.value = state.copy(isEditingSettings = true)
            return
        }
        val resolvedTag = tag ?: AiPromptTag.matchTrigger(input)
        val trimmedInput = input.trim()
        if (resolvedTag == null && trimmedInput.isEmpty()) return

        aiJob?.cancel()
        aiJob = scope.launch {
            var includeFulltext = state.includeFulltext
            if (resolvedTag?.needsFulltext == true) {
                if (!ensureAiFulltext()) return@launch
                includeFulltext = true
            }
            val current = _ai.value ?: return@launch
            val promptContext = buildAiPromptContext(current, trimmedInput)
            val content = if (resolvedTag != null) {
                AiPrompts.build(resolvedTag, trimmedInput, promptContext)
            } else {
                trimmedInput
            }
            if (content == null) {
                _ai.value = current.copy(notice = context.getString(Strings.reader_ai_tag_no_content))
                return@launch
            }
            val display = when {
                trimmedInput.isNotEmpty() -> trimmedInput
                resolvedTag != null -> AiPrompts.defaultQuestion(resolvedTag)
                    .ifEmpty { current.selection?.take(200).orEmpty() }

                else -> trimmedInput
            }
            val userMessage = ReaderAiMessage(
                id = ++aiMessageIdCounter,
                isUser = true,
                display = display,
                content = content,
                tagLabel = resolvedTag?.label,
            )
            val assistantMessage = ReaderAiMessage(
                id = ++aiMessageIdCounter,
                isUser = false,
                display = "",
                content = "",
                isStreaming = true,
            )
            val history = current.messages.filter { !it.isError && it.content.isNotBlank() }
                .takeLast(current.settings.historyMessages)
                .map {
                    ChatMessage(
                        if (it.isUser) ChatMessage.Role.USER else ChatMessage.Role.ASSISTANT,
                        it.content
                    )
                }
            val requestMessages = listOf(
                ChatMessage(
                    ChatMessage.Role.SYSTEM,
                    AiPrompts.systemPrompt(
                        paperSummary = aiPaperSummary(),
                        fulltext = if (includeFulltext) aiFulltextCache else null,
                    )
                )
            ) + history + ChatMessage(ChatMessage.Role.USER, content)

            _ai.value = current.copy(
                messages = current.messages + userMessage + assistantMessage,
                isStreaming = true,
                includeFulltext = includeFulltext,
                notice = null,
            )

            val answer = StringBuilder()
            var lastUiUpdate = 0L
            var errorText: String? = null
            try {
                llmClient.stream(current.settings.llm, requestMessages).collect { delta ->
                    answer.append(delta)
                    val now = System.currentTimeMillis()
                    if (now - lastUiUpdate > 60) {
                        lastUiUpdate = now
                        updateAiMessage(assistantMessage.id) {
                            it.copy(display = answer.toString(), content = answer.toString())
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "ReaderAssistant: AI request failed")
                errorText = e.message ?: e::class.java.simpleName
            } finally {
                val finalText = LlmClient.stripThinkingTags(answer.toString()).trim()
                val failed = errorText != null && finalText.isEmpty()
                updateAiMessage(assistantMessage.id) {
                    it.copy(
                        display = if (failed) {
                            context.getString(Strings.reader_ai_request_failed, errorText)
                        } else {
                            finalText
                        },
                        content = if (failed) "" else finalText,
                        isError = failed,
                        isStreaming = false,
                    )
                }
                _ai.value?.let { latest -> _ai.value = latest.copy(isStreaming = false) }
            }
        }
    }

    private fun updateAiMessage(id: Long, transform: (ReaderAiMessage) -> ReaderAiMessage) {
        val state = _ai.value ?: return
        _ai.value = state.copy(messages = state.messages.map { if (it.id == id) transform(it) else it })
    }

    /** Extracts (once per reader session) the document's full text through the host. */
    private suspend fun ensureAiFulltext(): Boolean {
        if (aiFulltextCache != null) return true
        val state = _ai.value ?: return false
        _ai.value = state.copy(fulltext = FulltextStatus.Loading)
        return try {
            val result = host.assistantFulltext()
            if (result == null) {
                _ai.value?.let { latest -> _ai.value = latest.copy(fulltext = FulltextStatus.Unsupported) }
                return false
            }
            val (text, truncated) = AiPrompts.formatFulltext(
                rawText = result.text,
                maxChars = state.settings.maxFulltextChars,
            )
            if (text.isBlank()) {
                throw IllegalStateException(context.getString(Strings.reader_ai_fulltext_empty))
            }
            aiFulltextCache = text
            _ai.value?.let { latest ->
                _ai.value = latest.copy(
                    fulltext = FulltextStatus.Loaded(
                        pages = result.totalPages,
                        chars = text.length,
                        truncated = truncated,
                    )
                )
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "ReaderAssistant: full text extraction failed")
            _ai.value?.let { latest ->
                _ai.value = latest.copy(fulltext = FulltextStatus.Failed(e.message ?: e::class.java.simpleName))
            }
            false
        }
    }

    private fun buildAiPromptContext(state: ReaderAiState, input: String): AiPromptContext {
        val clipboard = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        val onlySelected = Regex("(选中|选择的|选择|所选)").containsMatchIn(input)
        val target = translateSettingsStore.get().targetLanguage
        return AiPromptContext(
            selection = state.selection,
            clipboard = clipboard,
            annotations = host.assistantAnnotationTexts(onlySelected = onlySelected),
            itemJson = aiItemJson(),
            firstMessage = state.messages.firstOrNull { it.isUser }?.display,
            translateTarget = target.nativeName,
            replyLocale = java.util.Locale.getDefault().toLanguageTag(),
        )
    }

    private fun parentItem(): RItem? {
        return try {
            host.assistantParentItem()
        } catch (e: Exception) {
            Timber.w(e, "ReaderAssistant: can't read parent item for AI context")
            null
        }
    }

    private fun aiItemJson(): String? {
        val item = parentItem() ?: return null
        val json = JsonObject()
        json.addProperty("key", item.key)
        json.addProperty("itemType", item.rawType)
        item.fields.forEach { field ->
            if (field.value.isNotBlank()) json.addProperty(field.key, field.value)
        }
        val creators = JsonArray()
        item.creators.sortedBy { it.orderId }.forEach { creator ->
            creators.add(JsonObject().apply {
                addProperty("creatorType", creator.rawType)
                if (creator.name.isNotBlank()) {
                    addProperty("name", creator.name)
                } else {
                    addProperty("firstName", creator.firstName)
                    addProperty("lastName", creator.lastName)
                }
            })
        }
        json.add("creators", creators)
        return json.toString()
    }

    private fun aiPaperSummary(): String? {
        val item = parentItem() ?: return null
        fun field(key: String) = item.fields.firstOrNull { it.key == key }?.value?.takeIf { it.isNotBlank() }
        val authors = item.creators.sortedBy { it.orderId }.take(8).joinToString(", ") { creator ->
            creator.name.ifBlank { "${creator.firstName} ${creator.lastName}".trim() }
        }
        return listOfNotNull(
            item.displayTitle.takeIf { it.isNotBlank() }?.let { "Title: $it" },
            authors.takeIf { it.isNotBlank() }?.let { "Authors: $it" },
            field(FieldKeys.Item.date)?.let { "Date: $it" },
            field(FieldKeys.Item.publicationTitle)?.let { "Publication: $it" },
            field(FieldKeys.Item.abstractN)?.let { "Abstract: $it" },
        ).joinToString("\n").ifBlank { null }
    }

    // endregion

    private fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    /** Cancels running requests; call from the owning ViewModel's onCleared. */
    fun clear() {
        translationJob?.cancel()
        aiJob?.cancel()
    }
}
