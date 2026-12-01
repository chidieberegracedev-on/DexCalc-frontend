package com.example.data.calendar

/**
 * ReminderScheduler abstraction for Phase 4.
 *
 * NOTE: As per product specifications, actual Android notification delivery (AlarmManager/WorkManager/
 * NotificationManager channels/permissions) is deferred to the next phase.
 * This abstraction and its [NoOpReminderScheduler] implementation cleanly handle the contract
 * without registering background OS alarms or requesting runtime notification permissions.
 */
interface ReminderScheduler {
    fun scheduleReminder(scheduleId: Long, timeMillis: Long, offsetMinutes: Int?)
    fun cancelReminder(scheduleId: Long)
}

class NoOpReminderScheduler : ReminderScheduler {
    override fun scheduleReminder(scheduleId: Long, timeMillis: Long, offsetMinutes: Int?) {
        // Intentionally no-op in Phase 4. Reminder configuration is stored in the database.
    }

    override fun cancelReminder(scheduleId: Long) {
        // Intentionally no-op in Phase 4.
    }
}
