# AI Studio Prompt — DexCalc Agent Part C

You are updating the existing DexCalc Android application (Kotlin + Jetpack Compose). Implement the attached **DexCalc Agent — Rich Prose, Document References and Cross-Device Threads** specification against the existing Android source.

## Non-negotiable scope

This is a focused frontend implementation. Do not recreate Agent Lab V3, redesign the full chat screen, replace the composer, change the existing upload flow, or rebuild existing response cards. Preserve the top bar, themes, approval flow, tool execution, thought timeline, calculator/chart/diagram/website/download cards and current action icons. Implement only the specified rich-text improvements, copy-card treatment, document-reference renderer, thread sync, jump-to-latest button and user-bubble sizing/expansion.

## Before editing

1. Inspect the actual Kotlin source and current dependency-injection bindings. Do not assume an audit report describes the newest checkout.
2. Inspect `AgentModels.kt`, `AgentStage1And2Renderers.kt`, `AgentResponseRenderer.kt`, `AgentRepository.kt`, `AgentApiService.kt`, `AgentApiClient.kt`, `AgentViewModel.kt`, `AgentRunCoordinator.kt`, Room entities/DAOs and navigation/activity lifecycle wiring.
3. Confirm the current backend base URL, auth token provider and all endpoint DTO shapes from the attached implementation contract.
4. Identify what already exists and what must be added. Do not duplicate existing repository, renderer, cache or preview functionality.
5. Return a concise plan and exact source-file list, then implement the work. Do not stop after the plan.

## Required changes

### 1. Gemini-inspired rich prose

Upgrade the paragraph renderer/parser so paragraph blocks can present readable Markdown with:

- `**bold**`, `*italic*`, inline code and safe HTTPS links.
- H1/H2/H3-style section headings.
- Ordinary `-` / `*` bullet lists and `1.` / `1)` numbered lists rendered as unboxed editorial text, not the existing rounded List card.
- Paragraph spacing from blank lines and preserved intentional line breaks.
- Indented continuation/sub-bullet lines.

Use 17sp Inter body text with roughly 1.55–1.6 line height. Retain the existing unboxed heading/paragraph visual style. Keep `list` cards for special structured collections such as nested action items, statuses and checklists. Parse inline emphasis inside list lines and headings. Malformed Markdown must degrade safely to literal text. Preserve strict HTTPS link validation.

Do not flatten/reorder the response `blocks[]`. Interleave prose and special cards in their original order.

### 2. Copyable output and code cards

Use existing `copy_card` blocks for stories, emails, letters, bios, captions, scripts and reusable templates. Render `plain_text` and `markdown` in Inter (not monospace), with a restrained warm-neutral/bronze-tinted card surface, a small label such as STORY / EMAIL / BIO / TEMPLATE, and a working Copy action. Copy the exact `copy.text` value; do not copy labels or metadata. Do not wrap ordinary explanations in copy cards.

Keep actual source code, SQL, JSON, HTML, CSS and configuration in `code` blocks. Add syntax highlighting for the language supplied by the backend (Kotlin, TypeScript/JavaScript, Python, JSON, SQL, HTML, CSS, Bash, etc.), with theme-aware token colours. Preserve horizontal scrolling, text selection and Copy. Never execute generated code.

### 3. Existing Library document-reference card

Implement the new `document_reference` response block exactly as specified in the attached backend contract. The block carries verified metadata and an exact Library resource identity only; it must not contain file bytes, a storage path or a signed URL.

On tap, resolve a fresh URL:

- Uploaded file: `GET /api/v1/agent/status?resource=upload&uploadId=<resourceId>`; use `upload.url` and `upload.thumbUrl`.
- Generated artifact: `POST /api/v1/agent/artifacts/resolve` with `{ "artifactId": "<resourceId>" }`.

Never persist signed URLs in Room or message history. Refresh them on expiry.

Render a compact reference card in the assistant message. Tapping it opens a rounded draggable bottom sheet initially about 60–70% screen height. Support PDF preview using a private cached file and Android `PdfRenderer`; image preview with zoom; safe text/Markdown/CSV/JSON previews; and FileProvider-based open/download fallback for Office or unsupported binary formats. Never load an untrusted uploaded file as HTML in a WebView. Handle deleted/unauthorized items gracefully.

### 4. Account-wide thread and message synchronization

The backend already exposes the account-scoped list and history endpoints. Wire them through the existing authenticated API client and current Supabase user access token.

Thread list:

`GET /api/v1/agent/status?threads=1&limit=50`

Older thread pages:

`GET /api/v1/agent/status?threads=1&limit=50&beforeUpdatedAt=<cursor.updatedAt>&beforeId=<cursor.id>`

Thread history:

`GET /api/v1/agent/status?threadId=<threadId>&limit=50`

Older messages:

`GET /api/v1/agent/status?threadId=<threadId>&limit=50&beforeCreatedAt=<cursor.createdAt>&beforeId=<cursor.id>`

Implement the synchronization lifecycle:

- After session restore/sign-in, fetch account thread list.
- Refresh when History opens, a thread opens, the app resumes, auth account changes and network connectivity returns.
- Use local Room/cache data for offline display, but reconcile with backend when connected.
- Key local cache by authenticated account ID; clear/switch active in-memory state on account changes.
- Keep incognito threads local-only; backend excludes them from cross-device history.
- Use cursor pagination, not unbounded history fetches.
- Sort messages chronologically by `createdAt ASC`, then stable ID; sort threads by `updatedAt DESC`.
- Upsert assistant responses by `messageId`, in-flight placeholders by `runId`, and optimistic user messages by `clientMessageId`. Never deduplicate by text.
- Recover `activeRuns[]` by both `runId` and owning `threadId`. A delayed Thread A poll must never append into the currently visible Thread B.
- Render the live run response once; do not append the same response again from history.

### 5. Jump-to-latest button

When the user scrolls upward away from the bottom, show a circular, semi-transparent floating down-arrow near the lower-right of the chat feed. Hide it at the bottom. Tapping it animates to the latest message, including during streaming. Keep it above the composer and keyboard insets, and do not cover response actions/cards.

### 6. User message bubbles

- Right-align bubbles with a maximum width of about 60% of available chat content width.
- Keep short messages naturally sized.
- For messages exceeding about 10 rendered lines, show a 10-line collapsed preview and a small expand/collapse affordance.
- Expansion displays the original full text; never truncate or mutate persisted content.
- Key expansion state by stable message ID.

## Required regression and live verification

Add tests for:

1. Markdown headings, paragraphs, bullet lists, numbered lists, bold, italic, inline code, links and malformed markers.
2. Ordinary Markdown lists render unboxed; special `list` blocks retain their existing card behaviour.
3. Copy cards render as readable prose and copy exact Markdown/text.
4. Syntax-coloured code cards for JSON and TypeScript copy exact source and never execute code.
5. Uploaded-PDF and generated-artifact document references resolve fresh signed links only on tap.
6. Expired, deleted and unauthorized document references.
7. Cross-device account thread discovery and history loading.
8. Account switching without cache leakage; incognito excluded.
9. Cursor pagination without duplicate/reordered messages.
10. Delayed poll from Thread A cannot update Thread B.
11. Repeated completed polling creates one assistant bubble by `messageId`.
12. Jump-to-latest visibility and action.
13. User bubble width and 10-line expand/collapse behaviour.

Run all relevant Android unit tests, API/repository tests and a clean APK build. Then test with two real signed-in devices using the same account. Report exact changed files, test counts, build result and actual two-device verification. Do not claim success from compilation or mocks alone.

## Completion report

Return:

- What existed already and what was added.
- Exact Kotlin files changed.
- API endpoints and response fields used.
- Tests run and actual pass/fail counts.
- APK build result.
- Results of the two-device account sync test.
- Any unsupported file preview formats or remaining limitations.

Do not change backend endpoints or invent new JSON fields. The backend contract and document-reference schema are being versioned separately; keep Android wire models aligned with the attached contract.
