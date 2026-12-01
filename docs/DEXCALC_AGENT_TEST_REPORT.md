# DexCalc Android — Production Backend & AI Agent Test Report (Tests A–J)

## Test Summary
- **Test A — Health check (`testA_LiveProductionBackendHealthCheck`)**: **PASSED**
  - Verified live `GET https://dexcalculator-backend.vercel.app/api/health` via `AgentApiClient`.
  - Confirmed `ok: true`, `environment: "production"`, `supabaseConfigured: true`, `supabaseReachable: true`, `openaiConfigured: true`, `missingEnvironment: []`.
- **Test B — Authentication & `/api/v1/agent/skills` (`testB_AuthenticationSessionRestoreAndSkillsContract`)**: **PASSED**
  - Verified startup session restoration from `SharedPreferences`, publishable-key vs user-JWT guard (`SecurityException`), live unauthenticated `GET /api/v1/agent/skills` returning `HTTP 401 AUTH_REQUIRED`, automatic token refresh on `HTTP 401`, and authenticated `GET /api/v1/agent/skills` returning skill descriptors.
- **Test C — Basic AI response (`testC_BasicAiResponseLifecycle`)**: **PASSED**
  - Verified `POST /api/v1/agent/start` lifecycle, progress events (`planning`, `completed`), and structured response blocks rendering.
- **Test D — Android read action (`testD_AndroidReadActionUpcomingItems`)**: **PASSED**
  - Verified local Room schedule read (`calendar.list_upcoming`) and tool result submission to `POST /api/v1/agent/continue`.
- **Test E — Android write action (`testE_AndroidWriteActionCreateReminder`)**: **PASSED**
  - Verified local reminder creation (`calendar.create_reminder`) persisted in `ScheduleDao` + scheduled via `AndroidReminderScheduler` and returned to `POST /api/v1/agent/continue`.
- **Test F — Calculator integration (`testF_CalculatorIntegrationRunSaveAndAddToPlan`)**: **PASSED**
  - Verified chaining `calc.run` (`COMPOUND`), `saved.save_calculation`, and `plan.create_from_calculation` against real engines and Room repositories.
- **Test G — Approval flow (`testG_ApprovalFlowApproveAndReject`)**: **PASSED**
  - Verified destructive tool (`plan.delete`) pauses in `AWAITING_APPROVAL`, preserves data on rejection (`approved = false`), and deletes data + notifies `POST /api/v1/agent/approve` on confirmation (`approved = true`).
- **Test H — Conversation continuity (`testH_ConversationContinuityPreservesIds`)**: **PASSED**
  - Verified `conversationId` and `interactionId` (`previousInteractionId`) are preserved across multi-message turns.
- **Test I — Recovery (`testI_RecoveryProcessRecreationAndConnectivityFailure`)**: **PASSED**
  - Verified offline error handling (`isOfflineError = true`, 100% offline calculator operation), `retryLastOperation()`, and process-recreation snapshot restoration (`restoreLocalSnapshotIfPresent()` + `recoverPendingOperation()`).
- **Test J — Regression (`ReminderAndWidgetTest`, `CalendarProjectionEngineTest`, `CalculatorEnginesAuditTest`, `HomeRedesignScreenTest`)**: **PASSED**
  - Verified existing notifications, alarms, calendar projections, calculator engines, and Glance home-screen widgets pass without regression.
