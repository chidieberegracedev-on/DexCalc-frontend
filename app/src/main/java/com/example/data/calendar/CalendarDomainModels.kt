package com.example.data.calendar

import com.example.data.db.ScheduleType
import java.util.*

enum class CalendarItemSource {
    SCHEDULE_ENTRY,
    PLAN_TASK
}

data class CalendarItem(
    val id: String, // "schedule_$id" or "plan_task_$id"
    val rawId: Long,
    val type: ScheduleType,
    val source: CalendarItemSource,
    val title: String,
    val description: String = "",
    val startAt: Long,
    val endAt: Long? = null,
    val allDay: Boolean = false,
    val isCompleted: Boolean = false,
    val recurrence: String = "NONE",
    val recurrenceInterval: Int = 1,
    val recurrenceEndAt: Long? = null,
    val recurrenceOccurrences: Int? = null,
    val linkedPlanId: Long? = null,
    val linkedPlanTitle: String? = null,
    val linkedPlanItemId: Long? = null,
    val linkedSavedCalculationId: Long? = null,
    val linkedSavedCalculationTitle: String? = null,
    val amount: Double? = null,
    val currencyCode: String? = null,
    val category: String? = null,
    val reminderOffsetMinutes: Int? = null,
    val isOccurrence: Boolean = false,
    val occurrenceDateMillis: Long = startAt
)

enum class CalendarViewMode(val displayName: String) {
    MONTH("Month"),
    WEEK("Week"),
    DAY("Day"),
    AGENDA("Agenda")
}

data class AgendaGroup(
    val title: String,
    val dateMillis: Long,
    val items: List<CalendarItem>
)

object RecurrenceResolver {

    /**
     * Calculates the next occurrence timestamp strictly after [afterMillis].
     * Returns null if recurrence is NONE or cannot advance.
     */
    fun getNextOccurrence(startAt: Long, recurrence: String, interval: Int = 1, afterMillis: Long): Long? {
        if (recurrence == "NONE" || recurrence.isBlank()) return null
        val cal = Calendar.getInstance().apply { timeInMillis = startAt }
        val step = interval.coerceAtLeast(1)
        var count = 0
        while (cal.timeInMillis <= afterMillis && count < 1000) {
            when (recurrence.uppercase()) {
                "DAILY" -> cal.add(Calendar.DAY_OF_YEAR, step)
                "WEEKLY" -> cal.add(Calendar.WEEK_OF_YEAR, step)
                "MONTHLY" -> cal.add(Calendar.MONTH, step)
                "YEARLY" -> cal.add(Calendar.YEAR, step)
                else -> {
                    if (recurrence.startsWith("CUSTOM:")) {
                        val rule = CustomRecurrenceRule.fromRuleString(recurrence, startAt)
                        when (rule.frequency) {
                            RecurrenceFrequency.DAYS -> cal.add(Calendar.DAY_OF_YEAR, rule.interval.coerceAtLeast(1))
                            RecurrenceFrequency.WEEKS -> cal.add(Calendar.WEEK_OF_YEAR, rule.interval.coerceAtLeast(1))
                            RecurrenceFrequency.MONTHS -> cal.add(Calendar.MONTH, rule.interval.coerceAtLeast(1))
                            RecurrenceFrequency.YEARS -> cal.add(Calendar.YEAR, rule.interval.coerceAtLeast(1))
                        }
                    } else {
                        cal.add(Calendar.DAY_OF_YEAR, step)
                    }
                }
            }
            count++
        }
        return if (cal.timeInMillis > afterMillis) cal.timeInMillis else null
    }

    /**
     * Expands a [CalendarItem] into occurrences within [rangeStartMillis, rangeEndMillis].
     * If the item is not recurring, returns a single item if within range.
     */
    fun expandItemForRange(
        item: CalendarItem,
        rangeStartMillis: Long,
        rangeEndMillis: Long
    ): List<CalendarItem> {
        if (item.recurrence == "NONE" || item.recurrence.isBlank()) {
            return if (item.startAt in rangeStartMillis..rangeEndMillis) {
                listOf(item)
            } else {
                emptyList()
            }
        }

        if (item.recurrence.startsWith("CUSTOM:")) {
            return expandCustomRule(item, rangeStartMillis, rangeEndMillis)
        }

        val result = mutableListOf<CalendarItem>()
        val cal = Calendar.getInstance().apply { timeInMillis = item.startAt }
        val durationMillis = if (item.endAt != null && item.endAt > item.startAt) {
            item.endAt - item.startAt
        } else {
            0L
        }

        var occurrenceCount = 0
        val maxOccurrences = item.recurrenceOccurrences ?: 365
        val interval = item.recurrenceInterval.coerceAtLeast(1)

        while (cal.timeInMillis <= rangeEndMillis && occurrenceCount < maxOccurrences) {
            val currentStart = cal.timeInMillis

            if (item.recurrenceEndAt != null && currentStart > item.recurrenceEndAt) {
                break
            }

            if (currentStart in rangeStartMillis..rangeEndMillis) {
                val currentEnd = if (durationMillis > 0) currentStart + durationMillis else null
                result.add(
                    item.copy(
                        id = "${item.id}_occ_$occurrenceCount",
                        startAt = currentStart,
                        endAt = currentEnd,
                        occurrenceDateMillis = currentStart,
                        isOccurrence = occurrenceCount > 0
                    )
                )
            }

            occurrenceCount++

            when (item.recurrence.uppercase()) {
                "DAILY" -> cal.add(Calendar.DAY_OF_YEAR, interval)
                "WEEKLY" -> cal.add(Calendar.WEEK_OF_YEAR, interval)
                "MONTHLY" -> cal.add(Calendar.MONTH, interval)
                "YEARLY" -> cal.add(Calendar.YEAR, interval)
                else -> cal.add(Calendar.DAY_OF_YEAR, interval)
            }

            // Safety bound against infinite loops
            if (cal.timeInMillis < currentStart) break
        }

        return result
    }

    private fun expandCustomRule(
        item: CalendarItem,
        rangeStartMillis: Long,
        rangeEndMillis: Long
    ): List<CalendarItem> {
        val rule = CustomRecurrenceRule.fromRuleString(item.recurrence, item.startAt)
        val result = mutableListOf<CalendarItem>()
        val durationMillis = if (item.endAt != null && item.endAt > item.startAt) item.endAt - item.startAt else 0L

        val maxOccurrences = rule.occurrencesCount ?: item.recurrenceOccurrences ?: 365
        val endAtLimit = rule.endAtMillis ?: item.recurrenceEndAt
        val interval = rule.interval.coerceAtLeast(1)

        var occurrenceCount = 0

        when (rule.frequency) {
            RecurrenceFrequency.DAYS -> {
                val cal = Calendar.getInstance().apply { timeInMillis = item.startAt }
                while (cal.timeInMillis <= rangeEndMillis && occurrenceCount < maxOccurrences) {
                    val currentStart = cal.timeInMillis
                    if (endAtLimit != null && currentStart > endAtLimit) break

                    if (currentStart in rangeStartMillis..rangeEndMillis) {
                        val currentEnd = if (durationMillis > 0) currentStart + durationMillis else null
                        result.add(
                            item.copy(
                                id = "${item.id}_occ_$occurrenceCount",
                                startAt = currentStart,
                                endAt = currentEnd,
                                occurrenceDateMillis = currentStart,
                                isOccurrence = occurrenceCount > 0
                            )
                        )
                    }
                    occurrenceCount++
                    cal.add(Calendar.DAY_OF_YEAR, interval)
                    if (cal.timeInMillis <= currentStart) break
                }
            }
            RecurrenceFrequency.WEEKS -> {
                val targetDays = if (rule.selectedDaysOfWeek.isNotEmpty()) rule.selectedDaysOfWeek.sorted() else listOf(Calendar.MONDAY)
                val baseCal = Calendar.getInstance().apply {
                    timeInMillis = item.startAt
                    set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
                }

                var weekCount = 0
                val maxWeeks = 104 // 2 years safety limit

                while (baseCal.timeInMillis <= rangeEndMillis && occurrenceCount < maxOccurrences && weekCount < maxWeeks) {
                    for (dayOfWeek in targetDays) {
                        val occCal = Calendar.getInstance().apply {
                            timeInMillis = baseCal.timeInMillis
                            set(Calendar.DAY_OF_WEEK, dayOfWeek)
                            val startCal = Calendar.getInstance().apply { timeInMillis = item.startAt }
                            set(Calendar.HOUR_OF_DAY, startCal.get(Calendar.HOUR_OF_DAY))
                            set(Calendar.MINUTE, startCal.get(Calendar.MINUTE))
                            set(Calendar.SECOND, startCal.get(Calendar.SECOND))
                            set(Calendar.MILLISECOND, 0)
                        }

                        if (occCal.timeInMillis < item.startAt) continue
                        if (occCal.timeInMillis > rangeEndMillis) break
                        if (endAtLimit != null && occCal.timeInMillis > endAtLimit) break
                        if (occurrenceCount >= maxOccurrences) break

                        val currentStart = occCal.timeInMillis
                        if (currentStart in rangeStartMillis..rangeEndMillis) {
                            val currentEnd = if (durationMillis > 0) currentStart + durationMillis else null
                            result.add(
                                item.copy(
                                    id = "${item.id}_occ_$occurrenceCount",
                                    startAt = currentStart,
                                    endAt = currentEnd,
                                    occurrenceDateMillis = currentStart,
                                    isOccurrence = occurrenceCount > 0
                                )
                            )
                        }
                        occurrenceCount++
                    }
                    baseCal.add(Calendar.WEEK_OF_YEAR, interval)
                    weekCount++
                }
            }
            RecurrenceFrequency.MONTHS -> {
                val cal = Calendar.getInstance().apply { timeInMillis = item.startAt }
                val startHour = cal.get(Calendar.HOUR_OF_DAY)
                val startMinute = cal.get(Calendar.MINUTE)

                var monthStep = 0
                val maxMonths = 60

                while (cal.timeInMillis <= rangeEndMillis && occurrenceCount < maxOccurrences && monthStep < maxMonths) {
                    val occCal = Calendar.getInstance().apply {
                        set(Calendar.YEAR, cal.get(Calendar.YEAR))
                        set(Calendar.MONTH, cal.get(Calendar.MONTH))
                        set(Calendar.HOUR_OF_DAY, startHour)
                        set(Calendar.MINUTE, startMinute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }

                    if (rule.monthlyMode == MonthlyRecurrenceMode.DAY_OF_MONTH) {
                        val maxDay = occCal.getActualMaximum(Calendar.DAY_OF_MONTH)
                        val targetDay = rule.dayOfMonth.coerceIn(1, maxDay)
                        occCal.set(Calendar.DAY_OF_MONTH, targetDay)
                    } else {
                        // Weekday position (FIRST, SECOND, THIRD, FOURTH, LAST)
                        occCal.set(Calendar.DAY_OF_MONTH, 1)
                        while (occCal.get(Calendar.DAY_OF_WEEK) != rule.weekdayForPos) {
                            occCal.add(Calendar.DAY_OF_MONTH, 1)
                        }
                        if (rule.weekdayPosition == WeekdayPosition.LAST) {
                            while (occCal.get(Calendar.DAY_OF_MONTH) + 7 <= occCal.getActualMaximum(Calendar.DAY_OF_MONTH)) {
                                occCal.add(Calendar.DAY_OF_MONTH, 7)
                            }
                        } else {
                            val addWeeks = rule.weekdayPosition.index - 1
                            occCal.add(Calendar.DAY_OF_MONTH, addWeeks * 7)
                        }
                    }

                    if (occCal.timeInMillis >= item.startAt) {
                        if (endAtLimit != null && occCal.timeInMillis > endAtLimit) break

                        val currentStart = occCal.timeInMillis
                        if (currentStart in rangeStartMillis..rangeEndMillis) {
                            val currentEnd = if (durationMillis > 0) currentStart + durationMillis else null
                            result.add(
                                item.copy(
                                    id = "${item.id}_occ_$occurrenceCount",
                                    startAt = currentStart,
                                    endAt = currentEnd,
                                    occurrenceDateMillis = currentStart,
                                    isOccurrence = occurrenceCount > 0
                                )
                            )
                        }
                        occurrenceCount++
                    }

                    cal.add(Calendar.MONTH, interval)
                    monthStep++
                }
            }
            RecurrenceFrequency.YEARS -> {
                val cal = Calendar.getInstance().apply { timeInMillis = item.startAt }
                val startHour = cal.get(Calendar.HOUR_OF_DAY)
                val startMinute = cal.get(Calendar.MINUTE)

                var yearStep = 0
                val maxYears = 10

                while (cal.timeInMillis <= rangeEndMillis && occurrenceCount < maxOccurrences && yearStep < maxYears) {
                    val occCal = Calendar.getInstance().apply {
                        set(Calendar.YEAR, cal.get(Calendar.YEAR))
                        set(Calendar.MONTH, rule.yearlyMonth)
                        val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
                        set(Calendar.DAY_OF_MONTH, rule.yearlyDayOfMonth.coerceIn(1, maxDay))
                        set(Calendar.HOUR_OF_DAY, startHour)
                        set(Calendar.MINUTE, startMinute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }

                    if (occCal.timeInMillis >= item.startAt) {
                        if (endAtLimit != null && occCal.timeInMillis > endAtLimit) break

                        val currentStart = occCal.timeInMillis
                        if (currentStart in rangeStartMillis..rangeEndMillis) {
                            val currentEnd = if (durationMillis > 0) currentStart + durationMillis else null
                            result.add(
                                item.copy(
                                    id = "${item.id}_occ_$occurrenceCount",
                                    startAt = currentStart,
                                    endAt = currentEnd,
                                    occurrenceDateMillis = currentStart,
                                    isOccurrence = occurrenceCount > 0
                                )
                            )
                        }
                        occurrenceCount++
                    }

                    cal.add(Calendar.YEAR, interval)
                    yearStep++
                }
            }
        }

        return result
    }
}
