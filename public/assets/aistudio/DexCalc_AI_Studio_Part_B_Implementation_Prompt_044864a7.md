# DexCalc Android — Part B implementation prompt

You are updating the **existing DexCalc Android app** (Kotlin + Jetpack Compose). This is a targeted implementation, not a redesign or a rebuild.

## Scope boundary — do not cross this

`Agent_Lab_v3.html` is a visual prototype/reference only. The existing DexCalc Android application is the source of truth. Do **not** recreate the whole HTML prototype in Android. Do **not** replace or redesign the existing chat screen, conversation structure, response blocks, calculator/chart/artifact renderers, existing copy behaviour, or typing/input panel layout.

Only implement:
1. The bottom sheet and full-screen Library opened by the existing `+` button.
2. Real photo/file upload and library selection using the published backend contract.
3. Compact attachment previews in the composer and in the conversation thread.
4. Reply-body font family, size and whole-block typing effect.
5. The six real actions beneath each completed assistant reply.

Inspect the actual Android source before changing it. Reuse the app's current API client, authentication, thread model, message persistence, WorkManager upload/background handling, navigation and theme. Do not introduce duplicate systems or guess class names. Preserve the app's existing dark/light theme integration; do not add a mock theme switch.

## API contract is authoritative

Read `docs/DEXCALC_UPLOAD_LIBRARY_AND_MESSAGE_ACTIONS_V1.md` in the backend repository before coding. It is the source of truth for every new endpoint, request field, response field, error and limit. Do not invent endpoints or JSON keys. The Vercel Hobby project is limited to 12 Serverless Functions, so library operations are multiplexed through the existing status function and response actions through the existing start function. Use these exact routes:
- Reserve upload: `POST /api/v1/agent/status?resource=uploads`
- Finalize upload: `POST /api/v1/agent/status?resource=upload-complete`
- List/search/filter library: `GET /api/v1/agent/status?resource=uploads&kind=&q=&cursor=&limit=`
- Resolve one library item: `GET /api/v1/agent/status?resource=upload&uploadId=...`
- Soft-delete one library item: `DELETE /api/v1/agent/status?resource=upload&uploadId=...`
- Save/clear feedback: `POST /api/v1/agent/start` with `action: "feedback"`, `messageId`, `rating` and optional `reason`
- Regenerate reply: `POST /api/v1/agent/start` with `action: "regenerate"` and `messageId`
Do not call standalone `/uploads` or `/messages` routes.

Use the existing configured API base URL, not a new hard-coded host. Authenticated calls must use the current Supabase access token. Never store or send permanent storage paths, raw signed URLs, Supabase service keys or OpenAI keys in a message.

Important identifiers:
- `uploadId` is the account-wide library item ID.
- `attachmentId` is the conversation-scoped attachment reference returned by the backend.
- New library sends use `attachments: [{ "uploadId": "..." }]`.
- The backend still accepts the older `attachmentIds` field for compatibility with the existing app.
- Every new message must keep a stable `clientMessageId` UUID across retries of that same send. Generate a new one for a genuinely new message.

## 1. Plus button: Add to chat sheet

Change only what the existing `+` button opens. It should open a rounded-bottom sheet with a grab handle, title **Add to chat**, and close control.

Use the prototype's arrangement:
- Three equal tiles: Camera, Photos, Files.
- A full-width row below: **From library**, with subtitle **Photos and files you've uploaded before**.

Use real Android capture/picker contracts. Camera must launch capture, Photos must launch the visual media/photo picker, and Files must launch the system document picker. Do not show a toast pretending the picker/upload worked. After a real selection, use the backend flow below.

## 2. Upload flow and library

For each newly selected item:
1. Calculate file name, MIME, byte size and SHA-256 locally.
2. Call `POST /api/v1/agent/status?resource=uploads` with JSON metadata.
3. If the response says `deduplicated: true`, use the returned `upload.uploadId` and do not upload bytes again.
4. Otherwise PUT the file bytes directly to the returned `uploadUrl` using the exact `method` and `headers` in the response. Do not send file bytes to the Vercel API.
5. If `thumbnailUploadUrl` is present, generate a JPEG preview up to 512 KiB and PUT it using the returned thumbnail method and headers. For PDF, render page one with Android `PdfRenderer`; for images, generate a resized thumbnail. A missing optional thumbnail must fall back to a file tile or image preview, never a broken image.
6. Call `POST /api/v1/agent/status?resource=upload-complete` with `uploadId` and the calculated SHA-256.
7. Add the verified item to the composer as a removable attachment chip.

Keep upload progress and failure state per item. A visible upload-progress indicator should use DexCalc's green accent. Do not use an orange accent just because the screenshot shows an orange progress ring.

### Library screen

The Library is a full-screen page sliding in from the right, not another half-height sheet. Include:
- Back button and **Library** heading.
- Segmented filter: All, Photos, Files.
- Two-column grid.
- Image items show the backend's `thumbUrl`; file items show file icon, name, type and size.
- Multi-select with a circular check affordance. Selecting/deselecting several items is supported.
- Bottom search pill, and a white **Add N** action only when one or more items are selected.
- Call `GET /api/v1/agent/status?resource=uploads&kind=&q=&cursor=&limit=` for search/filter/pagination. Use `nextCursor` and `hasMore`; never assume the full library fits in one page.
- Provide quiet empty state, loading state, and plain-language error state with Retry.

When the user taps **Add N**, add selected `uploadId`s to the composer. Reusing a library entry must never re-upload the underlying bytes.

## 3. Composer attachment previews

Keep the existing typing panel's dimensions, layout, padding and behaviour unchanged. Only use the current attachment-preview area above the input.

Render compact preview items similar to the supplied screenshot:
- Image: rounded thumbnail, around 64–76dp square, crop to fill; show upload progress over it when uploading.
- Document: compact file card/chip with type icon/label, truncated filename and optional size.
- Each item has a visible remove X. Removing it removes that item from the pending message, not from the user's library.
- Several items may scroll horizontally within the current preview row.
- Tapping an image preview opens a full-screen zoomable image view. Tapping a document opens a safe temporary cached copy through Android's system viewer/FileProvider flow.

Never place full-resolution image content inside the typing panel.

## 4. Attachment rendering in conversation history

Store only IDs and safe display metadata in the local message model. Use the message attachment preview metadata returned by thread history or resolve the item's signed preview URL again when it expires. Signed URLs are short-lived and must not become permanent message data.

### One image
- Render as a compact, right-aligned attachment bubble.
- Rounded corners, cropped image, no distortion.
- Target about half the available chat width (roughly 45–55%), with a sensible max width around 220dp on a phone.
- Keep height restrained; use a consistent crop/aspect ratio rather than expanding to full-screen width.
- Tap opens the full-screen zoomable image viewer.

### Multiple images
- Render individual thumbnails in a grid; **do not flatten them into one combined collage bitmap**.
- Two through four images: two columns.
- Five through eight images: three columns.
- Keep the group visually compact, aligned with the user message, with rounded corners and consistent spacing. Every tile remains independently tappable.

### Documents
- Render a compact document preview card, not the full document contents inline. Show file-type icon/marker (e.g. PDF, DOCX, XLSX, MD), truncated filename, and size/type where available.
- Keep the same compact card in the composer and the conversation thread, with a slightly larger thread version.
- Tap opens the authenticated preview/document using a fresh signed URL and safe cache/FileProvider handling.
- Clean temporary files after use/expiry. Handle unavailable/expired previews with a clear fallback card and retry.

If a message has both photos and documents, preserve the association with that message. Keep the photo thumbnails grouped and document cards readable; do not mix their labels into a fake collage.

## 5. Reply text: font and typing effect

Apply this to the plain reply body only. Do not globally resize every existing block or alter the layout of cards and calculators.
- Use the existing Inter typeface from the design reference (or the project's bundled Inter font if already installed).
- Main reply body: 17sp with about 1.6 line height.
- Secondary/caption text: 14–15sp.
- Chips and table text: around 15sp.
- Nothing meaningful below 13sp.
- Preserve heading hierarchy and all existing block spacing and rendering behaviour.

The current backend delivers a validated structured response as a completed result; it does not yet provide live model-token streaming. Therefore, when a complete text block arrives, reveal it smoothly with the handoff's rule: about three characters every 10ms, then settle to the exact full string. Do not invent or expect a `text_delta` endpoint/event that the contract does not provide.

Auto-scroll only while the reader is already at the bottom (use a small bottom threshold). If the user has scrolled upward, do not pull the view down while text is revealed. Respect Android's remove-animations preference: reveal instantly when animations are disabled. Do not type the block label or duplicate the `summaryText` preview.

## 6. Six actions below completed assistant replies

After every completed assistant reply, display six muted 40dp icon buttons, in this exact order:

1. **Copy** — copy reply text only (not block labels or block names) to clipboard; show toast `Copied`.
2. **Share** — open Android's native share sheet with the reply text.
3. **Read aloud** — use Android TextToSpeech. Tapping again stops speech. Icon is green while speaking.
4. **Good response** — toggle green/filled and call `POST /api/v1/agent/start` with `{ "action": "feedback", "messageId": "...", "rating": "up" }`. Tapping again sends `{ "action": "feedback", "messageId": "...", "rating": null }`.
5. **Bad response** — toggle filled and call `POST /api/v1/agent/start` with `{ "action": "feedback", "messageId": "...", "rating": "down" }`. Optional reason collection can be deferred.
6. **Retry** — call `POST /api/v1/agent/start` with `{ "action": "regenerate", "messageId": "..." }`. Show the existing thinking/loading state while it runs and replace the visible answer when the new response is complete.

Use the stable assistant `messageId` from the start response, completed status event or history DTO. Do not use runId or clientMessageId as the message identifier in these action requests. Good and Bad are mutually exclusive. Restore saved feedback from the history DTO when reopening a thread. Hide all six actions while that assistant reply is still running.

## 7. Error handling and resilience

- Show backend plain-language error messages; do not show raw Supabase or storage errors.
- Handle a signed URL expiring: call `GET /api/v1/agent/status?resource=upload&uploadId=...` to resolve a fresh URL from the upload ID, then retry once.
- Do not mark an upload as complete until `POST /api/v1/agent/status?resource=upload-complete` verifies it.
- Prevent duplicate sends and duplicate local attachment chips.
- Preserve existing WorkManager/background upload and conversation recovery architecture. Do not assume a WorkManager job can execute while Android is in the true Force Stop state; recover on next launch.
- Preserve account isolation. On sign-out/account switch, clear in-memory pending selections and load the new account's library only.
- Never treat prototype sample library entries or toast-only picker flows as production implementation.

## 8. Required validation before reporting completion

Run existing unit tests and add tests for:
- Plus sheet opens and closes without changing the typing panel.
- Camera, Photos and Files launch their real system flows.
- New upload uses init → signed PUT → complete, with visible progress and retry.
- Duplicate hash returns the existing library item without uploading again.
- Library supports search, filter, paging, multi-select and Add N.
- Library attachments are sent as uploadId references and not re-uploaded.
- Single image preview has right alignment, half-width crop, rounded corners and tap-to-zoom.
- Multiple images use individual 2/3-column thumbnails, not one collage image.
- Document preview cards show metadata and open in the Android viewer.
- Reply text uses Inter 17sp and the typewriter/reduced-motion/auto-scroll rules.
- All six actions work; feedback persists and regenerates by messageId.
- Existing response blocks, chat layout and typing panel remain unchanged.

Inspect the actual diff and run the app on a real Android device/emulator. Do not say complete based on a successful Gradle build alone. Report changed files, test results and any device-only checks still outstanding.
