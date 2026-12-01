package com.example.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.calendar.RecurrenceResolver
import com.example.data.db.DexCalcDatabase
import com.example.data.db.ScheduleStatus
import com.example.telemetry.DexAnalytics
import com.example.widget.DexCalcWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderBroadcastReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ReminderReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val scheduleId = intent.getLongExtra(AndroidReminderScheduler.EXTRA_SCHEDULE_ID, -1L)
        if (scheduleId <= 0) {
            Log.w(TAG, "Invalid schedule id received: $scheduleId")
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = DexCalcDatabase.getDatabase(context)
                val schedule = db.scheduleDao().getEntryById(scheduleId)

                if (schedule == null) {
                    Log.d(TAG, "Schedule $scheduleId not found (deleted), skipping notification")
                    return@launch
                }

                // Verify schedule is still active and reminder is still enabled
                if (schedule.status != ScheduleStatus.ACTIVE.name || schedule.reminderOffsetMinutes == null) {
                    Log.d(TAG, "Schedule $scheduleId is inactive or reminder disabled, skipping")
                    return@launch
                }

                // Verify task is not completed
                if (schedule.completedAt != null) {
                    Log.d(TAG, "Schedule $scheduleId is already completed, skipping notification")
                    return@launch
                }

                // Retrieve plan title if linked
                val planTitle = schedule.linkedPlanId?.let { planId ->
                    db.planDao().getPlanById(planId)?.title
                }

                // Post notification
                NotificationHelper.postReminderNotification(context, schedule, planTitle)

                // Privacy-safe categorical telemetry
                DexAnalytics.logEvent(
                    "reminder_delivered",
                    mapOf("type" to schedule.type)
                )

                // If schedule is recurring, compute and schedule the next occurrence
                if (schedule.recurrence != "NONE" && schedule.recurrence.isNotBlank()) {
                    val now = System.currentTimeMillis()
                    val nextOccurrence = RecurrenceResolver.getNextOccurrence(
                        schedule.startAt,
                        schedule.recurrence,
                        schedule.recurrenceInterval,
                        now
                    )

                    if (nextOccurrence != null && (schedule.recurrenceEndAt == null || nextOccurrence <= schedule.recurrenceEndAt)) {
                        AndroidReminderScheduler(context).scheduleReminder(
                            schedule.id,
                            nextOccurrence,
                            schedule.reminderOffsetMinutes
                        )
                        Log.i(TAG, "Scheduled next occurrence for recurring schedule $scheduleId at $nextOccurrence")
                    }
                }

                // Update widgets with latest status
                DexCalcWidgetUpdater.updateAll(context)

            } catch (e: Exception) {
                Log.e(TAG, "Error delivering reminder for $scheduleId", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
