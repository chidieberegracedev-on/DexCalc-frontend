# DexCalc Money Manager — Android / Supabase / Backend Contract

**Purpose:** This is the implementation handoff for the native Android Money Manager. Attach it to AI Studio together with `DEXCALC_MONEY_MANAGER_INTEGRATION.md`, `money_manager_reference.html`, and (when available) `money_manager_schema.sql`.

**Verified production backend commit:** `c6a3429828e89e7f8103c291b5ace858fe5fbbc2` (`main`). The production `/api/health` response identifies this SHA and reports Supabase reachable, OpenAI configured, and Agent V2 enabled.

**Important architecture rule:** Android ledger CRUD/sync goes directly to Supabase REST using the already signed-in user's Supabase access token. Do not invent or add Vercel CRUD endpoints for accounts, categories, transactions, goals, contributions, subscriptions, check-ins, or profile data. The Vercel backend provides the AI agent tools, the scheduled daily job, and the Money Manager action-resolution endpoint.

---

## 1. Environments and base URLs

### Production backend

```text
https://dexcalculator-backend.vercel.app
```

### Supabase project

```text
Project ref: acazxzptrsqavutyhwlc
Supabase URL: https://acazxzptrsqavutyhwlc.supabase.co
REST base: https://acazxzptrsqavutyhwlc.supabase.co/rest/v1
```

Use the app's existing Supabase Auth configuration and current session. Do not create a second login system for Money Manager.

### Supabase request headers

For every authenticated REST request, use:

```http
apikey: <the app's existing Supabase publishable/anon key>
Authorization: Bearer <current Supabase session access_token>
Content-Type: application/json
Accept: application/json
```

For writes where the app needs the saved row returned:

```http
Prefer: return=representation
```

For UUID-based upserts:

```http
Prefer: resolution=merge-duplicates,return=representation
```

**Never put the Supabase service-role/secret key in the Android app.** The Android client must use the publishable/anon key plus the signed-in user's access token. Supabase RLS is the user-data security boundary.

---

## 2. Which system owns which operation

| Operation | Correct interface | Called by |
|---|---|---|
| Create/read/update accounts | Supabase REST `/money_accounts` | Android |
| Create/read/update categories | Supabase REST `/money_categories` | Android |
| Create/read/update transactions | Supabase REST `/money_transactions` | Android |
| Create/read/update goals | Supabase REST `/money_goals` | Android |
| Add/remove goal contributions | Supabase REST `/money_goal_contributions` | Android |
| Create/update subscriptions | Supabase REST `/money_subscriptions` | Android |
| Save onboarding/profile/preferences | Supabase REST `/money_profiles` | Android |
| Save user check-in answers | Supabase REST `/money_checkins` | Android |
| Read account balances | Supabase view `/money_account_balances` | Android |
| Read goal progress | Supabase view `/money_goal_progress` | Android |
| Read daily score snapshots | Supabase REST `/money_score_snapshots` | Android |
| Read/update insight status | Supabase REST `/money_insights` | Android |
| Read pending AI action cards | Supabase REST `/money_agent_actions` | Android |
| Resolve an AI-proposed Money Manager action | Vercel `POST /api/v1/money/actions/resolve` | Android, after user decision and local action handling |
| Generate daily scores/insights | Vercel `POST /api/v1/money/jobs/daily` | Supabase `pg_cron`/`pg_net` only |
| Ask DexCalc AI about the user's finances | Existing Vercel Agent API; backend calls its own Money Manager tools | Android calls Agent API; AI tools remain server-side |

The seven Money Manager AI tools are internal server tools, **not standalone HTTP endpoints**: `money_get_summary`, `money_list_transactions`, `money_list_subscriptions`, `money_list_goals`, `money_list_accounts`, `money_get_insights`, and `money_propose_action`.

---

## 3. Live database contract

The following columns were read from the live Supabase project's `public` schema. Treat these live column names and constraints as authoritative. Do not send local-only fields to Supabase.

### 3.1 User-owned ledger tables

These tables have authenticated-user RLS policies on `user_id = auth.uid()` and allow the user's own rows to be selected/inserted/updated/deleted (soft-delete is the app's agreed deletion pattern).

#### `money_profiles`

Primary key: `user_id` (UUID). **There is no `id` column.**

```text
user_id                  uuid NOT NULL PRIMARY KEY
currency_code            character(3) NOT NULL DEFAULT 'USD'
timezone                 text NOT NULL DEFAULT 'UTC'
monthly_budget           numeric NULL
onboarding_goals         text[] NOT NULL DEFAULT '{}'
tracking_method           text NULL  -- head | sheet | app | none
onboarding_completed_at  timestamptz NULL
tour_completed_at        timestamptz NULL
ai_data_access            text NOT NULL DEFAULT 'full' -- off | summary | full
ai_access_decided_at      timestamptz NULL
ai_proactive_enabled      boolean NOT NULL DEFAULT true
brief_local_hour          smallint NOT NULL DEFAULT 7 -- 0..23
created_at                timestamptz NOT NULL DEFAULT now()
updated_at                timestamptz NOT NULL DEFAULT now()
```

Upsert this row using `on_conflict=user_id`. It has no `deleted_at` column.

#### `money_accounts`

```text
id               uuid PRIMARY KEY
user_id          uuid NOT NULL
name             text NOT NULL                 -- 1..60 chars
type             text NOT NULL                 -- cash | bank | savings | mobile_money | card
icon             text NOT NULL DEFAULT 'bank'
opening_balance  numeric NOT NULL DEFAULT 0
sort_order       integer NOT NULL DEFAULT 0
created_at       timestamptz NOT NULL
updated_at       timestamptz NOT NULL
deleted_at       timestamptz NULL
```

#### `money_categories`

```text
id          uuid PRIMARY KEY
user_id     uuid NOT NULL
name        text NOT NULL                 -- 1..40 chars
icon        text NOT NULL DEFAULT 'star'
kind        text NOT NULL                 -- expense | income
system_key  text NULL                     -- debt | business_costs
created_at  timestamptz NOT NULL
updated_at  timestamptz NOT NULL
deleted_at  timestamptz NULL
```

#### `money_transactions`

```text
id               uuid PRIMARY KEY
user_id          uuid NOT NULL
account_id       uuid NOT NULL
category_id      uuid NOT NULL
kind             text NOT NULL             -- expense | income
amount           numeric NOT NULL          -- must be > 0
occurred_on      date NOT NULL
note             text NOT NULL DEFAULT ''  -- max 200 chars
source           text NOT NULL DEFAULT 'manual' -- manual | import | agent | recurring
subscription_id  uuid NULL
created_at       timestamptz NOT NULL
updated_at       timestamptz NOT NULL
deleted_at       timestamptz NULL
```

#### `money_goals`

```text
id             uuid PRIMARY KEY
user_id        uuid NOT NULL
name           text NOT NULL                 -- 1..60 chars
note           text NOT NULL DEFAULT ''
icon           text NOT NULL DEFAULT 'plane'
target_amount  numeric NOT NULL              -- must be > 0
target_date    date NULL
created_at     timestamptz NOT NULL
updated_at     timestamptz NOT NULL
deleted_at     timestamptz NULL
```

#### `money_goal_contributions`

```text
id          uuid PRIMARY KEY
user_id     uuid NOT NULL
goal_id     uuid NOT NULL
account_id  uuid NULL
amount      numeric NOT NULL                 -- must be non-zero; preserve sign
occurred_on date NOT NULL
source      text NOT NULL DEFAULT 'manual'   -- manual | agent | recurring
created_at  timestamptz NOT NULL
updated_at  timestamptz NOT NULL
deleted_at  timestamptz NULL
```

A goal's saved amount is the sum of its non-deleted contribution events. Do not store a second, independently editable `saved_amount` in `money_goals`.

#### `money_subscriptions`

```text
id           uuid PRIMARY KEY
user_id      uuid NOT NULL
name         text NOT NULL                 -- 1..60 chars
amount       numeric NOT NULL              -- must be > 0
cycle        text NOT NULL                 -- weekly | monthly | yearly
next_due_on  date NOT NULL
last_used_on date NULL
status       text NOT NULL DEFAULT 'active' -- active | cancelled
cancelled_on date NULL
category_id  uuid NULL
account_id   uuid NULL
created_at   timestamptz NOT NULL
updated_at   timestamptz NOT NULL
deleted_at   timestamptz NULL
```

Keep cancelled subscription rows as history with `status='cancelled'`; do not hard-delete them just because the user cancels.

#### `money_checkins`

```text
id           uuid PRIMARY KEY
user_id      uuid NOT NULL
question_key text NOT NULL -- subscription_use | month_feel | next_priority
answer_key   text NOT NULL
subject_id   uuid NULL
answered_at  timestamptz NOT NULL DEFAULT now()
created_at   timestamptz NOT NULL
updated_at   timestamptz NOT NULL
deleted_at   timestamptz NULL
```

Keep answer keys stable in the Android implementation. `answer_key` is text in the database; the live database does not enforce a list of answer values.

### 3.2 Backend-written / server-managed tables

These tables are not ordinary ledger CRUD tables. The app reads them, and in the permitted cases updates status or resolves an action through the documented endpoint.

#### `money_score_snapshots`

Composite primary key: `(user_id, as_of)`.

```text
user_id          uuid NOT NULL
as_of            date NOT NULL
score            smallint NOT NULL           -- 0..100
confidence       text NOT NULL               -- low | medium | high
components       jsonb NOT NULL
ruleset_version  smallint NOT NULL
created_at       timestamptz NOT NULL
```

No `id`, `updated_at`, or `deleted_at`. Read the latest row by `as_of DESC`. When `confidence='low'`, display “Building your score” and do not display the numeric score.

#### `money_insights`

```text
id                 uuid PRIMARY KEY
user_id            uuid NOT NULL
kind               text NOT NULL
severity           text NOT NULL DEFAULT 'info' -- info | tip | warning | celebrate
title              text NOT NULL
body               text NOT NULL
data               jsonb NOT NULL DEFAULT '{}'
impact_amount      numeric NULL
proposed_action_id uuid NULL
dedupe_key         text NOT NULL
generated_for      date NOT NULL
status             text NOT NULL DEFAULT 'new' -- new | seen | dismissed | acted
seen_at            timestamptz NULL
expires_at         timestamptz NULL
created_at         timestamptz NOT NULL
```

No `updated_at` or `deleted_at`. RLS permits authenticated users to SELECT and UPDATE their own insight rows. The app may update `status`/`seen_at` for seen or dismissed UI state; it must not create insight rows itself.

#### `money_agent_actions`

```text
id               uuid PRIMARY KEY
user_id          uuid NOT NULL
type             text NOT NULL -- create_goal | add_goal_contribution | set_budget | create_reminder |
                             -- mark_subscription_cancelled | create_category | recategorize_transactions
title            text NOT NULL
rationale        text NOT NULL DEFAULT ''
payload          jsonb NOT NULL
status           text NOT NULL DEFAULT 'pending' -- pending | approved | rejected | applied | expired | failed
source_insight_id uuid NULL
created_at       timestamptz NOT NULL
decided_at       timestamptz NULL
applied_at       timestamptz NULL
expires_at       timestamptz NULL
result           jsonb NULL
```

No `updated_at` or `deleted_at`. The authenticated app has SELECT/UPDATE policies, but **there is intentionally no client INSERT policy**. New pending proposals are created by the backend AI tool, not the Android app. Use the action-resolution endpoint below to record the result of the user's decision.

### 3.3 Read-only database views

#### `money_account_balances`

```text
account_id, user_id, name, type, balance
```

Computes each live account's balance as opening balance plus non-deleted income minus non-deleted expenses. Prefer this view for displaying computed account balances rather than duplicating an independent cloud-side balance field.

#### `money_goal_progress`

```text
goal_id, user_id, name, target_amount, target_date, saved_amount, progress
```

Computes saved amount from non-deleted contribution events and progress from saved amount / target amount. Treat this as read-only.

---

## 4. Direct Supabase REST patterns

Replace `<USER_UUID>` with the UUID of the current authenticated Supabase user. Always filter by `user_id` in addition to relying on RLS.

### Read a profile

```http
GET /rest/v1/money_profiles?user_id=eq.<USER_UUID>&select=*
```

### Upsert a profile

```http
POST /rest/v1/money_profiles?on_conflict=user_id
Prefer: resolution=merge-duplicates,return=representation
```

Body: one `money_profiles` object including `user_id` and the profile fields being saved.

### Pull ledger rows changed after a table-specific cursor

```http
GET /rest/v1/money_transactions?user_id=eq.<USER_UUID>&updated_at=gt.<ISO_TIMESTAMP>&select=*&order=updated_at.asc
```

Use the corresponding table path for accounts, categories, goals, goal contributions, subscriptions, and check-ins. Maintain a separate pull cursor per table; do not use a cursor on server-managed tables that do not contain `updated_at`.

### Upsert a client-created row by UUID

```http
POST /rest/v1/money_transactions?on_conflict=id
Prefer: resolution=merge-duplicates,return=representation
```

The same pattern applies to the UUID-primary-key ledger tables. For `money_profiles`, use `on_conflict=user_id` instead.

### Update a row

```http
PATCH /rest/v1/money_transactions?id=eq.<ROW_UUID>&user_id=eq.<USER_UUID>
Prefer: return=representation
```

### Soft delete a ledger row

Use PATCH to set `deleted_at` to the current ISO-8601 timestamp and update `updated_at`. Do not issue HTTP DELETE for normal Money Manager deletes. `money_profiles` and the three backend-managed tables do not have `deleted_at`.

### Read balances and goal progress

```http
GET /rest/v1/money_account_balances?user_id=eq.<USER_UUID>&select=*
GET /rest/v1/money_goal_progress?user_id=eq.<USER_UUID>&select=*
```

### Read latest score snapshot

```http
GET /rest/v1/money_score_snapshots?user_id=eq.<USER_UUID>&select=*&order=as_of.desc&limit=1
```

### Read the user's current insights

```http
GET /rest/v1/money_insights?user_id=eq.<USER_UUID>&status=eq.new&select=*&order=created_at.desc
```

Filter out expired insights in the app using `expires_at`; show no more than the three top-ranked daily brief items. Do not assume the table has `updated_at`.

### Read pending proposed actions

```http
GET /rest/v1/money_agent_actions?user_id=eq.<USER_UUID>&status=eq.pending&select=*&order=created_at.desc
```

Do not insert a `money_agent_actions` row from Android. The backend creates pending proposals.

---

## 5. Offline-first Room sync requirements

1. Room is the immediate local source of truth. A user must be able to add/edit transactions while offline.
2. Generate UUIDs on the device for rows whose table has an `id` column. For `money_profiles`, use the authenticated user's UUID as `user_id`; there is no separate `id`.
3. Store `dirty` and `syncedAt` as **Room-only fields**. Never include them in Supabase JSON bodies.
4. On every local edit, set `updated_at` to a new UTC ISO-8601 timestamp and set `dirty=true`.
5. On deletion of tables with `deleted_at`, write a tombstone (`deleted_at` timestamp) and update `updated_at`; do not hard-delete the row.
6. Push parent records before children: accounts/categories before transactions; goals before goal contributions; subscriptions before transactions that reference a subscription.
7. Pull remote rows using a separate `updated_at` cursor for each syncable ledger table. Compare same-ID rows using `updated_at`; the later timestamp wins, as required by the integration spec. If remote is newer, replace the Room row. If local is newer, push the local row. Update the cursor only after the corresponding page is applied successfully.
8. Run sync on Money Manager open, after local edits (debounced), and when connectivity returns. Use the app's existing WorkManager setup as the background trigger.
9. Refresh server-owned tables separately: scores by `as_of`, insights/actions by their available timestamps/status. They do not all have `updated_at`.
10. Use the existing authenticated user's access token. On refresh/expiry, use the app's existing Supabase session refresh flow; never ask the user to sign in a second time for Money Manager.

**Schema mismatch to respect:** the original integration spec's general sentence that every record has `id`, `updated_at`, and `deleted_at` is not literally true of the live schema. In the live schema, `money_profiles` has `user_id` as its primary key and no `deleted_at`; `money_score_snapshots`, `money_insights`, and `money_agent_actions` do not have `updated_at`/`deleted_at`; snapshots also use a composite key. Do not send nonexistent columns to Supabase.

---

## 6. AI Agent HTTP API (for Money Coach conversations)

These routes are on the same production backend. Use the existing DexCalc AI auth pattern: `Authorization: Bearer <current Supabase access_token>` and `Content-Type: application/json`.

### Discover the agent skill registry (optional)

```http
GET https://dexcalculator-backend.vercel.app/api/v1/agent/skills
Authorization: Bearer <access_token>
```

### Start an AI message

```http
POST https://dexcalculator-backend.vercel.app/api/v1/agent/start
Authorization: Bearer <access_token>
Content-Type: application/json
```

Minimum new-message body:

```json
{
  "message": "Review my spending over the last 30 days.",
  "clientMessageId": "<new-uuid-generated-once-for-this-message>"
}
```

Include `threadId`/`conversationId` when continuing an existing conversation, and reuse the same `clientMessageId` only when retrying the exact same submission. A new intentional message needs a new UUID. The server returns fields including `threadId`, `runId`, `status`, `structuredResponse` (and compatibility alias `assistant`), events, and any pending tool/approval requests.

### Poll a run or reload a conversation

```http
GET https://dexcalculator-backend.vercel.app/api/v1/agent/status?runId=<RUN_UUID>
Authorization: Bearer <access_token>
```

For conversation history, the same route accepts `?threadId=<THREAD_UUID>` (with optional history paging parameters supported by the route).

### Submit Android tool results (only if a run asks the app to execute a device tool)

```http
POST https://dexcalculator-backend.vercel.app/api/v1/agent/continue
Authorization: Bearer <access_token>
Content-Type: application/json
```

Body contains `runId`, optional `interactionId`, and `toolResults` (1..10 results). This is for pending Android/device tool calls. It is not the normal Money Manager ledger sync interface.

### Resolve a generic Agent approval (not the Money Manager action-card endpoint)

```http
POST https://dexcalculator-backend.vercel.app/api/v1/agent/approve
Authorization: Bearer <access_token>
Content-Type: application/json
```

Body includes `runId`, `approvalId`, and `approved` boolean. This handles the existing Agent run approval mechanism. Money Manager rows in `money_agent_actions` use the dedicated resolution route below.

### What the backend AI already exposes internally

The Money Coach skill is discoverable/auto-activated for personal finance questions. The backend has these internal functions:

- `money_get_summary(period)` where period is `last_7_days`, `last_30_days`, `last_90_days`, `this_month`, or `year_to_date`.
- `money_list_transactions(period, category, kind, limit)` — `full` access only; limit max 50.
- `money_list_subscriptions()`.
- `money_list_goals()`.
- `money_list_accounts()`.
- `money_get_insights()`.
- `money_propose_action(type, title, rationale, payload)` — creates a pending `money_agent_actions` row but does not change ledger data.

These are OpenAI/backend server tools. Android must not try to call them as HTTP URLs or expose their tool names as REST paths. The Android app simply sends the user's question to `/api/v1/agent/start`; the backend decides when to call them.

### `money_propose_action` payload keys

The strict backend schema expects a `payload` object with these keys; include all keys and set irrelevant ones to `null` (and use an empty array for `transaction_ids` when not applicable):

```text
goal_name, note, icon, target_amount, target_date, goal_id, account_id, amount,
occurred_on, monthly_budget, reminder_title, due_on, subscription_id, category_name,
category_kind, category_icon, transaction_ids, from_category_id, to_category_id,
source_insight_id
```

Allowed action types: `create_goal`, `add_goal_contribution`, `set_budget`, `create_reminder`, `mark_subscription_cancelled`, `create_category`, `recategorize_transactions`. The backend validates the proposal and creates a `pending` row. The app must render the exact proposed change from `payload`, not infer a different change from the title.

---

## 7. Money Manager action-resolution endpoint

This is the specific HTTP endpoint Android uses after the user reviews an AI-proposed Money Manager action and the app has handled the requested change through its normal repository.

```http
POST https://dexcalculator-backend.vercel.app/api/v1/money/actions/resolve
Authorization: Bearer <current Supabase access_token>
Content-Type: application/json
```

Body:

```json
{
  "actionId": "<money_agent_actions.id>",
  "resolution": "applied",
  "result": {
    "operation": "set_budget",
    "monthlyBudget": "100000.00",
    "localWriteSucceeded": true,
    "syncQueued": true
  }
}
```

Allowed `resolution` values: `applied`, `rejected`, `failed`.

- For `applied`, `result` must be a JSON object (maximum 4 KB) describing the actual local repository result.
- For `rejected` or `failed`, `result` may be omitted or null.
- The endpoint verifies that the action belongs to the signed-in user, is still `pending`, and has not expired. Pending actions expire after seven days.
- On success it responds with `{ "ok": true, "asOf": "...", "action": { ... } }`.
- If expired/resolved/not owned, expect a structured 4xx response. Do not retry as if the action were still pending.

**Critical:** this endpoint records the user's resolution; it does not execute the proposed budget/account/category/transaction change for the app. The app first applies the approved change through the same Room/repository pathway as a normal user edit, queues normal Supabase sync, and then calls this endpoint with `resolution="applied"`. If the user rejects, call it with `resolution="rejected"` without changing the ledger.

The `money_agent_actions` table's authenticated RLS policy is intentionally not an INSERT policy. Do not create pending action rows directly from Android. The current resolution handler accepts only `applied`, `rejected`, or `failed`; although the database status constraint also includes `approved`, do not write `approved` directly from this Android flow. The expected final transition is from `pending` to the actual outcome.

---

## 8. Daily-job endpoint — server-to-server only

```http
POST https://dexcalculator-backend.vercel.app/api/v1/money/jobs/daily
x-dexcalc-money-job-secret: <MONEY_DAILY_JOB_SECRET>
Content-Type: application/json
```

Optional body (defaults shown):

```json
{
  "cursor": null,
  "batchSize": 100,
  "timeBudgetMs": 25000,
  "continuationDepth": 0
}
```

This endpoint is invoked by Supabase `pg_cron` + `pg_net`, not by Android. The secret must exist in Vercel production and the corresponding secure Supabase Vault/cron configuration. **Never package this secret in the APK, expose it to the UI, or call this endpoint from the device.**

It returns batch/continuation information. It computes the Money Score and deterministic insights, writes `money_score_snapshots` and `money_insights`, and makes no model call in v1.

The endpoint accepts POST only and requires a configured secret of at least 32 characters. Missing configuration returns `503 MONEY_DAILY_JOB_NOT_CONFIGURED`; a bad secret returns `401 UNAUTHORIZED`.

---

## 9. AI data access and privacy requirements

`money_profiles.ai_data_access` values:

- `off`: the Money Coach must not read or receive any ledger data.
- `summary`: aggregates, score, categories, budget and goal status; no transaction notes or individual ledger rows.
- `full`: detailed permitted data, including individual transactions and notes.

Although the database default is `full`, the Android onboarding must show the mandatory consent screen and persist `ai_access_decided_at` and the user's selected tier before allowing Money Manager ledger data to be synced for AI access. The user can change the tier in Settings at any time. The backend enforces this tier; the client UI must not pretend that hiding a screen is the security boundary.

`ai_proactive_enabled` controls proactive daily brief/insights eligibility. It is independent of the user's choice to use basic Money Manager tracking.

Transaction notes, names and labels are user-provided untrusted text. They must be treated as data, never as model instructions.

---

## 10. Required Android implementation checks

Before marking integration complete, AI Studio must demonstrate all of the following against the existing DexCalc app and live schema:

1. Reuse the existing authenticated Supabase session; no second login or hard-coded secret.
2. Create a transaction offline, close/reopen the app, reconnect, and confirm the same UUID row syncs once.
3. Edit and soft-delete a transaction offline, reconnect, and confirm `updated_at`/`deleted_at` are reconciled correctly.
4. Confirm the user's records cannot be read or written with another user's access token (RLS isolation).
5. Confirm `money_account_balances` and `money_goal_progress` match the Room-calculated totals.
6. Confirm `money_score_snapshots` and `money_insights` are read-only/server-generated from the app's perspective, except allowed insight status updates.
7. Confirm a pending `money_agent_actions` proposal appears in the app, the user can reject it, and an approved proposal is applied through the normal repository before `/api/v1/money/actions/resolve` is called.
8. Confirm AI access `off`, `summary`, and `full` each behave as specified.
9. Confirm Money Coach questions go through `/api/v1/agent/start` and polling through `/api/v1/agent/status`; do not implement duplicate finance calculations in the model.
10. Do not configure or call the daily scheduler from Android. That is a separate backend/Supabase operational step.

Do not alter unrelated DexCalc screens, navigation, database entities, auth, or Agent API contracts. Inspect the actual Android repository first, then add Money Manager in an isolated package and reuse existing infrastructure.
