# DexCalc Android — Part B Functional Hotfix

The latest device test shows that Part B is not functioning. Do not do another visual redesign. Do not rebuild the chat or typing panel. Fix the actual Android runtime wiring and prove each operation works.

## Evidence from the device

1. Tapping **Retry** shows `regenerateMessage not mocked` inside the chat error card. This strongly suggests the UI is reaching a mock/stub implementation or an unimplemented repository method instead of the production API implementation.
2. Tapping **Good response** leaves the icon unchanged and shows `Couldn't save feedback. Check your connection.`
3. Opening **Library** shows a connection error instead of the correct empty state or loaded items.
4. The `+`/basic upload path has not been proven with a real selected file.
5. The Retry icon must appear only below the final/latest visible assistant reply. Older assistant replies must never show it.

Treat these as functional defects. A passing UI preview or mocked unit test is not proof of a working feature.

## 1. Inspect before changing code

Search the entire Android project for:

- `regenerateMessage not mocked`
- `regenerateMessage(`
- `feedback`, `saveFeedback`, `rateMessage`
- `loadLibrary`, `getUploads`, `listUploads`
- `Mock`, `Fake`, `Demo`, `Stub`, `TODO`, `not implemented`, `throw NotImplementedError`
- the API base URL, Retrofit/Ktor service definitions, repository bindings and dependency-injection modules

Trace each button from its Compose click handler through ViewModel/use case, repository, API service, HTTP request, response parser and UI state. Identify which concrete repository is injected into the installed/debug app. Do not assume the class named `Real...` is the one currently used.

Find every implementation of the chat/API repository interface. No production-used method may have a default implementation that throws `not mocked`, `NotImplementedError`, or an equivalent placeholder. If a fake repository is retained for tests, it must implement every interface method; it must not be bound to the normal app runtime.

Before coding, report the actual root cause found in source. Then fix it. Do not stop after writing that report.

## 2. Production API wiring — exact contract

Read the current `docs/DEXCALC_UPLOAD_LIBRARY_AND_MESSAGE_ACTIONS_V1.md` in the backend repo. These are the deployed endpoints; do not use the old standalone `/uploads` or `/messages` paths.

Use the existing configured backend base URL and the current Supabase access-token provider. Add `Authorization: Bearer <current_access_token>` to DexCalc API requests. Refresh/restore the session through the app's existing auth mechanism when needed. Never hard-code tokens or introduce a second API base URL.

### Library list

`GET /api/v1/agent/status?resource=uploads&kind=all&limit=50`

Optional query fields: `kind=all|photo|file`, `q`, `cursor`, `limit`.

Expected successful JSON shape:

```json
{
  "ok": true,
  "uploads": [],
  "hasMore": false,
  "nextCursor": null
}
```

An empty `uploads` array with HTTP 200 is a successful empty library, **not** a network error. Show the empty state. Only show the error state for an actual HTTP/network/parse failure. Keep the backend's `error.code` and `error.message` in the failure result; do not collapse every failure into “connection error”.

### Reserve a new upload

`POST /api/v1/agent/status?resource=uploads`

JSON body:

```json
{
  "name": "receipt.jpg",
  "mime": "image/jpeg",
  "sizeBytes": 245760,
  "sha256": "64-character-lowercase-sha256-hex"
}
```

For a new upload, the API returns top-level `uploadId`, `uploadUrl`, `method`, and `headers`. For a duplicate it returns `deduplicated: true` and the existing item under `upload.uploadId`. Handle these two shapes explicitly; do not assume `uploadId` is always at the same nesting level.

### Upload bytes

For a non-duplicate, send the raw file bytes directly to the returned signed `uploadUrl` with the exact returned HTTP method and headers. This is a separate request to Supabase Storage, not a JSON request to Vercel. Do not route the signed URL through the DexCalc API base URL. Do not send an Authorization bearer token to the signed URL unless the returned upload contract explicitly requires it.

If `thumbnailUploadUrl` is present, PUT the JPEG preview to it using `thumbnailMethod` and `thumbnailHeaders`. The thumbnail is optional; its failure must not discard a successfully uploaded original. Never put a full-resolution file into the composer preview.

### Finalize upload

`POST /api/v1/agent/status?resource=upload-complete`

```json
{
  "uploadId": "<upload-uuid>",
  "sha256": "<locally-calculated-sha256>"
}
```

Do not mark the item ready or allow sending it until this call succeeds. On success, use `response.upload`. On an expired signed URL or interrupted upload, show a per-item Retry that starts a fresh reservation safely; never create duplicate composer chips.

### Resolve one item

`GET /api/v1/agent/status?resource=upload&uploadId=<upload-uuid>`

Use its fresh short-lived `upload.url` / `upload.thumbUrl` for previews. Never persist signed URLs as permanent message data.

### Soft delete

`DELETE /api/v1/agent/status?resource=upload&uploadId=<upload-uuid>`

Only call this when the user deletes an item from Library. Removing a composer chip must only remove the pending selection, not delete the library item.

### Send selected library items

Use the existing `POST /api/v1/agent/start` request and send:

```json
{
  "message": "Please review these files.",
  "conversationId": "<thread-uuid>",
  "clientMessageId": "<stable-uuid-for-this-send>",
  "attachments": [
    { "uploadId": "<library-upload-uuid>" }
  ]
}
```

Reuse the upload IDs. Do not upload library items a second time. Preserve the existing `attachmentIds` compatibility path only for old in-progress app data.

## 3. Fix Good response / Bad response

Both actions are POST requests to the existing endpoint:

`POST /api/v1/agent/start`

Good response:

```json
{
  "action": "feedback",
  "messageId": "<persisted-assistant-message-uuid>",
  "rating": "up"
}
```

Bad response:

```json
{
  "action": "feedback",
  "messageId": "<persisted-assistant-message-uuid>",
  "rating": "down"
}
```

Clear an existing rating by sending an explicit JSON null:

```json
{
  "action": "feedback",
  "messageId": "<persisted-assistant-message-uuid>",
  "rating": null
}
```

Important: do not let the serializer omit `rating` when clearing. The backend distinguishes explicit `null` from a missing field.

Use the stable assistant `messageId` from the start response, the completed run event or the thread-history DTO. Never send `runId`, `clientMessageId`, an index, a locally invented ID or a user-message ID. Good and Bad are mutually exclusive. Update the icon only after the backend returns HTTP 200; on failure, preserve the previous selection and show the actual safe error message. Restore saved `feedback` from history after reopening a thread.

## 4. Fix Retry / regenerate

The installed app must not call a mock-only method. Route Retry through the same production API client as the other agent requests:

`POST /api/v1/agent/start`

```json
{
  "action": "regenerate",
  "messageId": "<persisted-assistant-message-uuid>"
}
```

The backend recovers the original question and its attachments. The Android client must not invent a new question or submit an empty normal chat message. Process the returned normal run envelope, poll the run with the existing status mechanism, and replace the visible answer only when the replacement response has completed and has a new stable `messageId`. Keep the old reply visible while regeneration is in progress; do not append a fake error or a duplicate assistant response.

If the server returns a non-2xx response, show its safe `error.message` and log the HTTP status plus `error.code` in debug logs. Never show `regenerateMessage not mocked` in the production UI.

## 5. Retry icon visibility — newest message only

Keep Copy, Share, Read aloud, Good response and Bad response as the other response actions. Render the Retry icon only when all of these are true:

- The item is an assistant message.
- It is the newest visible message in the current conversation (not merely the last assistant message somewhere earlier in the list).
- It has completed successfully and has a persisted `messageId`.
- It is not currently regenerating.

All older assistant messages must not show Retry. If the newest conversation item is a user message, show no Retry icon under an earlier assistant message. While Retry is running, replace/disable the Retry affordance with the existing loading/thinking indicator. Once the replacement assistant response is committed, only that new final assistant message gets Retry.

Derive this from the actual ordered conversation list/state; do not use a hard-coded `index == 0` or `index == last` until you verify the list's ordering.

## 6. Fix the plus/upload flow

Verify that tapping `+` opens the actual Add to chat sheet and that Camera, Photos and Files use real Android capture/picker contracts. After a file is selected, execute the real upload sequence in section 2. No toast-only placeholder is accepted.

Keep the current input panel layout and current compact attachment row. Show upload progress and a removable X. The selected attachment must be sent from its verified `uploadId`, not just displayed as an image thumbnail.

## 7. Diagnostics — do not hide the real failure

For each of these operations, add a structured debug log (never log tokens, raw signed URLs, file bytes or private content):

- list library: method, path/query, HTTP status, safe error code, decoded item count
- reserve upload: HTTP status, dedupe/new result, safe error code
- signed PUT: response status, byte count, MIME
- complete upload: HTTP status and safe error code
- feedback: messageId presence/UUID validity, rating value, HTTP status/error code
- regenerate: messageId presence/UUID validity, runId returned, status and error code

Use the same production API client and auth injection used by normal messages. Add HTTP-level tests (MockWebServer or the existing equivalent) that assert the exact method, path, query string, JSON fields, headers and response parsing for each operation. Also test the fake repository separately if retained. A test that only calls a mocked method and returns a success object does not count as an API integration test.

## 8. Required acceptance test on the actual app

Run these with the actual app build and a signed-in test account, not just a Compose preview:

1. Open Library with an empty account. It must show the empty state, not a network error.
2. Select one photo from Photos. Verify reservation, signed PUT, completion, and a thumbnail in the composer.
3. Send the photo. Verify it appears in the chat thread and its user message contains attachment metadata.
4. Open Library again. The photo must appear there. Select it and Add; send it again without a second file-byte upload.
5. Select one PDF in Files. Verify the document card and page-one thumbnail where possible.
6. Tap Good response. Confirm HTTP 200 and persisted `feedback=up` after reopening the thread.
7. Tap Bad response. Confirm it replaces Good, then clear feedback and verify it returns to null.
8. Tap Retry on the newest completed assistant reply. Confirm it uses the real endpoint, completes, replaces that answer, and has a new messageId.
9. Verify older assistant replies have no Retry icon. Add a new user message and verify Retry disappears from the previous assistant reply while the new user message is latest.
10. Test a failed network request and verify the error state contains the actual safe backend error, not a generic fake “not mocked” error.

Run Gradle unit tests, the relevant HTTP/repository tests and build the APK. Report the actual changed source files, exact test counts, API calls verified and the device-only checks completed. Do not claim a feature works because its button responds or because a mock returned success.

## Scope reminder

This is a functional hotfix to the existing app. Do not redo the HTML prototype, chat screen, response blocks, calculator renderers, or typing panel layout. Fix runtime dependency injection, API calls, response parsing, state persistence and Retry visibility only where required for the listed features.
