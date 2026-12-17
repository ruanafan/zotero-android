package org.zotero.android.screens.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderLoadErrorTest {

    @Test
    fun mapsPdfJsLoadingTaskRejections() {
        // Names and messages as pdf.js 5 rejects its loading task with them in the reader.
        assertEquals(
            ReaderLoadError.InvalidDocument("Invalid PDF structure."),
            ReaderLoadError.fromPdfJs("InvalidPDFException", "Invalid PDF structure.")
        )
        assertEquals(
            ReaderLoadError.MissingDocument("Unexpected server response (404)"),
            ReaderLoadError.fromPdfJs("ResponseException", "Unexpected server response (404)")
        )
        assertEquals(
            ReaderLoadError.MissingDocument("Missing PDF"),
            ReaderLoadError.fromPdfJs("MissingPDFException", "Missing PDF")
        )
        assertEquals(
            ReaderLoadError.Unknown("UnknownErrorException: boom"),
            ReaderLoadError.fromPdfJs("UnknownErrorException", "boom")
        )
    }

    @Test
    fun hidesBlankDetails() {
        assertNull(ReaderLoadError.Unknown(details = null).detailsText)
        assertNull(ReaderLoadError.InvalidDocument(" ").detailsText)
        assertNull(ReaderLoadError.Timeout(webViewVersion = null).detailsText)
        assertEquals(
            "WebView: com.android.webview 114.0.5735.196",
            ReaderLoadError.Timeout("com.android.webview 114.0.5735.196").detailsText
        )
        assertEquals("x", ReaderLoadError.MissingDocument("x").detailsText)
    }
}
