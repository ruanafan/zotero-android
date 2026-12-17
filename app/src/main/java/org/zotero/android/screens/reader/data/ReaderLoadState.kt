package org.zotero.android.screens.reader.data

import org.zotero.android.uicomponents.Strings

/** Why the reader couldn't show the document, in place of an endless loading indicator. */
sealed class ReaderLoadError {
    /** pdf.js couldn't parse the file: damaged, incompletely downloaded or not a PDF. */
    data class InvalidDocument(val details: String) : ReaderLoadError()

    /** The reader couldn't read the file. */
    data class MissingDocument(val details: String) : ReaderLoadError()

    /**
     * The document didn't finish opening within [ReaderLoadError.TIMEOUT_MS]. Usually the reader's
     * scripts failed in the WebView, so its package and version are shown.
     */
    data class Timeout(val webViewVersion: String?) : ReaderLoadError()

    /** The app couldn't prepare the document, e.g. its item or annotations couldn't be read. */
    data class Unknown(val details: String?) : ReaderLoadError()

    val messageRes: Int
        get() = when (this) {
            is InvalidDocument -> Strings.reader_load_error_invalid
            is MissingDocument -> Strings.reader_load_error_missing
            is Timeout -> Strings.reader_load_error_timeout
            is Unknown -> Strings.reader_load_error_unknown
        }

    val detailsText: String?
        get() = when (this) {
            is InvalidDocument -> details
            is MissingDocument -> details
            is Timeout -> webViewVersion?.let { "WebView: $it" }
            is Unknown -> details
        }?.takeIf { it.isNotBlank() }

    companion object {
        const val TIMEOUT_MS = 60_000L

        /** Maps the name of the exception pdf.js rejected its loading task with. */
        fun fromPdfJs(name: String, message: String): ReaderLoadError {
            return when (name) {
                "InvalidPDFException", "FormatError" -> InvalidDocument(message)
                "MissingPDFException", "ResponseException", "UnexpectedResponseException" ->
                    MissingDocument(message)

                else -> Unknown(listOf(name, message).filter { it.isNotBlank() }.joinToString(": "))
            }
        }
    }
}

/** The PDF is encrypted and the reader is waiting for its password. */
data class ReaderPasswordPrompt(val isRetry: Boolean)
