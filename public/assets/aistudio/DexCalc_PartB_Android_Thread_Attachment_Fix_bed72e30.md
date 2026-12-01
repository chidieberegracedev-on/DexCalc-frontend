# DexCalc Part B — Android thread and attachment hotfix

## Scope: fix behaviour only; do not redesign the application

Work in the existing Android/Kotlin source. Do not recreate Agent Lab V3, redesign the chat screen, replace response blocks, or move/restyle the composer. Keep the current UI. Fix the send pipeline, attachment ID mapping, thread scoping, and duplicate rendering.

## What the latest production evidence says

1. A Library upload can now complete and appear in the account library. Plain text messages also return successfully.
2. Sending a selected image/file can still fail with: `One or more attachments are not available to this account or conversation.`
3. Production message records show two identical `hi` submissions with the same response content but **different `thread_id` values and different `client_message_id` values**. Each run has one assistant row. This means the duplicate display is not two assistant rows within one run. The Android app is either dispatching the same action as two independent new conversations or allowing a completion from an older thread/run to appear in the currently open thread.
4. The backend has now been made backward-compatible: if an older client incorrectly places an account-library `uploadId` in `attachmentIds`, the server checks whether it is a ready upload owned by this account and links it to the active conversation. The server also accepts library refs in `attachments` as `{ "uploadId": "..." }`, `{ "id": "..." }`, or a UUID string.
5. The run status endpoint now returns a stable top-level `messageId` when the assistant reply has completed. Use it for upsert/deduplication.

Do not assume these backend changes are live until the production deployment reports READY. Confirm the deployed commit before testing.

## 1. Fix the attachment reference mapping

There are two different identifiers. Never confuse them:

- `uploadId`: account-wide Library item ID.
- `attachmentId`: conversation-scoped attachment ID returned/created when the upload is linked to a thread.

For a newly selected Library item, keep its `uploadId` in the pending composer attachment model. Do not substitute `thumbUrl`, `previewUrl`, storage path, local URI, or filename as the identifier.

Preferred send request:

```json
{
  "message": "What is in this image?",
  "conversationId": "<current-thread-uuid>",
  "clientMessageId": "<one-uuid-created-for-this-send>",
  "attachments": [
    { "uploadId": "<library-upload-uuid>" }
  ]
}
```

The backend still accepts `attachmentIds` for existing conversation-scoped IDs and now has a compatibility resolver for older builds that send a Library upload ID through that field. Still update Android to use the preferred `attachments: [{ uploadId }]` representation. Never pass an upload ID as an attachment ID in internal Kotlin types.

For a Library item, do not upload the file bytes a second time. It is already in private storage. Link it to the active conversation using its `uploadId` when sending.

## 2. Verify the upload pipeline end-to-end

Keep the already-working account Library upload flow intact. Verify each operation separately:

- Reserve: `POST /api/v1/agent/status?resource=uploads` with `name`, `mime`, `sizeBytes`, and optional SHA-256.
- PUT the bytes directly to the exact signed `uploadUrl` returned by the backend, using the returned method and headers.
- If a `thumbnailUploadUrl` is returned, PUT the JPEG thumbnail to that URL with the returned headers. Do not mistake the thumbnail upload for the original file upload.
- Finalize: `POST /api/v1/agent/status?resource=upload-complete` with `{ "uploadId": "..." }`.
- List Library: `GET /api/v1/agent/status?resource=uploads&kind=all&limit=50`.

Treat HTTP 200 with `uploads: []` as a successful empty Library, not a network failure. Show a genuinely empty-state message only when the request succeeds with no items. Show the error state only for an actual HTTP/network/decoding failure.

When the user chooses an image already in Library, attach its `uploadId` to the message. Do not call the reserve/upload/complete sequence again.

## 3. Fix duplicate send dispatch and thread identity

Trace every entry point to `sendMessage`: send arrow, keyboard IME action, voice submission, retry, and any `LaunchedEffect`/observer callback. A single user action must dispatch exactly one start request.

Required behaviour:

- Generate one `clientMessageId` UUID when a new user submission is first created.
- Persist that ID with the pending submission before the network call.
- Reuse the exact same `clientMessageId` for network retries, WorkManager recovery, and process-restoration retries. Never generate a fresh ID for a retry of the same pending send.
- Generate or select one `conversationId` for the current chat and preserve the returned server `threadId`. Do not create a new conversation ID for each polling attempt or duplicate callback.
- Disable/reject a second send while the same submission is in flight. Do not let both the button and keyboard handlers dispatch it.
- Once a start request returns a `threadId`/`conversationId`, store it before starting polling.
- Do not silently create a second thread when retrying the same submission.

The production database evidence shows the repeated `hi` replies came from different conversation IDs and different client message IDs. Therefore inspect the Android thread creation, submission persistence, and event/polling ownership—not just the message bubble composable.

## 4. Keep polling results inside their owning thread

Every active run must carry both `runId` and `threadId` in local state. When polling `GET /api/v1/agent/status?runId=<runId>`:

- Associate the response with the thread ID stored for that run.
- Update that thread's state only. Never append the result to whichever conversation happens to be open when the response arrives.
- If the user switches conversations, an old poll may update its own saved thread cache, but it must not mutate the newly selected conversation's visible message list.
- Cancel or detach a poll from the visible screen when its thread is no longer active; persisted/background recovery can continue separately.

On thread selection, load that thread's messages by its exact `threadId`. Do not merge messages from another thread just because the text or run output is identical.

## 5. Deduplicate assistant rendering by stable identity

The status endpoint may return the same completed assistant response on more than one poll. That is intentional; it allows recovery after a lost response. Android must update an existing message, not append another copy.

Use the stable top-level `messageId` now included in completed status responses. Also associate an in-flight assistant placeholder with its `runId` until `messageId` arrives.

Rules:

- Maintain an upsert operation keyed by `messageId`.
- If `messageId` is not available yet, upsert the in-flight placeholder by `runId`.
- The `POST /agent/start` response and repeated status responses may describe the same assistant reply. They must update the same UI item.
- Render the current run's answer from one source at a time. Do not separately append `assistant`, `structuredResponse`, `events`, and `messages` as four independent assistant messages.
- The backend intentionally excludes the current run's assistant row from the `messages` history array while returning the current answer in `assistant`/`structuredResponse`. Preserve that rule in the client mapper.
- Stop normal polling after the run reaches a terminal state. Recovery may poll again later, but it must upsert the same `messageId`.
- Do not deduplicate by answer text. Two different user submissions can legitimately produce identical answers; use IDs and thread ownership.

## 6. Completed-response action row

Keep the existing icons and design. Only the newest visible assistant reply in the active conversation may show Retry. Older assistant replies must not show Retry. A new user message makes the previous assistant reply ineligible. During regeneration, show a loading state on that same reply; after replacement, the new assistant message becomes the newest eligible message.

Feedback and regeneration should use the real backend contracts:

- Feedback: `POST /api/v1/agent/start` with `{ "action":"feedback", "messageId":"...", "rating":"up" }` or `rating:"down"`; clear with `rating:null`.
- Regenerate: `POST /api/v1/agent/start` with `{ "action":"regenerate", "messageId":"..." }`.

Never call an unimplemented mock named `regenerateMessage`. Use the real authenticated API repository.

## 7. Add tests that reproduce these exact failures

Add unit/integration tests for:

1. A Library image is sent with `uploadId`, linked to the active thread, and resolved as a ready attachment.
2. A Library ID accidentally arriving through legacy `attachmentIds` is normalized and still works.
3. A different user's upload ID is rejected; a deleted or pending upload cannot be attached.
4. Empty Library returns success and displays the empty state.
5. Two quick UI triggers for the same pending send produce one `clientMessageId` and one logical user message.
6. A retry reuses the original `clientMessageId` rather than creating a second run.
7. Polling the same completed run three times produces one assistant bubble with one `messageId`.
8. A delayed status response from Thread A cannot be appended to Thread B after the user switches conversations.
9. Two separate threads containing the same question remain separate and never get merged by message text.
10. Retry is shown only on the newest visible assistant reply.

Run the Android unit tests and APK build. Then test on a real device using one image selected from Library, one new image upload, two rapid sends, thread switching while a run is active, and repeated status polling. Report the actual API status/error body for any remaining failure, with tokens and signed URLs redacted.

## 8. Required completion report

Return:

- Exact Kotlin files changed.
- Root cause for the attachment send failure.
- Root cause for the duplicate/conversation-crossing reply.
- Test commands and real pass counts.
- APK build result.
- Confirmation that one Library image was successfully sent and understood by the agent.
- Confirmation that repeated polling did not create another visible assistant message.
- Confirmation that a delayed response from another thread did not appear in the active thread.

Do not report completion based only on a successful compile or mocked repository tests. Preserve the current chat layout and all existing response-block behaviour.
