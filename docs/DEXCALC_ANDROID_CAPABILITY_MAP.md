# DexCalc Android — Complete Application Audit & Capability Map

**Application Package (`applicationId`)**: `com.aistudio.dexcalc.financial`  
**Android Namespace**: `com.example`  
**Version**: `versionName = "20.0"`, `versionCode = 20`  
**Core Product Workflow**: **Calculate → Save → Plan → Schedule → Remember → Act → Track → Review**

> **Repository Access Note**: The external backend repository (`https://github.com/chidieberegracedev-on/dexcalculator-backend-`) is private/inaccessible from the Android build container. As instructed in Section 1 of the assignment, the Android agent integration uses the v1 API contract specified in the assignment and maps 100% of local capabilities from verified Android source code.

---

## A. Navigation & Screen Inventory

All navigation routes are centrally defined in `app/src/main/java/com/example/ui/navigation/NavRoutes.kt` and wired in `app/src/main/java/com/example/MainActivity.kt` (`DexCalcApp` `NavHost`).

| Destination / Screen | Route Pattern | Source File | Parameters & Deep-Link Support |
|---|---|---|---|
| **Home** | `home` | `ui/screens/HomeScreen.kt` | Bottom nav root tab #1. Opens `NotificationInboxSheet`, `GlobalSearchSheet`, `QuickReminderOffsetSheet`. |
| **Calculate (Discovery Hub)** | `calculate` | `ui/screens/CalculatorsGridScreen.kt` | Bottom nav root tab #2. Live search, category chips (`all`, `most_used`, `business`, `personal`, `investing`), favorites, native ad slot. |
| **Plans** | `plans` | `ui/screens/PlansScreen.kt` | Bottom nav root tab #3. Active/Archived filter, search, progress cards. |
| **Create Plan** | `create_plan?calcId={calcId}` | `ui/screens/CreatePlanScreen.kt` | Optional `calcId: Long` (`-1L` default) to auto-attach a `SavedCalculation`. |
| **Plan Detail Workspace** | `plan_detail/{planId}` | `ui/screens/PlanDetailScreen.kt` | `planId: Long`. Supports Notes, Checklists, Tasks, Calculations, Metrics, Rename, Archive/Unarchive, Delete, Schedule Milestone. Deep-linkable from Glance Goals widget (`EXTRA_DEEP_LINK_ROUTE`). |
| **Calendar** | `calendar` | `ui/screens/CalendarScreen.kt` | Bottom nav root tab #4. Supports `MONTH`, `WEEK`, `DAY`, `AGENDA` (`CalendarViewMode`), search, type filters (`TASK`, `REMINDER`, `EVENT`, `FINANCIAL_DATE`). Deep-linkable from Upcoming & Today Glance widgets. |
| **Create Schedule** | `create_schedule?type={type}&dateMillis={dateMillis}&hour={hour}&minute={minute}&planId={planId}&calcId={calcId}` | `ui/screens/CreateScheduleScreen.kt` | Optional query parameters for pre-selecting `ScheduleType`, date, time, linked `Plan`, or linked `SavedCalculation`. |
| **Schedule Detail** | `schedule_detail/{scheduleId}` | `ui/screens/ScheduleDetailScreen.kt` | `scheduleId: String` (`schedule_{id}`, `schedule_{id}_{occurrenceMillis}`, or `plan_task_{id}`). Deep-linkable from Android notifications and Glance widgets. |
| **Saved Calculations ("My Calculations")** | `saved_calculations` | `ui/screens/MyCalculationsScreen.kt` | Searchable list of user-saved calculations with quick actions (Open, Recalculate, Rename, Duplicate, Add to Plan, Schedule, Delete). |
| **Saved Calculation Detail** | `saved_calculation_detail/{calculationId}` | `ui/screens/SavedCalculationDetailScreen.kt` | `calculationId: Long`. Full breakdown, linked plans, linked schedules, Recalculate, Copy, Share, Rename, Duplicate, Delete. |
| **Calculation History** | `history` | `ui/screens/HistoryScreen.kt` | Chronological log of calculations, filterable by Favorites, searchable, single/batch delete, clear all. |
| **More Hub** | `more` | `ui/screens/MoreScreen.kt` | Bottom nav root tab #5. Entry point to My Calculations, History, Learn, Widget Manager, Settings, Help Center, Send Feedback, Request Calculator. |
| **Learn (Financial Guides)** | `learn` | `ui/screens/LearnScreen.kt` | Educational guides and worked examples linked to each calculator. |
| **Widget Manager** | `widget_manager` | `ui/screens/WidgetManagerScreen.kt` | Previews and pins `UpcomingGlanceWidget`, `TodayGlanceWidget`, and `GoalsGlanceWidget` via `AppWidgetManager.requestPinAppWidget`. |
| **Settings** | `settings` | `ui/screens/SettingsScreen.kt` | Theme (`SYSTEM`, `DARK`, `LIGHT`), Default Currency, Tax Country, App Language, Number Format, Calculator behavior toggles, Privacy/Telemetry toggles, Clear History. |
| **Help Center** | `help_center` | `ui/screens/support/HelpCenterScreen.kt` | Offline FAQ & troubleshooting documentation. |
| **Send Feedback** | `send_feedback` | `ui/screens/support/SendFeedbackScreen.kt` | Structured feedback composer launching email intent. |
| **Calculator Request** | `calculator_request` | `ui/screens/support/CalculatorRequestScreen.kt` | Feature request form for new calculators. |
| **11 Calculator Screens** | `calc_currency`, `calc_salary`, `calc_tax`, `calc_compound`, `calc_mortgage`, `calc_loan`, `calc_margin`, `calc_roi`, `calc_breakeven`, `calc_discount`, `calc_percentage` | `ui/screens/calculators/*` | Registered in `CalculatorRegistry.kt`. Support `restoredCalculationState` for one-tap Recalculate from Saved Calculations. |

---

## B. Calculator Inventory (All 11 Calculators)

All calculators return `com.example.engine.SmartResult` (`primaryResult`, `primaryLabel`, `supportingMetrics`, `breakdownRows`, `formulaText`, `workedExampleText`, `insightMessage`) and render via `ui/components/SmartResultCard.kt`, which provides:
- **Save to My Calculations** (`SavedCalculationDao.insert`)
- **Automatic History Logging** (`MainViewModel.processCalculation` with signature deduplication into `CalculationHistoryDao`)
- **Copy Result to Clipboard** (`ClipboardManager`)
- **Share Formatted Text** (`Intent.ACTION_SEND`)
- **Favorite Toggle** (`CalculationHistoryDao.updateFavorite`)
- **Recalculate Restoration** (`MainViewModel.prepareRecalculate`)

| # | Key (`calculatorId`) | Title & Route | Screen & Engine Class | Input Parameters & Validation | Engine Method & Output Structure | Presets / Special Capabilities |
|---|---|---|---|---|---|---|
| 1 | `CURRENCY` | **Currency Converter** (`calc_currency`) | `CurrencyConverterScreen.kt` / `CurrencyRepository.kt` | `amount: Double >= 0`, `fromCurrencyCode: String` (ISO-4217), `toCurrencyCode: String` (ISO-4217) | `CurrencyRepository.convertCurrency(amount, from, to): SmartResult` (`BigDecimal` `MathContext(12, HALF_UP)`). Outputs converted amount, unit rate, inverse rate, rate source (`Live`/`Cached`/`Bundled Fallback`). | 154 ISO-4217 currencies (`ALL_CURRENCIES`), 6-hour `CurrencyCacheManager`, Frankfurter live API (`FrankfurterClient`). |
| 2 | `SALARY` | **Salary Calculator** (`calc_salary`) | `SalaryCalculatorScreen.kt` / `SalaryEngine.kt` | `grossAmount: Double > 0`, `isAnnualInput: Boolean`, `taxPercentage: Double (0..100)`, `pensionPercentage: Double (0..100)`, `bonusAmount: Double >= 0` | `SalaryEngine.calculateSalary(...)`: Net Monthly Take-Home, Net Annual Pay, Total Deductions, Effective Deduction Rate. | Monthly vs. Annual toggle, serialized state `SALARY\|gross=...\|isMonthly=...\|tax=...\|pension=...\|bonus=...`. |
| 3 | `TAX` | **Tax Calculator** (`calc_tax`) | `TaxCalculatorScreen.kt` / `TaxEngine.kt` (`data/tax/`) | `grossIncome: Double > 0`, `profile: TaxProfile`, `selectedFilingStatusId: String?`, `manualTaxRate: Double?`, `manualDeduction: Double?` | `TaxEngine.calculateTax(...)`: Net Annual Income, Net Monthly Income, Total Tax Payable, Effective Tax Rate, Marginal Rate, Taxable Income, Band-by-band breakdown. | **6 Supported Presets**: `Nigeria` (NG), `United States` (US: `SINGLE`, `JOINT`, `HEAD_OF_HOUSEHOLD`), `United Kingdom` (GB), `Canada` (CA), `Australia` (AU), `Generic Mode` (GEN). (190 additional countries marked `planned`). |
| 4 | `COMPOUND` | **Compound Interest** (`calc_compound`) | `CompoundInterestScreen.kt` / `CompoundInterestEngine.kt` | `principal: Double >= 0`, `annualRatePercent: Double >= 0`, `years: Int (1..100)`, `compoundingFrequency: Int (1,2,4,12)`, `monthlyContribution: Double >= 0` | `CompoundInterestEngine.calculateCompoundInterest(...)`: `CompoundInterestResult` (`smartResult` + `yearlyGrowthPoints: List<YearlyGrowthPoint>`). | Interactive `GrowthChart` (`ui/components/GrowthChart.kt`) + compounding frequency selector (Monthly, Quarterly, Semi-Annual, Annual). |
| 5 | `MORTGAGE` | **Mortgage Calculator** (`calc_mortgage`) | `MortgageCalculatorScreen.kt` / `MortgageEngine.kt` | `homePrice: Double > 0`, `downPayment: Double < homePrice`, `loanTermYears: Int (1..50)`, `annualInterestRatePercent: Double`, `propertyTaxAnnual: Double`, `insuranceAnnual: Double`, `hoaMonthly: Double`, `pmiRatePercent: Double`, `extraMonthlyPayment: Double` | `MortgageEngine.calculateMortgage(...)` + `getAmortizationSchedule(...)`: Total Monthly Payment (P&I + Tax + Insurance + HOA + PMI), Loan Principal, Total Interest, Payoff Time Saved. | Automatic PMI detection when down payment < 20%; full yearly amortization schedule. |
| 6 | `LOAN` | **Business Loan** (`calc_loan`) | `BusinessLoanScreen.kt` / `BusinessLoanEngine.kt` | `loanAmount: Double > 0`, `annualInterestRatePercent: Double >= 0`, `loanTermYears: Double > 0` | `BusinessLoanEngine.calculateLoan(...)`: Monthly Payment, Total Repayment, Total Interest Cost, Interest-to-Principal Ratio. | Supports fractional loan terms and 0% interest edge cases. |
| 7 | `MARGIN` | **Profit Margin** (`calc_margin`) | `ProfitMarginScreen.kt` / `ProfitMarginEngine.kt` | `revenue: Double > 0`, `cost: Double >= 0` | `ProfitMarginEngine.calculateMargin(...)`: Gross Profit Margin %, Net Profit Amount, Markup %, Cost-to-Revenue Ratio. | Distinguishes Margin % vs. Markup % with worked formulas. |
| 8 | `ROI` | **ROI Calculator** (`calc_roi`) | `RoiCalculatorScreen.kt` / `RoiEngine.kt` | `initialInvestment: Double > 0`, `finalReturn: Double >= 0`, `holdingPeriodYears: Double?` | `RoiEngine.calculateRoi(...)`: Total ROI %, Net Profit/Loss, Annualized ROI (CAGR) when `holdingPeriodYears > 0`, Investment Multiple (`x`). | Optional holding period for CAGR computation. |
| 9 | `BREAKEVEN` | **Break-even** (`calc_breakeven`) | `BreakEvenScreen.kt` / `BreakEvenEngine.kt` | `fixedCosts: Double >= 0`, `variableCostPerUnit: Double >= 0`, `sellingPricePerUnit: Double > variableCostPerUnit` | `BreakEvenEngine.calculateBreakEven(...)`: Break-Even Units (ceiling), Break-Even Revenue, Contribution Margin per Unit, Contribution Margin Ratio %. | Strict guard preventing division by zero when `sellingPricePerUnit <= variableCostPerUnit`. |
| 10 | `DISCOUNT` | **Discount Calculator** (`calc_discount`) | `DiscountCalculatorScreen.kt` / `DiscountEngine.kt` | `originalPrice: Double > 0`, `discountPercent: Double (0..100)` | `DiscountEngine.calculateDiscount(...)`: Final Price, Amount Saved, Effective Discount %. | Instant savings breakdown. |
| 11 | `PERCENTAGE` | **Percentage Calculator** (`calc_percentage`) | `PercentageCalculatorScreen.kt` / `PercentageEngine.kt` | `mode: PercentageMode`, `valX: Double`, `valY: Double` | `PercentageEngine.calculatePercentage(...)`: Supports `PERCENT_OF_Y` (X% of Y), `X_IS_WHAT_PERCENT` (X is what % of Y), `PERCENT_CHANGE` (% change from X to Y). | 3-mode selector tabs. |

---

## C. Plans & Financial Planning System

- **Room Entities (`data/db/`)**:
  - `Plan` (`plans` table): `id`, `title`, `description`, `type` (`PlanType`: `SAVINGS_PLAN`, `BUDGET_PLAN`, `DEBT_PAYOFF_PLAN`, `INVESTMENT_PLAN`, `BUSINESS_PLAN`, `TAX_PLAN`, `FINANCIAL_PLAN`), `status` (`PlanStatus`: `ACTIVE`, `ARCHIVED`), `createdAt`, `updatedAt`.
  - `PlanItem` (`plan_items` table, foreign key `planId` CASCADE): `id`, `planId`, `itemType` (`PlanItemType`: `NOTE`, `CHECKLIST`, `TASK`, `CALCULATION`, `METRIC`), `title`, `content`, `linkedSavedCalculationId`, `metricValue`, `metricUnit`, `isCompleted`, `dueAt`, `sortOrder`, `createdAt`, `updatedAt`.
  - `PlanChecklistItem` (`plan_checklist_items` table, foreign key `planItemId` CASCADE): `id`, `planItemId`, `text`, `isChecked`, `sortOrder`, `createdAt`.
- **Repository (`data/repository/PlanRepository.kt`)**:
  - `getPlansWithProgress(searchQuery, statusFilter): Flow<List<PlanWithProgress>>`
  - `getPlanDetail(planId): Flow<PlanDetailData?>`
  - Progress calculation: `completedActionable = completedTasks + completedChecklistItems`, `totalActionable = totalTasks + totalChecklistItems`, `progressFraction = completedActionable / totalActionable`.
  - Mutations: `createPlan`, `renamePlan`, `updatePlanStatus` (archive/unarchive), `deletePlan`, `addNote`, `updateNote`, `addChecklist`, `addChecklistItem`, `toggleChecklistItem`, `deleteChecklistItem`, `addTask`, `toggleTask`, `updateTask`, `addCalculationReference`, `addMetric`, `updateMetric`, `deleteItem`.

---

## D. Calendar & Scheduling System

- **Room Entity (`data/db/ScheduleEntry.kt`)**:
  - `schedules` table: `id`, `type` (`ScheduleType`: `TASK`, `REMINDER`, `EVENT`, `FINANCIAL_DATE`), `title`, `description`, `startAt`, `endAt`, `allDay`, `recurrence` (`NONE`, `DAILY`, `WEEKLY`, `MONTHLY`, `YEARLY`, or `CUSTOM:FREQ=...;INTERVAL=...;BYDAY=...;END=...`), `recurrenceInterval`, `recurrenceEndAt`, `linkedPlanId`, `linkedPlanItemId`, `linkedSavedCalculationId`, `amount`, `currencyCode`, `category`, `status` (`ACTIVE`, `COMPLETED`, `ARCHIVED`), `completedAt`, `reminderOffsetMinutes`, `createdAt`, `updatedAt`.
- **Recurrence & Projection (`data/calendar/CalendarDomainModels.kt` & `CustomRecurrenceModels.kt`)**:
  - `RecurrenceResolver.expandItemForRange(entry, rangeStart, rangeEnd)` projects virtual occurrences (`schedule_{id}_{occurrenceMillis}`) up to 730 iterations.
  - `RecurrenceResolver.getNextOccurrence(startAt, recurrence, interval, afterTimeMillis)` computes the next alarm trigger for `ReminderBroadcastReceiver` and `BootCompletedReceiver`.
- **Views (`ui/screens/CalendarScreen.kt`)**:
  - `CalendarViewMode.MONTH`, `WEEK`, `DAY`, and `AGENDA`.
  - Combines `ScheduleEntry` rows (`CalendarItemSource.SCHEDULE_ENTRY`) and incomplete `PlanItem` tasks with `dueAt != null` (`CalendarItemSource.PLAN_TASK`).

---

## E. History & Saved Calculations

- **Calculation History (`data/db/CalculationHistory.kt`, `CalculationHistoryDao.kt`)**:
  - Table `calculation_history`: `id`, `calculatorType`, `calculatorTitle`, `inputsJson`, `resultSummary`, `resultJson`, `timestamp`, `isFavorite`.
  - Deduplicated in `MainViewModel.processCalculation` via `lastCalculationHashes[calculatorType]` so repeated taps with identical inputs do not spam history or ad counters.
- **Saved Calculations (`data/db/SavedCalculation.kt`, `SavedCalculationDao.kt`)**:
  - Table `saved_calculations`: `id`, `title`, `calculatorId`, `calculatorTitle`, `inputState` (pipe-delimited key-value state), `inputsSummary`, `resultState`, `resultSummary`, `notes`, `currencyContext`, `createdAt`, `updatedAt`.
  - Supports full restoration into any calculator screen (`MainViewModel.prepareRecalculate`), linking to Plans (`PlanItemType.CALCULATION`), and linking to Calendar schedules (`linkedSavedCalculationId`).

---

## F. Android System Capabilities

- **Manifest Permissions (`app/src/main/AndroidManifest.xml`)**:
  - `INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `SCHEDULE_EXACT_ALARM`, `VIBRATE`.
- **Alarms & Notifications (`com.example.reminder.*`)**:
  - `AndroidReminderScheduler`: Schedules exact alarms (`setExactAndAllowWhileIdle` when `canScheduleExactAlarms() == true`) with graceful inexact fallback (`setAndAllowWhileIdle`), near-term offset clamping (`now + 5_000L`), and `snoozeReminder`.
  - `NotificationHelper`: Channel `dexcalc_reminders` (`IMPORTANCE_HIGH`, `AudioAttributes.USAGE_NOTIFICATION`, `NotificationCompat.DEFAULT_ALL`), privacy-safe notification content (omits sensitive financial amounts from lock-screen text), deep-links to `schedule_detail/{scheduleId}`.
  - `ReminderBroadcastReceiver` & `BootCompletedReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED`).
- **Home-Screen Widgets (`com.example.widget.*`)**:
  - `UpcomingGlanceWidget` (`UpcomingGlanceReceiver`, `@xml/widget_upcoming_info`)
  - `TodayGlanceWidget` (`TodayGlanceReceiver`, `@xml/widget_today_info`)
  - `GoalsGlanceWidget` (`GoalsGlanceReceiver`, `@xml/widget_goals_info`)
  - Updated via `DexCalcWidgetUpdater.updateAll(context)`.
- **Preferences (`data/preferences/UserSettings.kt`)**:
  - Jetpack DataStore (`dexcalc_settings`) storing theme mode (`SYSTEM`/`DARK`/`LIGHT`), default currency (`USD`), tax country (`Nigeria` default), language (`system`), number format (`1,234.56`), favorite calculators, usage counts, and calculator behavior flags.
