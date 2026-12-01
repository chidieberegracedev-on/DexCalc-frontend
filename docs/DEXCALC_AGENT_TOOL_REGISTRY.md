# DexCalc Android — Agent Capability & Tool Registry Specification

**Registry Implementation**: `app/src/main/java/com/example/agent/registry/AgentLocalToolRegistry.kt`  
**Executor Implementation**: `app/src/main/java/com/example/agent/executor/AgentToolExecutor.kt`  
**Total Allowlisted Tools**: 36 tools across 6 capability groups

---

## 1. Security & Execution Principles

1. **Strict Allowlist**: Only tool IDs registered in `AgentLocalToolRegistry.allToolsById` can execute. Any unknown `toolId` is immediately rejected with `status = "rejected_unauthorized"` (`errorCode = "UNAUTHORIZED_TOOL"`).
2. **Schema & Domain Validation**: Before dispatching to any repository or engine, `AgentLocalToolRegistry.validateRequest` validates required parameters, data types, numeric bounds (`minValue`/`maxValue`), enum allowlists (`allowedValues`), and calculator-specific domain invariants (`validateCalculatorInputs`).
3. **Risk Classification & User Approval Gate**:
   - `READ_ONLY`: Executes automatically without mutating user data.
   - `REVERSIBLE_WRITE`: Executes automatically to create or update items that the user can easily undo or edit, protected by idempotency keys.
   - `DESTRUCTIVE_OR_SENSITIVE`: **Never executes automatically**. `AgentToolExecutor` returns `status = "awaiting_approval"` and `AgentRunCoordinator` surfaces an `AgentApprovalCard` in Compose UI until the user explicitly confirms or declines.
4. **Idempotency & Duplicate Prevention**: `AgentToolExecutor` maintains an in-memory `ConcurrentHashMap<String, AgentToolResult>` keyed by `idempotencyKey ?: requestId`. Retried `/continue` rounds or duplicate tool calls return the cached result with `status = "deduplicated"` and `fromIdempotencyCache = true`.

---

## 2. Complete Tool Inventory

### Group 1 — Application & Navigation (`AgentCapabilityGroup.APPLICATION`)

| Tool ID | Risk Class | Idempotent | Permissions | Input Schema | Repository / Engine Target |
|---|---|---|---|---|---|
| `app.navigate` | `READ_ONLY` | Yes | `NONE` | `route: string` (required, enum of 25 allowlisted `NavRoutes`) | `MainActivity` / `NavHostController` |
| `app.open_calculator` | `READ_ONLY` | Yes | `NONE` | `calculatorId: string` (required, enum of 11 keys), `savedCalculationId: integer?` (`>= 1`) | `CalculatorRegistry` + `MainViewModel.prepareRecalculate` |
| `app.search` | `READ_ONLY` | Yes | `NONE` | `query: string` (required), `limit: integer?` (`1..50`) | `CalculatorRegistry`, `SavedCalculationDao`, `CalculationHistoryDao`, `PlanRepository`, `CalendarRepository` |
| `app.open_item` | `READ_ONLY` | Yes | `NONE` | `itemType: string` (`PLAN` \| `SAVED_CALCULATION` \| `SCHEDULE`), `itemId: string` (required) | `NavRoutes.planDetailRoute` / `savedCalculationDetailRoute` / `scheduleDetailRoute` |
| `app.get_capabilities` | `READ_ONLY` | Yes | `NONE` | *(none)* | `CalculatorRegistry`, `TaxEngine`, `CurrencyRepository`, `UserSettings` |

---

### Group 2 — Financial Calculators (`AgentCapabilityGroup.CALCULATORS`)

| Tool ID | Risk Class | Idempotent | Permissions | Input Schema | Repository / Engine Target |
|---|---|---|---|---|---|
| `calc.list` | `READ_ONLY` | Yes | `NONE` | *(none)* | `CalculatorRegistry.allCalculators` + `UserSettings.favoriteCalculatorsFlow` |
| `calc.get_schema` | `READ_ONLY` | Yes | `NONE` | `calculatorId: string` (required, enum of 11 keys) | `AgentToolExecutor.getCalculatorSchemaDescriptor` |
| `calc.run` | `READ_ONLY` | Yes | `NONE` | `calculatorId: string` (required), `inputs: object` (required), `recordInHistory: boolean?` | All 11 local calculation engines + `CalculationHistoryDao.insert` |
| `calc.save` | `REVERSIBLE_WRITE` | No (Deduped by key) | `NONE` | `title: string` (required), `calculatorId: string` (required), `inputs: object` (required), `currencyContext: string?` | All 11 local calculation engines + `SavedCalculationDao.insert` |
| `calc.attach_to_plan` | `REVERSIBLE_WRITE` | Yes | `NONE` | `planId: integer` (`>= 1`), `savedCalculationId: integer` (`>= 1`) | `PlanRepository.addCalculationReference` |

#### Calculator `inputs` Object Schemas (`calc.run` & `calc.save`)
- `CURRENCY`: `{ amount: number (>=0), fromCurrency: string (ISO-3), toCurrency: string (ISO-3) }` → `CurrencyRepository.convertCurrency`
- `SALARY`: `{ grossAmount: number (>0), isAnnualInput?: boolean, taxPercentage?: number (0..100), pensionPercentage?: number (0..100), bonusAmount?: number (>=0) }` → `SalaryEngine.calculateSalary`
- `TAX`: `{ grossIncome: number (>0), country?: string (Nigeria|United States|United Kingdom|Canada|Australia|Generic Mode), filingStatusId?: string (SINGLE|JOINT|HEAD_OF_HOUSEHOLD), manualTaxRate?: number, manualDeduction?: number }` → `TaxEngine.calculateTax`
- `COMPOUND`: `{ principal: number (>=0), years: integer (1..100), annualRatePercent?: number, compoundingFrequency?: integer (1|2|4|12), monthlyContribution?: number }` → `CompoundInterestEngine.calculateCompoundInterest`
- `MORTGAGE`: `{ homePrice: number (>0), downPayment?: number (<homePrice), loanTermYears?: integer (1..50), annualInterestRatePercent?: number, propertyTaxAnnual?: number, insuranceAnnual?: number, hoaMonthly?: number, pmiRatePercent?: number, extraMonthlyPayment?: number }` → `MortgageEngine.calculateMortgage`
- `LOAN`: `{ loanAmount: number (>0), loanTermYears: number (>0), annualInterestRatePercent?: number }` → `BusinessLoanEngine.calculateLoan`
- `MARGIN`: `{ revenue: number (>0), cost: number (>=0) }` → `ProfitMarginEngine.calculateMargin`
- `ROI`: `{ initialInvestment: number (>0), finalReturn: number (>=0), holdingPeriodYears?: number }` → `RoiEngine.calculateRoi`
- `BREAKEVEN`: `{ fixedCosts: number (>=0), variableCostPerUnit: number (>=0), sellingPricePerUnit: number (>variableCostPerUnit) }` → `BreakEvenEngine.calculateBreakEven`
- `DISCOUNT`: `{ originalPrice: number (>0), discountPercent: number (0..100) }` → `DiscountEngine.calculateDiscount`
- `PERCENTAGE`: `{ mode?: string (PERCENT_OF_Y|X_IS_WHAT_PERCENT|PERCENT_CHANGE), valX: number, valY: number }` → `PercentageEngine.calculatePercentage`

---

### Group 3 — Financial Plans & Checklists (`AgentCapabilityGroup.PLANS`)

| Tool ID | Risk Class | Idempotent | Permissions | Input Schema | Repository / Engine Target |
|---|---|---|---|---|---|
| `plan.list` | `READ_ONLY` | Yes | `NONE` | `status: string?` (`ACTIVE` \| `ARCHIVED` \| `ALL`) | `PlanRepository.getPlansWithProgress` |
| `plan.get_detail` | `READ_ONLY` | Yes | `NONE` | `planId: integer` (`>= 1`) | `PlanRepository.getPlanDetail` |
| `plan.create` | `REVERSIBLE_WRITE` | No (Deduped by key) | `NONE` | `title: string` (required), `description: string?`, `type: string?` (`PlanType` enum) | `PlanRepository.createPlan` + `DexCalcWidgetUpdater.updateAll` |
| `plan.rename` | `REVERSIBLE_WRITE` | Yes | `NONE` | `planId: integer` (`>= 1`), `newTitle: string` (required) | `PlanRepository.renamePlan` |
| `plan.add_note` | `REVERSIBLE_WRITE` | No (Deduped by key) | `NONE` | `planId: integer` (`>= 1`), `title: string` (required), `body: string` (required) | `PlanRepository.addNote` |
| `plan.add_checklist` | `REVERSIBLE_WRITE` | No (Deduped by key) | `NONE` | `planId: integer` (`>= 1`), `title: string` (required), `items: array<string>` (required) | `PlanRepository.addChecklist` |
| `plan.add_checklist_item` | `REVERSIBLE_WRITE` | No (Deduped by key) | `NONE` | `planId: integer` (`>= 1`), `parentChecklistItemId: integer` (`>= 1`), `text: string` (required) | `PlanRepository.addChecklistItem` |
| `plan.toggle_checklist_item` | `REVERSIBLE_WRITE` | Yes | `NONE` | `checklistItemId: integer` (`>= 1`), `planId: integer` (`>= 1`), `checked: boolean` (required) | `PlanRepository.toggleChecklistItem` |
| `plan.add_task` | `REVERSIBLE_WRITE` | No (Deduped by key) | `NONE` | `planId: integer` (`>= 1`), `title: string` (required), `description: string?`, `dueAtMillis: integer?` | `PlanRepository.addTask` |
| `plan.toggle_task` | `REVERSIBLE_WRITE` | Yes | `NONE` | `taskId: integer` (`>= 1`), `planId: integer` (`>= 1`), `completed: boolean` (required) | `PlanRepository.toggleTask` |
| `plan.add_metric` | `REVERSIBLE_WRITE` | No (Deduped by key) | `NONE` | `planId: integer` (`>= 1`), `label: string` (required), `value: string` (required), `unit: string?` | `PlanRepository.addMetric` |
| `plan.archive` | `REVERSIBLE_WRITE` | Yes | `NONE` | `planId: integer` (`>= 1`), `archived: boolean` (required) | `PlanRepository.updatePlanStatus` |
| `plan.delete` | **`DESTRUCTIVE_OR_SENSITIVE`** | Yes | `NONE` | `planId: integer` (`>= 1`) | `PlanRepository.deletePlan` *(Requires explicit user approval)* |

---

### Group 4 — History & Saved Calculations (`AgentCapabilityGroup.HISTORY_AND_SAVED`)

| Tool ID | Risk Class | Idempotent | Permissions | Input Schema | Repository / Engine Target |
|---|---|---|---|---|---|
| `history.search` | `READ_ONLY` | Yes | `NONE` | `query: string?`, `calculatorId: string?`, `favoritesOnly: boolean?`, `limit: integer?` (`1..100`) | `CalculationHistoryDao.getAllHistory` |
| `saved.search` | `READ_ONLY` | Yes | `NONE` | `query: string?`, `calculatorId: string?` | `SavedCalculationDao.searchSavedCalculations` |
| `saved.get_detail` | `READ_ONLY` | Yes | `NONE` | `savedCalculationId: integer` (`>= 1`) | `SavedCalculationDao.getById` + `CalendarRepository.observeEntriesForSavedCalculation` |
| `saved.recalculate` | `REVERSIBLE_WRITE` | Yes | `NONE` | `savedCalculationId: integer` (`>= 1`), `overrideInputs: object?`, `updateSavedRecord: boolean?` | `SavedCalculationDao` + Calculator Engines |
| `saved.rename` | `REVERSIBLE_WRITE` | Yes | `NONE` | `savedCalculationId: integer` (`>= 1`), `newTitle: string` (required) | `SavedCalculationDao.rename` |
| `saved.duplicate` | `REVERSIBLE_WRITE` | No (Deduped by key) | `NONE` | `savedCalculationId: integer` (`>= 1`) | `SavedCalculationDao.insert` |
| `saved.format_share_text` | `READ_ONLY` | Yes | `NONE` | `savedCalculationId: integer` (`>= 1`) | `SavedCalculationDao.getById` |
| `saved.delete` | **`DESTRUCTIVE_OR_SENSITIVE`** | Yes | `NONE` | `savedCalculationId: integer` (`>= 1`) | `SavedCalculationDao.deleteById` *(Requires explicit user approval)* |
| `history.delete` | **`DESTRUCTIVE_OR_SENSITIVE`** | Yes | `NONE` | `historyId: integer?` (`>= 1`), `clearAll: boolean?` | `CalculationHistoryDao.deleteById` / `clearAll` *(Requires explicit user approval)* |

---

### Group 5 — Calendar, Reminders & Scheduling (`AgentCapabilityGroup.CALENDAR`)

| Tool ID | Risk Class | Idempotent | Permissions | Input Schema | Repository / Engine Target |
|---|---|---|---|---|---|
| `calendar.list_upcoming` | `READ_ONLY` | Yes | `NONE` | `daysAhead: integer?` (`1..365`), `typeFilter: string?` (`ScheduleType`) | `CalendarRepository.observeItemsInRange` |
| `calendar.search` | `READ_ONLY` | Yes | `NONE` | `query: string` (required), `typeFilter: string?` | `CalendarRepository.observeSearchEntries` |
| `calendar.get_detail` | `READ_ONLY` | Yes | `NONE` | `scheduleId: string` (required) | `CalendarRepository.getCalendarItemById` + `formatRecurrenceSummary` |
| `calendar.create_task` | `REVERSIBLE_WRITE` | No (Deduped by key) | `POST_NOTIFICATIONS` | `title`, `startAtMillis`, `description?`, `endAtMillis?`, `allDay?`, `recurrence?`, `reminderOffsetMinutes?`, `linkedPlanId?`, `linkedSavedCalculationId?`, `amount?`, `currencyCode?`, `category?` | `CalendarRepository.createScheduleEntry(TASK)` |
| `calendar.create_reminder` | `REVERSIBLE_WRITE` | No (Deduped by key) | `POST_NOTIFICATIONS` | Same as above (defaults `reminderOffsetMinutes = 0` if omitted) | `CalendarRepository.createScheduleEntry(REMINDER)` + `AndroidReminderScheduler` |
| `calendar.create_event` | `REVERSIBLE_WRITE` | No (Deduped by key) | `POST_NOTIFICATIONS` | Same as above | `CalendarRepository.createScheduleEntry(EVENT)` |
| `calendar.create_financial_date` | `REVERSIBLE_WRITE` | No (Deduped by key) | `POST_NOTIFICATIONS` | Same as above | `CalendarRepository.createScheduleEntry(FINANCIAL_DATE)` |
| `calendar.update_schedule` | `REVERSIBLE_WRITE` | Yes | `POST_NOTIFICATIONS` | `scheduleId: integer` (`>= 1`), `title?`, `description?`, `startAtMillis?`, `reminderOffsetMinutes?` (`-1..10080`), `recurrence?`, `amount?` | `CalendarRepository.updateScheduleEntry` |
| `calendar.complete_item` | `REVERSIBLE_WRITE` | Yes | `NONE` | `scheduleId: string` (required), `completed: boolean` (required) | `CalendarRepository.toggleScheduleCompletion` / `togglePlanTaskCompletion` |
| `calendar.snooze_reminder` | `REVERSIBLE_WRITE` | Yes | `POST_NOTIFICATIONS` | `scheduleId: integer` (`>= 1`), `snoozeMinutes: integer?` (`1..1440`, default 15) | `AndroidReminderScheduler.snoozeReminder` |
| `calendar.delete_item` | **`DESTRUCTIVE_OR_SENSITIVE`** | Yes | `NONE` | `scheduleId: string` (required) | `CalendarRepository.deleteScheduleEntry` / `deletePlanTask` *(Requires explicit user approval)* |

---

### Group 6 — Settings, Notifications & Widgets (`AgentCapabilityGroup.SETTINGS_AND_DEVICE`)

| Tool ID | Risk Class | Idempotent | Permissions | Input Schema | Repository / Engine Target |
|---|---|---|---|---|---|
| `settings.get` | `READ_ONLY` | Yes | `NONE` | *(none)* | `UserSettings` flows |
| `settings.set_theme` | `REVERSIBLE_WRITE` | Yes | `NONE` | `themeMode: string` (`SYSTEM` \| `DARK` \| `LIGHT`) | `UserSettings.setThemeMode` |
| `settings.set_currency` | `REVERSIBLE_WRITE` | Yes | `NONE` | `currencyCode: string` (154 ISO-4217 codes) | `UserSettings.setDefaultCurrency` |
| `settings.set_tax_country` | `REVERSIBLE_WRITE` | Yes | `NONE` | `countryName: string` (6 supported `TaxEngine.SUPPORTED_PRESETS`) | `UserSettings.setTaxCountry` |
| `device.get_notification_status` | `READ_ONLY` | Yes | `NONE` | *(none)* | `AndroidReminderScheduler.isNotificationPermissionGranted` & `canScheduleExactAlarms` |
| `device.request_notification_permission` | `REVERSIBLE_WRITE` | Yes | `POST_NOTIFICATIONS` | *(none)* | `CreateScheduleScreen.requestOrOpenNotificationPermission` |
| `device.refresh_widgets` | `READ_ONLY` | Yes | `NONE` | *(none)* | `DexCalcWidgetUpdater.updateAll` |
