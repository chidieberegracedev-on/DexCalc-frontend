# DexCalc Android — Production Backend Connection & AI Agent Integration

## 1. Architecture & Source of Truth
DexCalc is a local-first Kotlin + Jetpack Compose financial calculator and financial planning Android application.
- **Local Source of Truth**: Room (`DexCalcDatabase`) and the 11 deterministic calculator engines remain the authoritative source of truth for calculations, history, saved calculations, financial plans, calendar schedules, and reminders.
- **Production Backend**: `https://dexcalculator-backend.vercel.app/` (Vercel region `dub1`).
- **Authentication**: Dedicated DexCalc Supabase project (`AgentSessionTokenProvider` / `ConfigurableAgentSessionTokenProvider`).
- **Zero Server Secrets in Android**: `OPENAI_API_KEY`, `GEMINI_API_KEY`, `SUPABASE_SECRET_KEY`, and Supabase `service_role` keys are strictly prohibited on Android and guarded at runtime by `AgentConfig.assertNoForbiddenServerSecrets(...)` and `AgentConfig.assertValidUserAccessToken(...)`.

## 2. Production Configuration (`BuildConfig` & `AgentConfig`)
- `gradle.properties` and `app/build.gradle.kts` define:
  - `BuildConfig.DEXCALC_API_BASE_URL = "https://dexcalculator-backend.vercel.app/"`
  - `BuildConfig.DEXCALC_SUPABASE_URL`
  - `BuildConfig.DEXCALC_SUPABASE_PUBLISHABLE_KEY`
- `AgentConfig`:
  - Normalizes `baseUrl` via `AgentConfig.normalizeBaseUrl(...)` to guarantee a trailing `/` and strip any accidental `/api` suffix so Retrofit paths are never duplicated.
  - Enforces `https://` via `AgentConfig.isValidBackendConfiguration(baseUrl)`.
  - Derives `isAgentEnabled: Boolean = isValidBackendConfiguration(baseUrl)` from valid configuration.

## 3. Supabase Authentication & Session Restoration
- `ConfigurableAgentSessionTokenProvider`:
  - Automatically restores persisted sessions from `SharedPreferences` (`dexcalc_supabase_auth_prefs`) at startup (`restorePersistedSession()`).
  - Attaches `Authorization: Bearer <access_token>` to protected `/api/v1/agent/*` requests.
  - Enforces `AgentConfig.assertValidUserAccessToken(...)` so the Supabase publishable key (`sb_publishable_*`) is never confused with a user's JWT access token.
  - Automatically refreshes expired tokens via Supabase GoTrue (`POST {supabaseUrl}/auth/v1/token?grant_type=refresh_token`) or configured callback on `HTTP 401` and retries the request once.

## 4. Production Endpoints (`AgentApiService` & `AgentApiClient`)
All 7 backend endpoints are wired against `https://dexcalculator-backend.vercel.app/`:
1. `GET /api/health` -> `AgentHealthResponse` (`ok`, `status`, `region`, `environment`, `checks`, `missingEnvironment`)
2. `GET /api/v1/agent/skills` -> `AgentSkillsResponse` (`ok`, `skills`)
3. `POST /api/v1/agent/start` -> `AgentStartRequest(prompt, conversationId, clientContext)`
4. `POST /api/v1/agent/continue` -> `AgentContinueRequest(runId, interactionId, toolResults)`
5. `POST /api/v1/agent/approve` -> `AgentApproveRequest(runId, approvalId, approved, toolResult, userNote)`
6. `POST /api/v1/agent/cancel` -> `AgentCancelRequest(runId, reason)`
7. `GET /api/v1/agent/status?runId={uuid}` -> `AgentRun`

## 5. Multi-Turn Lifecycle, Local Tool Execution & Recovery
- `AgentRunCoordinator` preserves `conversationId` and `interactionId` (`previousInteractionId` in `clientContext`) across multi-message conversations, tool continuations, and approval flows.
- `AgentLocalToolRegistry` and `AgentToolExecutor` validate and execute 36 allowlisted local tools across all 6 capability groups (`NAVIGATION`, `CALCULATORS`, `SAVED_AND_HISTORY`, `PLANS_AND_GOALS`, `CALENDAR_AND_REMINDERS`, `SETTINGS_AND_EXPORT`), pausing for explicit user confirmation on `DESTRUCTIVE_OR_SENSITIVE` tools.
- `AgentRepository` persists lightweight `AgentRun` snapshots to `SharedPreferences` (`dexcalc_agent_run_snapshot_prefs`) so in-flight runs and pending approvals recover cleanly across process recreation.
