package org.zotero.android.screens.reader.ai

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.zotero.android.ai.AiPromptTag
import org.zotero.android.ai.data.AiSettings
import org.zotero.android.screens.reader.ReaderViewModel
import org.zotero.android.screens.reader.ReaderViewState
import org.zotero.android.uicomponents.Strings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderAiView(
    viewState: ReaderViewState,
    viewModel: ReaderViewModel,
) {
    val state = viewState.ai ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = viewModel::dismissAiAssistant,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            Header(state = state, viewModel = viewModel)
            if (state.isEditingSettings) {
                AiSettingsForm(
                    initial = state.settings,
                    onSave = viewModel::saveAiSettings,
                    onCancel = viewModel::toggleAiSettings,
                )
            } else {
                Chat(state = state, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun Header(state: ReaderAiState, viewModel: ReaderViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(
                    if (state.isEditingSettings) Strings.reader_ai_settings else Strings.reader_ai_title
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            if (!state.isEditingSettings && state.settings.llm.model.isNotBlank()) {
                Text(
                    text = state.settings.llm.model,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!state.isEditingSettings && state.messages.isNotEmpty()) {
            IconButton(onClick = viewModel::clearAiConversation) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = stringResource(Strings.reader_ai_clear),
                )
            }
        }
        IconButton(onClick = viewModel::toggleAiSettings) {
            Icon(
                imageVector = Icons.Filled.Settings,
                contentDescription = stringResource(Strings.reader_ai_settings),
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Chat(
    state: ReaderAiState,
    viewModel: ReaderViewModel,
) {
    var input by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val lastMessage = state.messages.lastOrNull()
    LaunchedEffect(state.messages.size, lastMessage?.display?.length) {
        if (state.messages.isNotEmpty()) {
            listState.scrollToItem(state.messages.size - 1, scrollOffset = Int.MAX_VALUE / 2)
        }
    }

    ContextBar(state = state, viewModel = viewModel)

    LazyColumn(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.messages.isEmpty()) {
            item {
                Text(
                    text = stringResource(Strings.reader_ai_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(state.messages, key = { it.id }) { message ->
            MessageBubble(message = message, viewModel = viewModel)
        }
    }

    state.notice?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(AiPromptTag.entries) { tag ->
            AssistChip(
                enabled = !state.isStreaming,
                onClick = {
                    viewModel.sendAiMessage(input, tag)
                    input = ""
                },
                label = { Text(tag.label) },
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            modifier = Modifier.weight(1f),
            value = input,
            onValueChange = { input = it },
            placeholder = { Text(stringResource(Strings.reader_ai_input_hint)) },
            maxLines = 4,
        )
        Spacer(Modifier.width(8.dp))
        if (state.isStreaming) {
            TextButton(onClick = viewModel::stopAiResponse) {
                Text(stringResource(Strings.reader_ai_stop))
            }
        } else {
            Button(
                enabled = input.isNotBlank(),
                onClick = {
                    viewModel.sendAiMessage(input)
                    input = ""
                },
            ) {
                Text(stringResource(Strings.reader_ai_send))
            }
        }
    }
}

@Composable
private fun ContextBar(state: ReaderAiState, viewModel: ReaderViewModel) {
    val selection = state.selection
    if (selection != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(8.dp)
                )
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(Strings.reader_ai_selection_context, selection),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = viewModel::clearAiSelection) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(Strings.reader_ai_clear),
                )
            }
        }
    }
    val fulltextText = when (val fulltext = state.fulltext) {
        FulltextStatus.NotLoaded -> null
        FulltextStatus.Loading -> stringResource(Strings.reader_ai_fulltext_loading)
        is FulltextStatus.Loaded -> stringResource(
            if (fulltext.truncated) Strings.reader_ai_fulltext_loaded_truncated else Strings.reader_ai_fulltext_loaded,
            fulltext.pages,
            fulltext.chars,
        )

        is FulltextStatus.Failed -> stringResource(Strings.reader_ai_fulltext_failed, fulltext.message)
        FulltextStatus.Unsupported -> stringResource(Strings.reader_ai_fulltext_unsupported)
    }
    if (fulltextText != null) {
        Row(
            modifier = Modifier.padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (state.fulltext == FulltextStatus.Loading) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = fulltextText,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.fulltext is FulltextStatus.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun MessageBubble(message: ReaderAiMessage, viewModel: ReaderViewModel) {
    val context = LocalContext.current
    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .align(if (message.isUser) Alignment.CenterEnd else Alignment.CenterStart)
                .widthIn(max = 520.dp)
                .background(
                    color = when {
                        message.isError -> MaterialTheme.colorScheme.errorContainer
                        message.isUser -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    shape = RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            message.tagLabel?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (message.isStreaming && message.display.isEmpty()) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                SelectionContainer {
                    Text(text = message.display, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (!message.isUser && !message.isStreaming && !message.isError && message.display.isNotEmpty()) {
                TextButton(
                    modifier = Modifier.align(Alignment.End),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    onClick = {
                        viewModel.copyAiMessage(message.id)
                        Toast.makeText(context, Strings.reader_translate_copied, Toast.LENGTH_SHORT).show()
                    },
                ) {
                    Text(stringResource(Strings.reader_translate_copy))
                }
            }
        }
    }
}

@Composable
private fun AiSettingsForm(
    initial: AiSettings,
    onSave: (AiSettings) -> Unit,
    onCancel: () -> Unit,
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    var historyText by remember(initial) { mutableStateOf(initial.historyMessages.toString()) }
    var fulltextText by remember(initial) { mutableStateOf(initial.maxFulltextChars.toString()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 16.dp),
    ) {
        LlmConfigFields(config = draft.llm, onChange = { draft = draft.copy(llm = it) })
        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
        OutlinedTextField(
            modifier = Modifier.fillMaxWidth(),
            value = historyText,
            onValueChange = { text ->
                historyText = text
                text.toIntOrNull()?.let { draft = draft.copy(historyMessages = it) }
            },
            label = { Text(stringResource(Strings.reader_ai_history_messages)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        OutlinedTextField(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            value = fulltextText,
            onValueChange = { text ->
                fulltextText = text
                text.toIntOrNull()?.let { draft = draft.copy(maxFulltextChars = it) }
            },
            label = { Text(stringResource(Strings.reader_ai_max_fulltext_chars)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onCancel) {
                Text(stringResource(Strings.reader_translate_cancel))
            }
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = draft.llm.isConfigured,
                onClick = { onSave(draft) },
            ) {
                Text(stringResource(Strings.reader_ai_save))
            }
        }
    }
}
