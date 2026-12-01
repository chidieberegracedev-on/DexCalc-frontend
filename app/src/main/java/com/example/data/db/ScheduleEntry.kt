package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "schedule_entries",
    indices = [
        Index("startAt"),
        Index("status"),
        Index("type"),
        Index("linkedPlanId"),
        Index("linkedSavedCalculationId")
    ]
)
data class ScheduleEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String, // TASK, REMINDER, EVENT, FINANCIAL_DATE
    val title: String,
    val description: String = "",
    val startAt: Long, // timestamp millis
    val endAt: Long? = null, // timestamp millis for EVENT duration
    val allDay: Boolean = false,
    val recurrence: String = "NONE", // NONE, DAILY, WEEKLY, MONTHLY, YEARLY, CUSTOM
    val recurrenceInterval: Int = 1,
    val recurrenceEndAt: Long? = null,
    val recurrenceOccurrences: Int? = null,
    val status: String = "ACTIVE", // ACTIVE, COMPLETED, CANCELLED, ARCHIVED
    val completedAt: Long? = null,
    val linkedPlanId: Long? = null,
    val linkedPlanItemId: Long? = null,
    val linkedSavedCalculationId: Long? = null,
    val amount: Double? = null,
    val currencyCode: String? = null,
    val category: String? = null,
    val reminderOffsetMinutes: Int? = null, // e.g. 0, 15, 30, 60, 1440
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class ScheduleType(val displayName: String) {
    TASK("Task"),
    REMINDER("Reminder"),
    EVENT("Event"),
    FINANCIAL_DATE("Financial Date");

    companion object {
        fun fromString(value: String): ScheduleType {
            return try {
                valueOf(value)
            } catch (e: Exception) {
                TASK
            }
        }
    }
}

enum class ScheduleStatus {
    ACTIVE,
    COMPLETED,
    CANCELLED,
    ARCHIVED
}

enum class RecurrenceType(val displayName: String) {
    NONE("Does not repeat"),
    DAILY("Every day"),
    WEEKLY("Every week"),
    MONTHLY("Every month"),
    YEARLY("Every year"),
    CUSTOM("Custom");

    companion object {
        fun fromString(value: String): RecurrenceType {
            return try {
                valueOf(value)
            } catch (e: Exception) {
                NONE
            }
        }
    }
}
