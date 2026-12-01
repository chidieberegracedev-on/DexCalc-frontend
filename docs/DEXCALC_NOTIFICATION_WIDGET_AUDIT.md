# DexCalc Android — Notification, Permission & Widget Audit Report

This document records the code-level root-cause investigation and engineering fixes for the three physical-device issues reported during testing.

---

## Issue 1: Permission Explainer Button Did Not Visibly Trigger the Android System Permission Flow

### Root Cause (Confirmed in Source Code)
1. **Detached `ConfigurationContext` broke `context.findActivity()`**:
   - In `MainActivity.kt` (lines 76–78 & 117), `LocalContext` was overridden with `baseContext.createConfigurationContext(localizedConfiguration)`.
   - In Android, `Context.createConfigurationContext()` returns a standalone `ContextImpl` instance that is **not** a `ContextWrapper` around `MainActivity`.
   - In `CreateScheduleScreen.kt` (lines 876–896), clicking the **"Enable"** button on the educational notification permission dialog called `val activity = context.findActivity()`. Because `LocalContext.current` was the detached configuration context, `context.findActivity()` returned **`null`**.
2. **Silent `AndroidRuntimeException` in the `else` fallback branch**:
   - When `activity == null`, `CreateScheduleScreen.kt` fell into the `else` branch (line 885) and called `context.startActivity(intent)` for `Settings.ACTION_APP_NOTIFICATION_SETTINGS` on a non-Activity `Context` **without** `Intent.FLAG_ACTIVITY_NEW_TASK`.
   - Android threw `android.util.AndroidRuntimeException: Calling startActivity() from outside of an Activity context requires the FLAG_ACTIVITY_NEW_TASK flag`, which was silently swallowed by `catch (e: Exception) {}` (lines 890 & 894).
   - The exact same silent crash occurred in `HomeNotificationsInboxSheet.kt` (line 132: `runCatching { context.startActivity(intent) }`).
3. **Simultaneous `AlertDialog` and `ModalBottomSheet` collision**:
   - Tapping the Reminder row in `CreateScheduleScreen.kt` (lines 435–440) set `showNotificationPermissionDialog = true` and `showReminderSheet = true` on the same frame, causing the bottom sheet to obscure/conflict with the dialog.

### Engineering Fix Implemented
1. **`MainActivity.kt`**: Wrapped `configContext` inside a `ContextWrapper(this@MainActivity)` that delegates `getResources()` and `getAssets()` to `configContext` while preserving `this@MainActivity` as `baseContext`. `LocalContext.current.findActivity()` now resolves to `MainActivity` across the entire app.
2. **`CreateScheduleScreen.kt` & `HomeNotificationsInboxSheet.kt`**:
   - Added `rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission())` (guarded by `LocalActivityResultRegistryOwner.current`) so tapping **"Enable"** directly launches the Android 13+ (`POST_NOTIFICATIONS`) system runtime permission prompt.
   - If the permission was previously permanently denied (`!shouldShowRequestPermissionRationale`), or on Android < 13 where notifications are disabled at the OS channel level, `openAppNotificationSettings(context)` launches `Settings.ACTION_APP_NOTIFICATION_SETTINGS` with `Intent.FLAG_ACTIVITY_NEW_TASK`.
   - Removed the simultaneous `showNotificationPermissionDialog = true` trigger when opening the Reminder offset sheet; the permission check now triggers cleanly after the user selects a non-null reminder offset.

---

## Issue 2: Scheduling a Notification Did Not Produce the Expected Notification or Sound

### Root Cause (Confirmed in Source Code)
1. **Selecting the `"Reminder"` type chip left `reminderOffsetMinutes = null`**:
   - In `CreateScheduleScreen.kt` (line 95), `reminderOffsetMinutes` was initialized only once (`if (initialType == ScheduleType.REMINDER) 15 else null`).
   - When a user opened `CreateScheduleScreen` from the Calendar `+` button (`initialType = ScheduleType.TASK`) and tapped the **Reminder** type chip (line 259: `selectedType = type`), `reminderOffsetMinutes` remained `null`. Saving the Reminder persisted `reminderOffsetMinutes = null`, causing `AndroidReminderScheduler` to cancel/skip scheduling any alarm.
2. **Hardcoded `10:00 AM` default time & silent past-offset drop in `AndroidReminderScheduler`**:
   - `CreateScheduleScreen.kt` defaulted `startHour = 10, startMinute = 0`. Creating a schedule after 10:00 AM on the current day without manually changing the time picker resulted in a timestamp earlier today.
   - Furthermore, in `AndroidReminderScheduler.kt` (lines 64–71), `val triggerMillis = timeMillis - (offsetMinutes * 60_000L)` immediately returned without scheduling if `triggerMillis <= now`. When a user scheduled a reminder for the current minute (where `Calendar.SECOND = 0` made `timeMillis` up to 59 seconds earlier than `now`) or scheduled an event 10 minutes from now with a `15m before` offset, `triggerMillis <= now` was true and the alarm was **silently dropped**.
3. **Notification Channel Audio Attributes**:
   - `NotificationHelper.kt` used `AudioAttributes.USAGE_NOTIFICATION_EVENT` without `NotificationCompat.DEFAULT_ALL` and lacked a distinct `Uri` `data` on the notification `PendingIntent`.

### Engineering Fix Implemented
1. **`CreateScheduleScreen.kt`**:
   - Default `startHour`/`startMinute` now initializes to the next upcoming hour (`nowHour + 1`) when `initialHour` is not explicitly provided.
   - Selecting `ScheduleType.REMINDER` automatically sets `reminderOffsetMinutes = 0` ("At time of event") whenever `reminderOffsetMinutes == null`.
2. **`AndroidReminderScheduler.kt`**:
   - If `rawTriggerMillis <= now` because the offset window has already begun or because seconds were truncated to `:00`, while the event itself is still upcoming or within the current 60-second grace window (`timeMillis >= now - 60_000L`), `triggerMillis` is clamped to `now + 5_000L` so the alarm fires in 5 seconds instead of being silently dropped.
   - Added `snoozeReminder(scheduleId, snoozeMinutes)` and distinct `Uri.parse("dexcalc://reminder/$scheduleId")` `Intent` data.
3. **`NotificationHelper.kt`**:
   - Configured `AudioAttributes.USAGE_NOTIFICATION`, `NotificationCompat.DEFAULT_ALL`, `NotificationCompat.VISIBILITY_PUBLIC`, and distinct `Uri.parse("dexcalc://notification/schedule_${schedule.id}")` on the notification `PendingIntent`.

---

## Issue 3: Home-Screen Widget Displayed Poorly Organized or Apparently Random Content

### Root Cause (Confirmed in Source Code)
1. **Raw DB query bypassed recurring schedules and plan tasks**:
   - `UpcomingGlanceWidget.kt` and `TodayGlanceWidget.kt` queried `db.scheduleDao().getActiveSchedulesSnapshot()` directly, ignoring recurring schedule expansions (`RecurrenceResolver.expandItemForRange`) and Plan milestones/tasks (`planItemDao`).
2. **Raw internal enum names in `GoalsGlanceWidget`**:
   - `GoalsGlanceWidget.kt` (line 167) rendered raw enum strings (`SAVINGS_PLAN`, `FINANCIAL_PLAN`) directly from `plan.type` instead of `PlanType.fromString(plan.type).displayName` ("Savings Plan", "Financial Plan") and showed no task/checklist completion progress.
3. **`PendingIntent` collisions across widget rows**:
   - Every row in `UpcomingGlanceWidget`, `TodayGlanceWidget`, and `GoalsGlanceWidget` created an `Intent(context, MainActivity::class.java)` with `action = Intent.ACTION_VIEW` and only differed by `putExtra(EXTRA_DEEP_LINK_ROUTE, ...)`. Because Android's `PendingIntent` matching ignores extras when `data` is null, row clicks collided.
4. **Incomplete widget refresh triggers**:
   - `DexCalcWidgetUpdater.updateAll` only sent broadcast intents without calling `GlanceAppWidget.updateAll(context)`, and `MainViewModel` did not refresh widgets on Plan or Checklist mutations.

### Engineering Fix Implemented
1. **`DexCalcWidgetUpdater.kt`**:
   - Added `UpcomingGlanceWidget().updateAll(context)`, `TodayGlanceWidget().updateAll(context)`, and `GoalsGlanceWidget().updateAll(context)`.
   - Added unified suspend data loaders (`loadUpcomingWidgetItems`, `loadTodayWidgetItems`, `loadGoalsWidgetItems`) that expand recurring schedules via `RecurrenceResolver`, include incomplete Plan tasks with due dates, format `PlanType.displayName`, and compute real milestone/checklist completion percentages.
2. **`UpcomingGlanceWidget.kt`, `TodayGlanceWidget.kt`, `GoalsGlanceWidget.kt` & `MainViewModel.kt`**:
   - Assigned unique `data = Uri.parse("dexcalc://widget/...")` on every widget header and row `Intent`.
   - Updated widget typography, dark/light surfaces (`#141416`/`#1E1E21`/`#00E676` dark and `#FFFFFF`/`#F4F5F7`/`#00A854` light), financial amount badges, and completion percentage badges.
   - Wired `refreshWidgets()` into all Plan, Checklist, and Task mutation methods in `MainViewModel.kt`.
