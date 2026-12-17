package org.zotero.android.screens.reader.translate

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.zotero.android.screens.reader.ReaderViewModel
import org.zotero.android.screens.reader.ReaderViewState
import org.zotero.android.screens.reader.ai.LlmConfigFields
import org.zotero.android.ai.data.LlmConfig
import org.zotero.android.translate.data.TranslateLanguage
import org.zotero.android.translate.data.TranslateServiceType
import org.zotero.android.translate.data.TranslateSettings
import org.zotero.android.uicomponents.Strings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderTranslateView(
    viewState: ReaderViewState,
    viewModel: ReaderViewModel,
) {
    val state = viewState.translation ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = viewModel::dismissTranslation,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = if (state.isEditingSettings) {
                        stringResource(Strings.reader_translate_settings)
                    } else {
                        stringResource(Strings.reader_translate_title) +
                                " · " + serviceName(state.settings.service) +
                                " → " + state.settings.targetLanguage.nativeName
                    },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconButton(onClick = viewModel::toggleTranslationSettings) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(Strings.reader_translate_settings),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (state.isEditingSettings) {
                TranslateSettingsForm(
                    initial = state.settings,
                    initialLlm = state.llm,
                    onSave = viewModel::saveTranslationSettings,
                    onCancel = viewModel::toggleTranslationSettings,
                )
            } else {
                TranslationResult(state = state, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun TranslationResult(
    state: ReaderTranslationState,
    viewModel: ReaderViewModel,
) {
    val context = LocalContext.current
    Text(
        text = stringResource(Strings.reader_translate_source),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SelectionContainer {
        Text(
            text = state.sourceText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
    }
    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

    when {
        state.isLoading -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(Strings.reader_translate_loading),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }

        state.error != null -> {
            Text(
                text = stringResource(Strings.reader_translate_failed, state.error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = viewModel::retryTranslation) {
                    Text(stringResource(Strings.reader_translate_retry))
                }
            }
        }

        state.result != null -> {
            SelectionContainer {
                Text(text = state.result, style = MaterialTheme.typography.bodyLarge)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = viewModel::retryTranslation) {
                    Text(stringResource(Strings.reader_translate_retry))
                }
                TextButton(onClick = {
                    viewModel.copyTranslation()
                    Toast.makeText(
                        context,
                        context.getString(Strings.reader_translate_copied),
                        Toast.LENGTH_SHORT
                    ).show()
                }) {
                    Text(stringResource(Strings.reader_translate_copy))
                }
            }
        }

        else -> {
            Text(
                text = stringResource(Strings.reader_translate_missing_config),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TranslateSettingsForm(
    initial: TranslateSettings,
    initialLlm: LlmConfig,
    onSave: (TranslateSettings, LlmConfig) -> Unit,
    onCancel: () -> Unit,
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    var llmDraft by remember(initialLlm) { mutableStateOf(initialLlm) }

    SectionLabel(stringResource(Strings.reader_translate_service))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TranslateServiceType.entries.forEach { service ->
            FilterChip(
                selected = draft.service == service,
                onClick = { draft = draft.copy(serviceId = service.id) },
                label = { Text(serviceName(service)) },
            )
        }
    }

    SectionLabel(stringResource(Strings.reader_translate_target_language))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TranslateLanguage.targets.forEach { language ->
            FilterChip(
                selected = draft.targetLanguageCode == language.code,
                onClick = { draft = draft.copy(targetLanguageCode = language.code) },
                label = { Text(language.nativeName) },
            )
        }
    }

    Spacer(Modifier.height(8.dp))
    when (draft.service) {
        TranslateServiceType.GOOGLE -> {
            Hint(stringResource(Strings.reader_translate_google_hint))
        }

        TranslateServiceType.DEEPL -> {
            SecretField(
                label = stringResource(Strings.reader_translate_api_key),
                value = draft.deeplApiKey,
                onValueChange = { draft = draft.copy(deeplApiKey = it) },
            )
            Hint(stringResource(Strings.reader_translate_deepl_hint))
        }

        TranslateServiceType.DEEPLX -> {
            UrlField(
                label = stringResource(Strings.reader_translate_endpoint),
                value = draft.deeplxEndpoint,
                onValueChange = { draft = draft.copy(deeplxEndpoint = it) },
            )
            Hint(stringResource(Strings.reader_translate_deeplx_hint))
        }

        TranslateServiceType.OPENAI_COMPATIBLE -> {
            Hint(stringResource(Strings.reader_translate_llm_shared_hint))
            LlmConfigFields(config = llmDraft, onChange = { llmDraft = it })
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onCancel) {
            Text(stringResource(Strings.reader_translate_cancel))
        }
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = { onSave(draft, llmDraft) },
            enabled = draft.missingConfiguration(llmDraft) == null,
        ) {
            Text(stringResource(Strings.reader_translate_save))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
        text = text,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        modifier = Modifier.padding(top = 4.dp),
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SecretField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
}

@Composable
private fun UrlField(label: String, value: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
    )
}

@Composable
private fun serviceName(service: TranslateServiceType): String {
    return stringResource(
        when (service) {
            TranslateServiceType.GOOGLE -> Strings.reader_translate_service_google
            TranslateServiceType.DEEPL -> Strings.reader_translate_service_deepl
            TranslateServiceType.DEEPLX -> Strings.reader_translate_service_deeplx
            TranslateServiceType.OPENAI_COMPATIBLE -> Strings.reader_translate_service_openai
        }
    )
}
