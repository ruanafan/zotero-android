package org.zotero.android.screens.reader.ai

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import org.zotero.android.ai.AiPrompts
import org.zotero.android.ai.LlmClient
import org.zotero.android.ai.data.LlmConfig
import org.zotero.android.uicomponents.Strings

/** Endpoint / API key / model / temperature fields of the shared OpenAI-compatible LLM. */
@Composable
internal fun LlmConfigFields(
    config: LlmConfig,
    onChange: (LlmConfig) -> Unit,
) {
    val context = LocalContext.current
    var showKey by remember { mutableStateOf(false) }
    var temperatureText by remember(config.temperature) { mutableStateOf(config.temperature.toString()) }

    Column(modifier = Modifier.fillMaxWidth()) {
        TextButton(
            modifier = Modifier.padding(top = 4.dp),
            onClick = {
                val text = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
                    ?.coerceToText(context)?.toString().orEmpty()
                val (endpoint, model, apiKey) = AiPrompts.parseConnectionText(text)
                if (endpoint == null && model == null && apiKey == null) {
                    Toast.makeText(context, Strings.reader_ai_import_failed, Toast.LENGTH_SHORT).show()
                } else {
                    onChange(
                        config.copy(
                            endpoint = endpoint ?: config.endpoint,
                            model = model ?: config.model,
                            apiKey = apiKey ?: config.apiKey,
                        )
                    )
                    Toast.makeText(context, Strings.reader_ai_import_done, Toast.LENGTH_SHORT).show()
                }
            },
        ) {
            Text(stringResource(Strings.reader_ai_import_clipboard))
        }
        OutlinedTextField(
            modifier = Modifier.fillMaxWidth(),
            value = config.endpoint,
            onValueChange = { onChange(config.copy(endpoint = it)) },
            label = { Text(stringResource(Strings.reader_translate_endpoint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            supportingText = {
                if (config.endpoint.isNotBlank()) {
                    Text(
                        text = stringResource(
                            Strings.reader_ai_resolved_url,
                            LlmClient.chatCompletionsUrl(config.endpoint)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
        )
        OutlinedTextField(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            value = config.apiKey,
            onValueChange = { onChange(config.copy(apiKey = it)) },
            label = { Text(stringResource(Strings.reader_translate_api_key)) },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) {
                    Text(
                        stringResource(
                            if (showKey) Strings.reader_ai_hide_key else Strings.reader_ai_show_key
                        )
                    )
                }
            },
        )
        OutlinedTextField(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            value = config.model,
            onValueChange = { onChange(config.copy(model = it)) },
            label = { Text(stringResource(Strings.reader_translate_model)) },
            singleLine = true,
        )
        OutlinedTextField(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            value = temperatureText,
            onValueChange = { text ->
                temperatureText = text
                text.toDoubleOrNull()?.let { onChange(config.copy(temperature = it.coerceIn(0.0, 2.0))) }
            },
            label = { Text(stringResource(Strings.reader_ai_temperature)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        Text(
            modifier = Modifier.padding(top = 4.dp),
            text = stringResource(Strings.reader_translate_openai_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
