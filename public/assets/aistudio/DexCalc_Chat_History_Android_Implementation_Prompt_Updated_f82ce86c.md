# DexCalc Chat History Redesign — Android Implementation Prompt

> **Backend-aligned revision — December 1, 2026.** This version incorporates the backend chat-history implementation currently on PR #16 (`feature/chat-history-backend`, head `1b4f43c0f7125c441603643d2ba2a88a6d6d33ed`). The PR is open and unmerged, and its Supabase migration has not been applied to the live database. Treat the backend branch as the intended API contract, but verify its current state before integration. Do not rebuild its completed features or claim that they are live in production.

You are upgrading the existing DexCalc Android app's AI Chat History experience. I am attaching **`DexCalc · Chat history.html`** as the visual and interaction reference. Treat that HTML as the target design, but treat the existing Android app and backend repositories as the source of truth for architecture, data, security, and existing behavior.

## 1. Objective

Implement the redesigned Chat History experience in the native Android app using the existing Kotlin + Jetpack Compose architecture. Deliver a production-ready, fully wired experience—not a static mockup.

The HTML demonstrates a right-side chat-history panel that opens over the current chat/home screen, expands to full width, and contains active chats, pinned chats, Projects, Archived chats, search, multi-select actions, contextual actions, confirmation sheets, and undo feedback.

**Do not implement this screen as a WebView.** Recreate it with Compose components and the app's established state, repository, Room, networking, navigation, theme, and testing patterns.

The task is specifically the Chat History redesign. Preserve the existing AI chat composer, message rendering, tool execution, attachments, active-run recovery, voice features, and other unrelated screens. Do not replace the working chat experience with the HTML's simplified home/composer mockup.

## 2. Repositories and preflight inspection

Inspect the real current code before editing. The known repositories are:

- Android: `chidieberegracedev-on/DexCalc-frontend`
- Backend: `chidieberegracedev-on/dexcalculator-backend-`

Relevant Android areas include:

- `AgentChatsHistoryScreen.kt`
- `AgentViewModel.kt`
- `AgentRunCoordinator.kt`
- `AgentRepository.kt`
- `AgentApiService.kt`
- `AgentApiClient.kt`
- `AgentModels.kt`
- `AgentChatEntities.kt` / `AgentChatDao`
- Room database version and migrations
- navigation / chat host that opens and closes history
- related UI, repository, sync, and acceptance tests

Relevant backend areas include:

- `api/v1/agent/status.ts`
- `src/server/agent-history.ts`
- `src/server/agent-runtime.ts`
- `supabase/migrations/20261201150000_agent_chat_history_organization.sql`
- `tests/agent-v2/agent-history.test.ts`

### 2.1 Backend implementation baseline — already coded

The chat-history backend upgrade has been implemented on this branch and must be treated as the intended integration contract:

- Repository: `chidieberegracedev-on/dexcalculator-backend-`
- Branch: `feature/chat-history-backend`
- Pull request: [#16 — Add persistent DexCalc chat history organization](https://github.com/chidieberegracedev-on/dexcalculator-backend-/pull/16)
- Head commit: `1b4f43c0f7125c441603643d2ba2a88a6d6d33ed`
- PR base: `main` at `6b594df2501af52952b40c3aeb78901d398c44ca`
- PR state at this revision: open, not merged
- Files changed by the backend PR: `api/v1/agent/status.ts`, `src/server/agent-history.ts`, `supabase/migrations/20261201150000_agent_chat_history_organization.sql`, and `tests/agent-v2/agent-history.test.ts`

The backend branch already adds:

- Owner-scoped active, archived, and project conversation reads.
- Project listing and project creation, including atomic creation plus moving selected chats.
- Server-side active-chat search across thread titles and visible message text.
- Rename, pin/unpin, archive/unarchive, move/remove-from-project, and single/bulk delete actions.
- A five-pin server-enforced limit, serialized per account to prevent concurrent requests exceeding the cap.
- Incognito exclusion from the history library, search, and management mutations.
- Additive database schema and SQL functions while reusing the existing `/api/v1/agent/status` function; no additional Vercel function file is introduced.

**Important rollout state:** the PR is not merged into `main`, and the migration has not been applied to the live Supabase database. A feature-branch preview build is not proof that the live database schema is ready. Before runtime testing, inspect the PR and deployment state again. Do not apply the migration to production or merge the PR as part of Android implementation unless the user explicitly authorizes those release actions.

Before editing Android, inspect the exact PR head or a newer approved backend commit, read the route and SQL migration, confirm the branch/commit still exists, and compare it with the actual Android DTOs and calls. Do not assume the backend changes are present on `main` or in production. Produce a short internal inventory of actual Android files, existing API calls, DTOs, Room columns, and tests. Avoid duplicating backend functionality that is already implemented on the feature branch.

## 3. Existing capabilities to preserve

The current system already has substantial chat-history infrastructure. Preserve and reuse it:

- Account-scoped cloud conversation records and cross-device discovery.
- Incognito conversations excluded from account-wide history.
- Thread list ordering by recent activity.
- Cursor-based pagination of thread lists.
- Thread message retrieval and older-message pagination.
- Active-run discovery and conversation re-entry/reconciliation.
- Room cache scoped by account, plus account-switch isolation.
- Local search fallback and backend search client plumbing where already present.
- Existing rename/delete UI callbacks and repository/coordinator methods where they exist.
- Existing error handling that keeps cached history visible when the network is unavailable.

Do not regress pending submissions, current conversation state, active runs, attachments, message IDs, local draft-thread migration, or the existing sync contract.

## 4. Backend API contract to integrate — do not rebuild it

The backend feature branch already closes the previously identified search/rename/delete route mismatches and adds chat organization. Android work must integrate with this contract rather than implement a second store or a parallel API.

### 4.1 Database model already added by the backend branch

Migration: `supabase/migrations/20261201150000_agent_chat_history_organization.sql`

It is additive and introduces:

- `public.agent_projects`: UUID ID, `user_id`, unique case-insensitive project name per user, `created_at`, `updated_at`; project names are 1–40 characters after normalization.
- `agent_threads.archived_at`: nullable timestamp.
- `agent_threads.pinned_at`: nullable timestamp.
- `agent_threads.project_id`: nullable UUID.
- A composite `(project_id, user_id)` foreign key to `(agent_projects.id, user_id)` so a thread cannot be attached to another account's project.
- Partial indexes for active, archived, pinned, and project-scoped conversation queries.
- RLS on `agent_projects`; authenticated users receive own-row read access, while server-side service-role functions perform mutations.
- SQL functions: `set_agent_thread_pin`, `manage_agent_threads`, `create_agent_project`, `list_agent_projects`, and `search_agent_threads`.

The existing backend route derives the user ID from its authenticated request context. Android must never send a trusted `user_id` or attempt to bypass this authorization path.

### 4.2 Exact read routes and response behavior

All these routes are served by the existing authenticated `GET /api/v1/agent/status` endpoint. Responses are private and `no-store`.

**Active chats**

`GET /api/v1/agent/status?mode=threads&limit=50`

Optional pagination parameters: `beforeUpdatedAt` and `beforeId` must be supplied together. `limit` is an integer from 1 to 100; default 50.

The current route response includes `mode: "thread_list"`, `threads`, `pinnedThreads`, `hasMore`, `nextCursor`, and `serverTime`. Each history thread has:

- `id`
- `title`
- `createdAt`
- `updatedAt`
- `archivedAt` (nullable)
- `pinnedAt` (nullable)
- `projectId` (nullable)

**Pinned-list integration detail:** the first active page includes pinned threads in both `threads` and `pinnedThreads` for compatibility with older clients. `pinnedThreads` is separately capped at five and ordered by pin time. The first-page `threads` array is `[...pinnedThreads, ...regularThreads]`; the cursor and `hasMore` apply to the unpinned regular list. Android must render pinned rows once in the Pinned section and filter those IDs out of the ordinary active section. Do not advance the regular-chat cursor based on the pinned rows.

**Archived-count contract discrepancy — must be resolved:** `getAgentHistoryThreadsPage()` calculates `archivedCount` for the active bucket, and the PR description says the active response returns it, but the current `mode=threads` route serializer omits `archivedCount`. Do not assume the field is available. Add the minimal backend fix on the existing backend feature branch (serialize `archivedCount: page.archivedCount` in the active-list JSON response and add a route/contract test), or explicitly report it as a backend blocker if backend edits are not in scope. Until that fix is present and verified, do not fabricate a count or fetch every archived page just to derive one; show the Archived entry without a count.

**Archived chats**

`GET /api/v1/agent/status?mode=archived&limit=50`

Uses the same paired pagination parameters. The response mode is `archived_threads`; archived rows are returned in `threads`, with `hasMore`, `nextCursor`, `serverTime`, and no pinned rows. Do not expect the archived-page response to carry an accurate `archivedCount`; the active-list response is the source currently used for the Archived entry count.

**Projects**

`GET /api/v1/agent/status?mode=projects`

Response: `{ ok: true, mode: "projects", projects: [...] }`. Each project contains `id`, `name`, `createdAt`, `updatedAt`, and `threadCount`. `threadCount` counts active, non-incognito chats; archived chats are not included in this count.

**Chats in a project**

`GET /api/v1/agent/status?mode=project&projectId=<uuid>&limit=50`

Uses the same paired pagination parameters. Response mode is `project_threads`; includes `projectId`, `threads`, `hasMore`, `nextCursor`, and `serverTime`.

**Search**

`GET /api/v1/agent/status?mode=search&q=<query>&limit=50`

Search requires 2–120 characters after normalization; limit is 1–100, default 50. It searches active non-incognito conversations by title and visible message text (`is_hidden = false`). Archived chats and incognito chats are excluded. Results contain thread metadata only; there is no message snippet, archived-search mode, or pagination in the current contract (`hasMore: false`, `nextCursor: null`). Do not send an invented `scope=archived` parameter and do not assume archived remote search exists. In the Archived view, search only the archived rows already loaded/cached unless a separately approved backend contract is added.

Preserve the existing `threadId` history retrieval and `runId` status-polling modes exactly.

### 4.3 Exact mutation contract

All history mutations use authenticated `POST /api/v1/agent/status` with a JSON body containing `action`. The route returns `{ ok: true, ...result }` on success.

Supported actions:

- `rename_thread`: `{ action: "rename_thread", threadId, title }`. Returns `{ action, thread }`, where `thread` is the canonical history metadata object. Titles are normalized and limited to 60 characters.
- `pin_thread` / `unpin_thread`: `{ action, threadId }`. Returns `{ action, result: { threadId, pinnedAt, pinCount, pinLimit } }`. Pin limit is five for every account in the current backend.
- `archive_thread` / `archive_threads`: use `threadId` for one item or `threadIds` for a batch. Returns `{ action, result: { action, affectedCount, threads } }`.
- `unarchive_thread` (also accepts `unarchive_threads`): use `threadId` or `threadIds`; returns the same managed-action result shape.
- `move_thread` / `move_threads`: use `threadId` or `threadIds` and include `projectId`. A UUID moves the chat(s) into that project; **`projectId: null` explicitly removes them from a project**. Omitting `projectId` is invalid. Returns `{ action, result: { action, affectedCount, threads } }`.
- `delete_thread` / `delete_threads`: use `threadId` or `threadIds`. Returns `{ action, deletedIds }`.
- `create_project`: `{ action: "create_project", name, threadIds? }`. Project name is 1–40 characters after normalization. Optional `threadIds` moves those threads into the newly created project in the same SQL transaction. Returns `{ action, project, movedThreadIds }`; `project` includes `id`, `name`, `createdAt`, `updatedAt`, and `threadCount`.

Bulk actions accept at most 100 unique valid UUIDs. Server-side SQL RPCs perform archive, unarchive, move, delete, and create-plus-move operations transactionally. The server validates ownership and rejects incognito IDs. Do not send local-only draft IDs to these endpoints.

The route currently also recognizes the aliases `bulk_archive`, `bulk_move`, and `bulk_delete`; use the canonical action names above in new Android code unless compatibility with an existing client requires an alias.

### 4.4 Mutation semantics and errors Android must respect

- Archiving clears `pinned_at` and updates the persisted row.
- Unarchiving clears `archived_at` but does not restore a previous pin.
- Pinning an archived chat is rejected as not found/not eligible by the pin RPC.
- Pin/unpin is serialized with a per-account advisory transaction lock; the backend hard-caps the limit at five.
- Project creation and optional chat moves are atomic.
- Moving requires `projectId`; `null` means remove from project.
- Deletes return the IDs actually deleted. Remove local rows only for IDs the server confirms.
- Incognito rows are excluded from the history library and all history mutation paths.

The route maps common failures to stable codes, including `THREAD_ID_INVALID`, `THREAD_TITLE_INVALID`, `THREAD_IDS_INVALID`, `THREAD_NOT_FOUND`, `PROJECT_ID_INVALID`, `PROJECT_NOT_FOUND`, `PROJECT_NAME_INVALID`, `PROJECT_NAME_TAKEN`, `THREAD_SEARCH_QUERY_INVALID`, `THREAD_SEARCH_LIMIT_INVALID`, and `PIN_LIMIT_REACHED`. Preserve the code/message in repository error models so the UI can show a useful, non-misleading message.

### 4.5 Backend work boundary

Do not reimplement the migration, SQL functions, history helper, or endpoint actions in the Android task. Do not add another Vercel function for chat-history features. If current backend branch inspection reveals a real contract defect that blocks Android integration, implement only the smallest safe backend follow-up on the existing feature branch when the task has repository access and the change is clearly within scope; otherwise document the exact request/response mismatch and mark the dependent UI behavior blocked. Never silently invent a client-side workaround. Do not claim the new APIs are production-ready until the PR is merged, the migration has been applied to the intended database, and authenticated runtime checks have passed.

## 5. Pin limits and Pro behavior

The HTML shows a maximum of five pins for Free and ten for Pro, plus a Pro waitlist/preview sheet. The currently implemented backend deliberately supports **five pins for all accounts**:

- The server-side RPC serializes pin attempts per account and clamps the maximum pin limit to five.
- `pin_thread` and `unpin_thread` return `pinCount` and `pinLimit`; use these canonical values instead of calculating the allowance independently on the device.
- Do not pass a client-supplied Pro flag or `pinLimit` to the server. The backend ignores any client entitlement claim and currently does not enable ten pins.
- Do not show a successful Pro upgrade or waitlist submission. A real Pro ten-pin allowance requires a trusted billing-entitlement source and a separately implemented backend change.
- When `PIN_LIMIT_REACHED` is returned, keep the chat unpinned and show the relevant limit message. Do not optimistically move it into the Pinned section.

## 6. Share chat behavior

There is still no verified public chat-share endpoint, public share page, or share-token contract in the backend PR. The HTML's “Chat link copied” toast is prototype-only.

- Do not copy or display a fabricated URL and do not show “link copied” success.
- Use Android's native Sharesheet to share a safe text/export representation of the conversation, if the existing app can create one safely.
- Exclude hidden/regenerated-away messages, private attachment storage paths, auth tokens, internal IDs that are not needed, and other private metadata from the shared representation.
- Label the action honestly (for example, “Share conversation”); only show success after the native share action has actually been invoked.
- A public-link implementation is out of scope until a public destination and secure token/revocation/expiry contract are approved.

## 7. Android persistence and API integration

Update the Android data path end-to-end:

1. Retrofit service methods and request/response DTOs matching the backend branch contract in Section 4.
2. API client serialization, stable backend error-code mapping, and safe retry behavior (do not blindly retry non-idempotent mutations).
3. Repository methods and account-scoped Room synchronization.
4. Room entities, DAO queries, indexes and a proper versioned Room migration.
5. Coordinator state and mutation handling.
6. ViewModel state/actions.
7. Compose screen and navigation integration.

Persist at least these fields for each account thread: archived state/timestamp, pinned state/timestamp, and project ID. Persist projects in a separate account-scoped Room entity/table. Add appropriate indexes and DAO operations.

On successful remote mutations, update Room and screen state from the canonical server response (including the returned `thread`, `result.threads`, `deletedIds`, `project`, and `movedThreadIds` as applicable). On failed mutations, do not silently remove or alter the local chat. For delete, remove only IDs confirmed by `deletedIds`. Preserve cached history during offline/network errors and show an actionable error or retry state.

Handle local draft IDs deliberately. A local-only draft with no server UUID may be managed locally until it is synced, but do not send invalid local IDs to server endpoints. Once a draft becomes a server thread, reconcile its metadata and project/pin/archive state without duplicating chats.

Account switching must never leak one user's projects or chat metadata into another account. Incognito conversations remain excluded from this history view and its search results.

## 8. Compose UI requirements from the HTML

Use the supplied HTML to guide layout and interactions. Match the design closely while adapting to native Android conventions and accessibility.

### Main history panel

- Open as a right-side panel over the existing chat surface, approximately 88% of the available width on phone-sized layouts.
- Provide a full-width expansion mode and a way to shrink back to the side panel.
- Use smooth but restrained slide/fade/scale animations.
- Respect status bar, navigation bar, display cutout and gesture insets.
- Use the dark palette from the HTML as the reference: background `#0E0E0F`, surface 1 `#1B1B1D`, surface 2 `#262628`, surface 3 `#2E2E31`, main text `#F5F5F5`, muted text `#8E8E93`, green `#22E07A`, amber `#F5B94A`, and destructive red `#FF6B6B`. Reuse app theme tokens where equivalent rather than duplicating conflicting colors.
- Header title: “Chats”. Include a selection control and expand/shrink control. The list icon in the supplied design opens selection mode; it is not a filtering feature.

### Active chat list

- Show the Projects entry and Archived entry above the chat list when not searching/selecting, with accurate server-backed counts.
- Show Pinned chats in their own section, ordered by persisted pin time.
- Show remaining chats grouped into Today, Yesterday, Earlier this week and Older using local calendar dates/time zone—not hardcoded strings or fixed demo timestamps.
- Show a clear indication for the currently open conversation (the HTML uses “Open now”).
- Use one-line ellipsized titles, appropriate row spacing, no fake preview content, and accessible tap targets.
- Loading, pagination, error, offline, and empty states must be real and distinguishable.

### Search

- Search expands from the bottom-left pill into a focused text field and can be closed/cleared.
- Filter local cached history immediately for responsive feedback.
- Debounce remote search (around 200–300 ms); use backend search for queries of at least two characters.
- Cancel or ignore stale responses when the query changes, screen closes, or account changes.
- Do not discard local fallback results merely because the remote search fails.
- Respect the current view: active chats should not unexpectedly include archived chats.

### Chat context menu

On long-press, show the contextual menu with the actions relevant to the chat's state:

- Pin / Unpin.
- Rename.
- Share chat.
- Move to project / Change project.
- Select.
- Archive, or Unarchive for archived chats.
- Delete.

Use a confirmation step for delete. Do not use fabricated success toasts. Update the list only after a successful operation or use an explicit optimistic UI with rollback on failure.

### Projects

- Projects entry opens a Projects sub-screen/panel with a New action and accurate chat counts.
- Tapping a project opens its chats.
- New project sheet accepts a name and creates it remotely, then updates Room.
- Move to project sheet lists available projects, indicates the current project, supports “New project”, and supports “Remove from project” when applicable.
- Bulk move must support the same destination choices.
- Do not confuse these chat folders/projects with existing financial plans.

### Archived chats

- Archived entry opens a separate archived list.
- Archived chats do not appear in the active list, pinned section, active-project counts, or default active search.
- Context menu provides Unarchive and Delete.
- Archive should clear pin state. Unarchive returns the chat to active chats, unpinned.
- The single-chat archive toast should provide Undo; Undo must make a real unarchive request and only then reflect success.

### Multi-selection action bar

- Long-press or use the selection control to enter selection mode.
- Show selected count, select all, and cancel selection.
- The bottom selection bar must expose Archive, Move, and Delete as in the HTML.
- Disable actions when nothing is selected.
- Bulk delete requires one confirmation.
- Bulk operations must call the backend bulk operation once, not issue an unsafe sequence of unrelated requests.
- On completion, clear selection and refresh the appropriate list. On failure, retain failed selections and communicate which operation did not complete.

### Bottom dock and new chat

- Outside selection mode, show the expandable search control and New chat button.
- New chat must call the existing Android conversation creation/navigation flow, not just display a toast or set a fake ID.
- Closing history should return to the same chat state that was underneath it.

## 9. Architecture and reliability rules

- Compose is a rendering layer. Business logic, persistence and network calls belong in the existing ViewModel/coordinator/repository structure.
- Do not put API calls, database mutations, or durable business rules directly in Composables.
- Do not use HTML/JavaScript or WebView for the screen.
- Do not create parallel or duplicate thread/project stores.
- Do not change the existing run/message wire format for this redesign.
- Preserve user-scoped authorization and all current attachment/message privacy behavior.
- Make mutations idempotent where practical and protect against double taps/retries.
- Use server-generated timestamps for persistent metadata. Device-local time is only for presentation grouping.
- Handle server pagination, search cancellation, loading indicators, errors, empty states and account changes.
- Keep Vercel function limits and current deployment architecture in mind; chat-history backend reads and mutations already use the existing `/api/v1/agent/status` function.
- Add a Room migration for Android persistence; do not duplicate the Supabase migration already present on the backend feature branch. Never edit an already-applied migration in place.
- Do not merge the backend PR, apply the Supabase migration to production, or change deployment configuration as part of Android implementation without explicit user authorization.
- Do not change unrelated calculators, financial history, plans, schedules, ads, monetization, or AI capabilities.

## 10. Required testing and verification

### Backend baseline verification (inspect; do not recreate)

Before Android integration:

- Confirm PR #16 is still open/unmerged or identify the newer approved commit that supersedes it.
- Inspect the latest backend route, history helper, SQL migration, and test files rather than relying only on this prompt.
- Confirm the feature branch contract includes the read modes and mutation actions in Section 4.
- The backend PR reported TypeScript typecheck and both configured CI workflows passing on `1b4f43c0f7125c441603643d2ba2a88a6d6d33ed`. Its directly added test file covers UUID validation, deduplication/100-ID bounds, title normalization, and project-name normalization. Do not represent these unit tests as proof of live Supabase RLS, transaction, or authenticated end-to-end behavior.
- The PR's additive migration has **not** been applied to the live Supabase database. Verify migration status against the intended environment before API acceptance. Do not apply it to production without explicit authorization.
- A Vercel preview build does not prove database readiness or authenticated runtime correctness. Record the exact commit and deployment environment tested.

If backend tests can be safely run in the checked-out repository, report the exact commands and results. Do not silently expand the task into a backend rewrite. Any newly discovered backend blocker must be reported with reproduction details and the smallest necessary follow-up.

### Android

- Room migration tests and account-isolation tests.
- DTO serialization/wire-compatibility tests for every GET mode and POST action in Section 4.
- Repository/coordinator tests for success, offline, 4xx/5xx, `PIN_LIMIT_REACHED`, duplicate taps, retry safety, stale search results, partial cache state, and account switching.
- Verify active-list pinned deduplication: pinned rows appear once, ordinary active rows exclude those IDs, and cursor pagination applies to the regular unpinned list.
- Verify the active-list response actually includes `archivedCount` after the small route serializer fix described in Section 4.2. Until that backend fix is present, the UI must omit the count rather than invent it. Archived and Project rows paginate using the paired `beforeUpdatedAt` / `beforeId` parameters.
- Verify search limits (minimum two characters), active-only remote results, local fallback, and no unsupported archived-search query parameter.
- UI tests for drawer expansion/collapse, selection, select-all, context menu, rename, pin/unpin, archive/undo, projects, move/remove, delete confirmation, search, loading/error/empty states, and current-chat highlighting.
- Regression tests for existing conversation re-entry, active-run recovery, draft-thread reconciliation, message ordering, attachments, and account sync.

### Build and report

- Run the Android unit tests, relevant instrumented/UI tests where available, and a clean Gradle build/APK build.
- Run any backend checks only when the repository is available and report exact commands actually run; distinguish rechecked tests from the previously reported PR checks.
- Review the final Android Git diff and confirm only files necessary for Chat History integration, Room schema/migration, API DTOs, tests, and required documentation were changed.
- Never say a build, migration, deployment, or test passed if it was not run or independently verified.

## 11. Implementation sequence

Work in these phases and report the result of each. Do not stop after producing a plan.

**Phase A — Inspect and map:** inspect the attached HTML and actual Android repository. Inspect backend PR #16 at its current head (or the newer approved replacement), especially `api/v1/agent/status.ts`, `src/server/agent-history.ts`, the migration, and route tests. Map each visible interaction to Compose state, ViewModel action, repository method, exact request/response shape, Room field, and backend persistence. Confirm whether the active-list `archivedCount` serializer discrepancy has been fixed; identify any other contract mismatch before editing.

**Phase B — Backend contract patch and Android data integration:** if still missing, add and test only the `archivedCount` active-list response field on the existing backend feature branch. Do not repeat the completed backend feature implementation. Then implement Retrofit DTOs/service methods, repository and coordinator actions, account-scoped Room entities/DAO/migration, and ViewModel state using the verified backend contract. Handle local drafts separately; never send invalid local IDs. Validate active-list pinned deduplication, cursor rules, error codes, search behavior, project counts, and canonical mutation responses.

**Phase C — Native UI implementation:** implement the Compose panel and all real interactions from the HTML while preserving the existing chat surface, composer, active run state, attachments, voice features, and navigation behavior.

**Phase D — Verification and rollout readiness:** run Android tests/builds; inspect the final diff; verify API contract compatibility against the feature branch; verify whether the migration has been applied in the intended non-production/production environment. If the backend PR is still unmerged or the migration is unapplied, mark live API acceptance as blocked and state the exact prerequisite. Do not merge, deploy, or apply production migrations without explicit authorization.

Backend chat-history schema and API implementation are already present on the feature branch. Do not repeat the previous backend implementation phase. If a real backend defect is discovered, complete independent Android work where possible and report the specific backend follow-up separately rather than fabricating client-side success.

## 12. Final completion report

At the end, provide:

1. What changed in Android: screen, state, repository, API service/DTOs, Room entities/migration, and navigation.
2. A feature-by-feature checklist against the supplied HTML, with implemented, tested, blocked, or intentionally omitted status.
3. The exact backend branch/commit and API actions integrated. State clearly whether PR #16 was still unmerged at completion.
4. The Android Room migration name/version. Separately state whether the Supabase migration `20261201150000_agent_chat_history_organization.sql` was applied in the tested environment; do not imply it was applied merely because it exists in Git.
5. Tests/build commands actually run and their real results.
6. Runtime/deployment environment tested, including whether authenticated API requests succeeded against a database with the new migration applied.
7. Any blocked dependencies (especially unmerged backend PR/migration rollout, verified Pro entitlement, and public share-link hosting).
8. Exact Android commit(s) and branch(es), if commits were made.
9. Any feature that remains UI-only or intentionally unavailable.

**Strict scope rule:** match the supplied HTML's chat-history experience, integrate the backend feature branch contract, preserve the existing AI chat system, and make no unrelated changes. Do not claim a feature is complete until its UI, Room persistence, API contract, authorization, and tests agree. A backend feature that exists only on an unmerged branch is implemented in source but is not yet a production dependency Android can safely assume is live.
