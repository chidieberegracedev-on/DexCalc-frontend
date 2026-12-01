# DexCalc Part B — Production evidence addendum (27 Nov 2026)

Use this addendum together with `DexCalc_PartB_Android_Thread_Attachment_Fix.md`. It contains facts verified against the currently deployed backend and the connected Supabase database. Treat these as diagnostic evidence, not permission to redesign the application.

## 1. Backend deployment is already live

The production Vercel project `dexcalculator-backend-` reports **READY** on 27 Nov 2026.

- Production alias: `https://dexcalculator-backend.vercel.app`
- Deployed commit: `8349d33a79c66d29e5334f4513c98a95c738afe1`
- Commit message: `Resolve library IDs from legacy attachment requests and expose stable poll message IDs`

The deployed backend already contains:

- `POST /api/v1/agent/start` accepts the preferred `attachments: [{ uploadId }]` representation. It also parses `{ id: "<uuid>" }` and a UUID string as library upload references.
- For legacy clients, `attachmentIds` is passed through `resolveAttachmentReferences()`: a valid conversation-scoped attachment ID for the current thread stays an `attachmentId`; a ready account-owned Library `uploadId` is converted into a thread-scoped attachment link.
- The backend resolves the resulting conversation-scoped attachment records before creating the run.
- `GET /api/v1/agent/status?runId=...` returns `threadId`, `conversationId`, and a top-level `messageId` once the assistant response is complete. It also returns `messages` without duplicating the current run's assistant row; the current answer is carried in `assistant` / `structuredResponse`.
- Library routes remain multiplexed through the existing status function: `resource=uploads`, `resource=upload-complete`, and `resource=upload`.
- Feedback and regeneration remain multiplexed through the existing start function using `action=feedback` and `action=regenerate`.

Do not add new serverless route files or change the backend contract just to work around a client mapping problem. First fix the Android request and state ownership.

## 2. Verified Library and attachment records

The most recent Library upload in the connected production database is:

- File: `1000000019.png`
- MIME: `image/png`
- Size: 139,932 bytes
- Upload status: `ready`
- Uploaded: 27 Nov 2026, 11:27:13 UTC

So the original image upload completed successfully. The same account upload was then linked as two separate conversation-scoped attachment records:

- First link: 27 Nov 2026, 11:27:44 UTC, to a thread titled `Analyze attached 1000000019.png`.
- Second link: 27 Nov 2026, 11:29:20 UTC, to a different thread titled `hi`.

Both attachment link rows have status `ready`, but their extraction status is still `pending`. The first thread has no saved user or assistant messages. In the second thread, the saved user message is `hi` and its persisted `content.attachments` array is empty. There is no saved user message in either of these two threads that records this PNG as an attachment.

**Interpretation:** the upload bytes reached the Library and the backend created thread-scoped links, but the attachment reference was not successfully correlated with the user message/run that should consume it. The Android app is likely losing or confusing `uploadId` and `attachmentId`, or changing the thread/request state between upload selection and Send. Trace the IDs end-to-end; do not infer success from the composer thumbnail or the Library item alone.

### Required Android identifier model

Keep the identifiers distinct in Kotlin:

- `uploadId`: permanent account-wide Library item ID. Keep this in the pending composer selection.
- `attachmentId`: thread-scoped ID returned by the backend after linking that upload to a particular conversation.

For a Library selection, the new message request must send `attachments: [{ "uploadId": "..." }]`. Do not pass a thread-scoped `attachmentId` from another conversation, thumbnail URL, preview URL, storage path, local URI or filename as the upload reference. Do not send both `attachments` and a stale `attachmentIds` array for the same selection.

## 3. Verified thread/message records and duplicate-display investigation

Production database records show two separate user submissions with the exact text `hi` on 27 Nov:

- One at 09:24:47 UTC in one thread with one `clientMessageId` and one run.
- One at 11:28:08 UTC in another thread with a different `clientMessageId` and another run.

Each run has exactly one persisted assistant message. These are separate server-side conversations/runs, not two assistant rows for one run. The timestamps are about two hours apart, so this database evidence alone does **not** prove that one tap dispatched twice. It does prove that the client created/used different thread and client-message identities for identical `hi` submissions.

The screenshots show repeated content/cards in the visible thread. Inspect both possible Android causes:

1. duplicate dispatch or accidental new-thread creation (Send arrow, IME action, voice send, retry, `LaunchedEffect`, collectors, observers, lifecycle restore); and
2. stale run/status completion being appended to whichever thread is currently visible instead of the thread that owns the run.

Do not deduplicate by answer text. Two legitimate conversations may have identical content.

## 4. Exact Android implementation areas to inspect

Inspect the current source before modifying it; the older architecture audit may no longer reflect the latest build. Trace these areas and any newer replacements:

- `app/src/main/java/com/example/agent/coordinator/AgentRunCoordinator.kt`: new-thread creation, `conversationId`, `clientMessageId`, pending-send persistence, send locking, retries, run polling, thread switching, active-run ownership, and `mergeMessagesSafely()` / assistant upsert.
- `app/src/main/java/com/example/agent/repository/AgentRepository.kt`: pending attachment model, upload IDs versus attachment IDs, `uploadAndFinalizeAttachment()`, attachment send serialization, local thread snapshot persistence and server reconciliation.
- `app/src/main/java/com/example/agent/model/AgentModels.kt`: `AgentAttachment`, `AgentMessage`, `AgentConversationThread`, `AgentStartRequest`, `AgentRun` normalization, `messageId`, and attachment JSON adapters.
- `app/src/main/java/com/example/agent/network/AgentApiService.kt` and `AgentApiClient.kt`: exact URL/query/body/header serialization and the existing bearer-token flow.
- `app/src/main/java/com/example/agent/viewmodel/AgentViewModel.kt`: repository wiring and one-action/one-dispatch ownership.
- `app/src/main/java/com/example/agent/ui/AgentResponseRenderer.kt`: attachment selection, composer chips, message rendering, and latest-message-only Retry visibility.
- `app/src/main/java/com/example/agent/sync/AgentSyncWorker.kt` (if present in the current build): recovery must reuse the same persisted `clientMessageId`, `threadId`, and `runId`; it must not enqueue a duplicate new send.

The latest source must be inspected because the previous renderer/architecture audit described an older SharedPreferences-only implementation, whereas a subsequent AI Studio report claimed Room v7 and WorkManager active-run recovery.

## 5. Required invariants

1. One user action creates exactly one pending submission and one `clientMessageId` UUID.
2. Persist `clientMessageId` and the chosen/current `conversationId` before dispatch. Network retry and process recovery reuse the same ID and same thread.
3. A Library item stays represented as `uploadId` until it is sent. The backend owns creation of the thread-scoped `attachmentId`.
4. Send selected Library items only through `attachments: [{ uploadId }]`; do not re-upload bytes.
5. Do not create a different thread because a status poll, retry or lifecycle callback fires.
6. Every active run stores its owning `threadId`. A late response may update only that thread's cached state, never the currently selected thread by accident.
7. Upsert the assistant response by top-level `messageId`; before it arrives, upsert the placeholder by `runId`. Start response and repeated status polls must update one message, not append duplicates.
8. Respect the backend rule: current assistant response appears once in `assistant` / `structuredResponse`, and is excluded from the `messages` history array for that same run. Do not append all of `assistant`, `structuredResponse`, `events`, and `messages` as separate chat messages.
9. Stop foreground polling after a terminal status. Background recovery resumes the same `runId` and upserts the same `messageId`.
10. Retry is visible only beneath the newest visible completed assistant reply in the active conversation. A newer user message removes Retry from the preceding assistant reply.

## 6. Required API-level tests

Use the real production Retrofit/OkHttp API client with HTTP-level mocks. Assert method, full path/query, auth header, body fields and response parsing. Add tests for:

- sending a Library upload ID through the preferred `attachments: [{ uploadId }]` field;
- confirming no second binary upload occurs for a Library item;
- ensuring a prior thread's `attachmentId` is never sent as the current thread's upload ID;
- empty Library (`200`, `uploads: []`) as a successful empty state;
- upload reserve → signed PUT → complete;
- one tap through Send and IME produces one pending send and one idempotency key;
- retry/WorkManager/process recovery reuses the original thread and `clientMessageId`;
- three polls of the same completed run produce one assistant bubble keyed by `messageId`;
- delayed completion from Thread A never mutates Thread B;
- latest-message-only Retry visibility.

Then validate on the installed Android app with: one fresh image upload, one existing Library image send, one file send, two rapid sends, switching threads while a run is active, and repeated status polling. Capture the safe HTTP status and backend error code for any failure; redact tokens and signed URLs.

## 7. Do not change

Do not redesign Agent Lab V3, the current chat layout, existing response blocks, the typing panel, font system, composer dimensions, upload sheet visuals or action-row icons. This is a send/thread identity and rendering reconciliation fix only.
