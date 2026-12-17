# Fork features: selection translation + AI assistant

This fork of [zotero/zotero-android](https://github.com/zotero/zotero-android) adds two reader
features, ported natively (Kotlin) from two AGPL-3.0 Zotero desktop plugins:

| Feature | Ported from | Where |
|---|---|---|
| Selection translation (Google / DeepL API / self-hosted DeepLX / any OpenAI-compatible LLM) | [windingwind/zotero-pdf-translate](https://github.com/windingwind/zotero-pdf-translate) | `app/src/main/java/org/zotero/android/translate/`, `screens/reader/translate/` |
| AI assistant: streaming chat, prompt tags (AskPDF, Translate, Improve writing, Selection, Annotations, Item, Clipboard) with the plugin's Chinese trigger words | [MuiseDestiny/zotero-gpt](https://github.com/MuiseDestiny/zotero-gpt) | `app/src/main/java/org/zotero/android/ai/`, `screens/reader/ai/` |

Both work in the web-based reader (PDF, EPUB, HTML snapshots) and in the native PSPDFKit PDF
reader. The shared logic is `screens/reader/assistant/ReaderAssistant.kt`; each reader supplies a
`ReaderAssistantHost` (full text, annotation texts, parent item).

## PDF reader choice

PDFs open in the native PSPDFKit reader by default (Settings → **PDF reader**), which scrolls and
zooms faster than the WebView-based reader on most devices. Turning the switch off, or PSPDFKit
failing to initialize, opens PDFs in the web reader as upstream does. Links from notes to an
annotation or a cited page still open the web reader, which understands those locations.

Builds without a PSPDFKit license key (`BuildConfig.PSPDFKIT_KEY`, bound to the official
`org.zotero.android` package) run PSPDFKit in trial mode, which may show a watermark. The native
screen is upstream's legacy one: features that upstream adds only to the web reader don't reach it.

## Using it

- Select text → **翻译 / Translate** opens a bottom sheet with the translation.
- Select text → **问 AI / Ask AI**, or tap the ✨ button in the reader top bar, opens the AI assistant.
  In the native reader both items are in the text selection popup, after Highlight and Copy.
- The gear icon in either sheet edits settings. Endpoint, API key, model and temperature of the
  OpenAI-compatible LLM are shared by the assistant and the "LLM" translation service.
  "Import from clipboard" accepts `*_URL=` / `*_MODEL=` / `*_KEY=` lines or a JSON object.
- Endpoint accepts a full `.../chat/completions` URL, a versioned base (`https://api.deepseek.com/v1`,
  `https://qianfan.baidubce.com/v2`) or a bare host (`https://api.openai.com` → `/v1/...`).

## Differences from the desktop plugins

- **AskPDF** uses the PDF full text extracted on-device, by Zotero's bundled `document-worker`
  (`pdf.getFulltext`) in the web reader and by PSPDFKit (`PdfDocument.getPageText`) in the native
  reader, placed into the system context with `[p.N]` page markers and capped by
  "Max full-text characters". zotero-gpt's embeddings retrieval is not ported, so no embeddings
  API is needed.
- Not ported: zotero-gpt `#Items` (multi-item search), custom user tags, Markdown rendering,
  saving answers to notes; zotero-pdf-translate's other ~40 services, annotation/title translation,
  and its DeepL browser-extension impersonation ("deeplx" mode).
- Plain-HTTP endpoints are only allowed for `.local` / `home.arpa` hosts
  (`res/xml/network_security_config.xml`); use HTTPS for IPs/other hosts.
- API keys are stored in app-private SharedPreferences (`ZoteroAiPrefs`, `ZoteroTranslatePrefs`),
  not encrypted.

## Building

Follow the upstream CI order (`.github/workflows/android.yml`):

```bash
git submodule update --init --recursive --depth 1
for s in bundle_translators.py bundle_translation.py bundle_pdf-worker.py bundle_citation_proc.py bundle_csl_locales.py bundle_styles.py; do python3 scripts/$s; done
for s in bundle_utilities.sh bundle_reader.sh bundle_document-worker.sh bundle_note_editor.sh; do bash scripts/$s; done
./gradlew assembleDevDebug   # app/build/outputs/apk/dev/debug/app-dev-debug.apk
```

Optional, local only: pre-fill the LLM settings of a personal build through the git-ignored
`local.properties` (values become `BuildConfig.AI_DEFAULT_*` and are used until changed in the app;
anyone with that APK can extract the key, so do not distribute such a build):

```properties
ai.defaultEndpoint=https://qianfan.baidubce.com/v2/chat/completions
ai.defaultModel=deepseek-v4.1-flash
ai.defaultApiKey=...
```

## Tests

```bash
./gradlew :app:testDevDebugUnitTest --tests 'org.zotero.android.ai.*' --tests 'org.zotero.android.translate.*'
# live calls against a real endpoint (skipped unless set):
AI_TEST_URL=... AI_TEST_MODEL=... AI_TEST_KEY=... ./gradlew :app:testDevDebugUnitTest --tests '*LlmLive*'
```
