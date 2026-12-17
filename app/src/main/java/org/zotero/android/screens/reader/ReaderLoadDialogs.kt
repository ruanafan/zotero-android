package org.zotero.android.screens.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import org.zotero.android.uicomponents.Strings
import org.zotero.android.uicomponents.foundation.safeStringResource

/** Asks for the password of an encrypted PDF, which the reader waits for before it can open it. */
@Composable
internal fun ReaderPasswordDialog(viewState: ReaderViewState, viewModel: ReaderViewModel) {
    val prompt = viewState.passwordPrompt ?: return
    // Keyed by the prompt, so a wrong password clears the field for the next attempt.
    var password by rememberSaveable(prompt) { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val submit = {
        if (password.isNotEmpty()) {
            viewModel.submitPassword(password)
        }
    }
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = false),
        title = {
            Text(
                text = safeStringResource(Strings.settings_sync_password),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column {
                Text(
                    text = safeStringResource(
                        if (prompt.isRetry) Strings.pdf_locked_failed else Strings.pdf_locked_enter_password
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (prompt.isRetry) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    label = { Text(safeStringResource(Strings.settings_sync_password)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = submit, enabled = password.isNotEmpty()) {
                Text(safeStringResource(Strings.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::cancelPassword) {
                Text(safeStringResource(Strings.cancel))
            }
        },
    )
    LaunchedEffect(prompt) {
        focusRequester.requestFocus()
    }
}

/** Shown instead of an endless loading indicator when the document can't be opened. */
@Composable
internal fun ReaderLoadErrorDialog(viewState: ReaderViewState, viewModel: ReaderViewModel) {
    val error = viewState.loadError ?: return
    val details = error.detailsText
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = false),
        title = {
            Text(
                text = safeStringResource(Strings.reader_load_error_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column {
                Text(
                    text = safeStringResource(error.messageRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (details != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = viewModel::retryLoading) {
                Text(safeStringResource(Strings.retry))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::closeAfterLoadError) {
                Text(safeStringResource(Strings.close))
            }
        },
    )
}
