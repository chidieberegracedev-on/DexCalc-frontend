package com.example.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.example.data.calendar.ReminderScheduler
import com.example.data.db.DexCalcDatabase
import com.example.telemetry.DexAnalytics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AndroidReminderScheduler(
    private val context: Context
) : ReminderScheduler {

    companion object {
        private const val TAG = "ReminderScheduler"
        const val ACTION_REMINDER_ALARM = "com.example.reminder.ACTION_REMINDER_ALARM"
        const val EXTRA_SCHEDULE_ID = "com.example.reminder.EXTRA_SCHEDULE_ID"

        fun getRequestCode(scheduleId: Long): Int {
            return (scheduleId.hashCode() and 0x7FFFFFFF)
        }
    }

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    /**
     * Checks if the app has permission to schedule exact alarms (Android 12+ / API 31+).
     */
    fun canScheduleExactAlarms(): Boolean {
        if (alarmManager == null) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    /**
     * Checks if notifications are enabled for the app.
     */
    fun isNotificationPermissionGranted(): Boolean {
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    override fun scheduleReminder(scheduleId: Long, timeMillis: Long, offsetMinutes: Int?) {
        if (alarmManager == null) {
            Log.w(TAG, "AlarmManager unavailable, skipping reminder schedule")
            return
        }

        // If offset is null, reminder is explicitly disabled
        if (offsetMinutes == null) {
            cancelReminder(scheduleId)
            return
        }

        val rawTriggerMillis = timeMillis - (offsetMinutes * 60_000L)
        val now = System.currentTimeMillis()

        // If the event itself is already more than 60s in the past, do not schedule
        if (rawTriggerMillis <= now && timeMillis < now - 60_000L) {
            Log.d(TAG, "Event time is in the past for schedule $scheduleId ($timeMillis < $now)")
            return
        }

        // If the offset window has already started (e.g. event is 5m away with 15m offset,
        // or user scheduled for the current minute where seconds=0), fire in 5 seconds.
        val triggerMillis = if (rawTriggerMillis <= now) {
            now + 5_000L
        } else {
            rawTriggerMillis
        }

        scheduleAlarmAt(scheduleId, triggerMillis, offsetMinutes)
    }

    /**
     * Returns true if a broadcast [PendingIntent] is currently registered for [scheduleId].
     */
    fun isReminderAlarmRegistered(scheduleId: Long): Boolean {
        if (alarmManager == null) return false
        val intent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            action = ACTION_REMINDER_ALARM
            data = android.net.Uri.parse("dexcalc://reminder/$scheduleId")
            putExtra(EXTRA_SCHEDULE_ID, scheduleId)
        }
        val requestCode = getRequestCode(scheduleId)
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        return existing != null
    }

    /**
     * Validates that a requested reminder time is not in the past for non-recurring items.
     */
    fun isPastNonRecurringTrigger(
        timeMillis: Long,
        recurrence: String = "NONE",
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val isRecurring = recurrence.isNotBlank() && !recurrence.equals("NONE", ignoreCase = true)
        if (isRecurring) return false
        return timeMillis < nowMillis - 60_000L
    }

    /**
     * Snoozes a reminder for [snoozeMinutes] from now.
     */
    fun snoozeReminder(scheduleId: Long, snoozeMinutes: Int = 15): Long {
        val safeMinutes = snoozeMinutes.coerceIn(1, 1440)
        val triggerMillis = System.currentTimeMillis() + (safeMinutes * 60_000L)
        NotificationHelper.cancelNotification(context, scheduleId)
        scheduleAlarmAt(scheduleId, triggerMillis, offsetMinutes = 0)
        return triggerMillis
    }

    private fun scheduleAlarmAt(scheduleId: Long, triggerMillis: Long, offsetMinutes: Int) {
        if (alarmManager == null) return

        val intent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            action = ACTION_REMINDER_ALARM
            data = android.net.Uri.parse("dexcalc://reminder/$scheduleId")
            putExtra(EXTRA_SCHEDULE_ID, scheduleId)
        }

        val requestCode = getRequestCode(scheduleId)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (canScheduleExactAlarms()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.setExact(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        pendingIntent
                    )
                }
                Log.i(TAG, "Scheduled exact reminder for schedule $scheduleId at $triggerMillis")
            } else {
                // Inexact fallback without crashing
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        pendingIntent
                    )
                } else {
                    alarmManager.set(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        pendingIntent
                    )
                }
                Log.i(TAG, "Scheduled inexact reminder for schedule $scheduleId (exact alarm unavailable)")
            }

            // Privacy-safe telemetry
            DexAnalytics.logEvent(
                "reminder_scheduled",
                mapOf(
                    "has_exact" to canScheduleExactAlarms().toString(),
                    "offset_minutes" to offsetMinutes.toString()
                )
            )
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException scheduling alarm for $scheduleId", e)
            DexAnalytics.logEvent("reminder_schedule_failed", mapOf("reason" to "security_exception"))
        } catch (e: Exception) {
            Log.e(TAG, "Exception scheduling alarm for $scheduleId", e)
            DexAnalytics.logEvent("reminder_schedule_failed", mapOf("reason" to "general_exception"))
        }
    }

    override fun cancelReminder(scheduleId: Long) {
        if (alarmManager == null) return

        val intent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            action = ACTION_REMINDER_ALARM
            data = android.net.Uri.parse("dexcalc://reminder/$scheduleId")
            putExtra(EXTRA_SCHEDULE_ID, scheduleId)
        }

        val requestCode = getRequestCode(scheduleId)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )

        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.i(TAG, "Cancelled reminder alarm for schedule $scheduleId")
        }

        // Also cancel any legacy PendingIntent created without Uri data
        val legacyIntent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            action = ACTION_REMINDER_ALARM
            putExtra(EXTRA_SCHEDULE_ID, scheduleId)
        }
        val legacyPendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            legacyIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (legacyPendingIntent != null) {
            alarmManager.cancel(legacyPendingIntent)
            legacyPendingIntent.cancel()
        }

        NotificationHelper.cancelNotification(context, scheduleId)
    }

    /**
     * Reschedules all active reminders (called after device reboot, package update, or timezone change).
     */
    fun rescheduleAllActiveReminders() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = DexCalcDatabase.getDatabase(context)
                val activeSchedules = db.scheduleDao().getActiveSchedulesWithReminder()
                val now = System.currentTimeMillis()

                var rescheduledCount = 0
                for (schedule in activeSchedules) {
                    val offset = schedule.reminderOffsetMinutes ?: continue
                    val trigger = schedule.startAt - (offset * 60_000L)

                    if (trigger > now) {
                        scheduleReminder(schedule.id, schedule.startAt, offset)
                        rescheduledCount++
                    } else if (schedule.recurrence != "NONE" && schedule.recurrence.isNotBlank()) {
                        // For recurring items, advance to next occurrence
                        val nextOccurrence = com.example.data.calendar.RecurrenceResolver.getNextOccurrence(
                            schedule.startAt,
                            schedule.recurrence,
                            schedule.recurrenceInterval,
                            now
                        )
                        if (nextOccurrence != null && (schedule.recurrenceEndAt == null || nextOccurrence <= schedule.recurrenceEndAt)) {
                            scheduleReminder(schedule.id, nextOccurrence, offset)
                            rescheduledCount++
                        }
                    }
                }
                Log.i(TAG, "Rescheduled $rescheduledCount active reminders")
            } catch (e: Exception) {
                Log.e(TAG, "Error rescheduling active reminders", e)
            }
        }
    }
}
