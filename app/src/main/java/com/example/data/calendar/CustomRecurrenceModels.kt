package com.example.data.calendar

import java.text.SimpleDateFormat
import java.util.*

enum class RecurrenceFrequency(val displayName: String) {
    DAYS("Day(s)"),
    WEEKS("Week(s)"),
    MONTHS("Month(s)"),
    YEARS("Year(s)")
}

enum class MonthlyRecurrenceMode {
    DAY_OF_MONTH,
    WEEKDAY_POSITION
}

enum class WeekdayPosition(val displayName: String, val index: Int) {
    FIRST("First", 1),
    SECOND("Second", 2),
    THIRD("Third", 3),
    FOURTH("Fourth", 4),
    LAST("Last", 5)
}

enum class RecurrenceEndMode(val displayName: String) {
    NEVER("Never"),
    ON_DATE("On date"),
    AFTER_COUNT("After occurrences")
}

data class CustomRecurrenceRule(
    val frequency: RecurrenceFrequency = RecurrenceFrequency.WEEKS,
    val interval: Int = 1,
    val selectedDaysOfWeek: Set<Int> = setOf(Calendar.MONDAY), // Calendar.SUNDAY(1)..Calendar.SATURDAY(7)
    val monthlyMode: MonthlyRecurrenceMode = MonthlyRecurrenceMode.DAY_OF_MONTH,
    val dayOfMonth: Int = 1, // 1..31
    val weekdayPosition: WeekdayPosition = WeekdayPosition.FIRST,
    val weekdayForPos: Int = Calendar.MONDAY,
    val yearlyMonth: Int = Calendar.JANUARY,
    val yearlyDayOfMonth: Int = 1,
    val endMode: RecurrenceEndMode = RecurrenceEndMode.NEVER,
    val endAtMillis: Long? = null,
    val occurrencesCount: Int? = null
) {
    fun toRuleString(): String {
        val sb = StringBuilder("CUSTOM:")
        when (frequency) {
            RecurrenceFrequency.DAYS -> sb.append("DAILY:interval=$interval")
            RecurrenceFrequency.WEEKS -> {
                val daysStr = selectedDaysOfWeek.sorted().joinToString(",")
                sb.append("WEEKLY:interval=$interval:days=$daysStr")
            }
            RecurrenceFrequency.MONTHS -> {
                if (monthlyMode == MonthlyRecurrenceMode.DAY_OF_MONTH) {
                    sb.append("MONTHLY:interval=$interval:mode=DAY:day=$dayOfMonth")
                } else {
                    sb.append("MONTHLY:interval=$interval:mode=POS:pos=${weekdayPosition.name}:dayOfWeek=$weekdayForPos")
                }
            }
            RecurrenceFrequency.YEARS -> {
                sb.append("YEARLY:interval=$interval:month=$yearlyMonth:day=$yearlyDayOfMonth")
            }
        }

        when (endMode) {
            RecurrenceEndMode.NEVER -> sb.append(":end=NEVER")
            RecurrenceEndMode.ON_DATE -> sb.append(":end=DATE:${endAtMillis ?: 0L}")
            RecurrenceEndMode.AFTER_COUNT -> sb.append(":end=COUNT:${occurrencesCount ?: 1}")
        }
        return sb.toString()
    }

    companion object {
        fun defaultForDate(startAtMillis: Long): CustomRecurrenceRule {
            val cal = Calendar.getInstance().apply { timeInMillis = startAtMillis }
            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
            val month = cal.get(Calendar.MONTH)
            val weekOfMonth = cal.get(Calendar.DAY_OF_WEEK_IN_MONTH)
            val pos = when (weekOfMonth) {
                1 -> WeekdayPosition.FIRST
                2 -> WeekdayPosition.SECOND
                3 -> WeekdayPosition.THIRD
                4 -> WeekdayPosition.FOURTH
                else -> WeekdayPosition.LAST
            }

            return CustomRecurrenceRule(
                frequency = RecurrenceFrequency.WEEKS,
                interval = 1,
                selectedDaysOfWeek = setOf(dayOfWeek),
                monthlyMode = MonthlyRecurrenceMode.DAY_OF_MONTH,
                dayOfMonth = dayOfMonth,
                weekdayPosition = pos,
                weekdayForPos = dayOfWeek,
                yearlyMonth = month,
                yearlyDayOfMonth = dayOfMonth,
                endMode = RecurrenceEndMode.NEVER
            )
        }

        fun fromRuleString(ruleStr: String, fallbackStartAt: Long = System.currentTimeMillis()): CustomRecurrenceRule {
            if (!ruleStr.startsWith("CUSTOM:")) {
                val default = defaultForDate(fallbackStartAt)
                return when (ruleStr.uppercase()) {
                    "DAILY" -> default.copy(frequency = RecurrenceFrequency.DAYS, interval = 1)
                    "WEEKLY" -> default.copy(frequency = RecurrenceFrequency.WEEKS, interval = 1)
                    "MONTHLY" -> default.copy(frequency = RecurrenceFrequency.MONTHS, interval = 1)
                    "YEARLY" -> default.copy(frequency = RecurrenceFrequency.YEARS, interval = 1)
                    else -> default
                }
            }

            return try {
                val parts = ruleStr.removePrefix("CUSTOM:").split(":")
                var freq = RecurrenceFrequency.WEEKS
                var interval = 1
                var days = setOf(Calendar.MONDAY)
                var monthlyMode = MonthlyRecurrenceMode.DAY_OF_MONTH
                var dayOfMonth = 1
                var pos = WeekdayPosition.FIRST
                var dayOfWeekPos = Calendar.MONDAY
                var yearlyMonth = Calendar.JANUARY
                var yearlyDay = 1
                var endMode = RecurrenceEndMode.NEVER
                var endAt: Long? = null
                var count: Int? = null

                when (parts[0]) {
                    "DAILY" -> freq = RecurrenceFrequency.DAYS
                    "WEEKLY" -> freq = RecurrenceFrequency.WEEKS
                    "MONTHLY" -> freq = RecurrenceFrequency.MONTHS
                    "YEARLY" -> freq = RecurrenceFrequency.YEARS
                }

                for (i in 1 until parts.size) {
                    val p = parts[i]
                    when {
                        p.startsWith("interval=") -> interval = p.removePrefix("interval=").toIntOrNull() ?: 1
                        p.startsWith("days=") -> {
                            val dList = p.removePrefix("days=").split(",").mapNotNull { it.toIntOrNull() }
                            if (dList.isNotEmpty()) days = dList.toSet()
                        }
                        p.startsWith("mode=DAY") -> monthlyMode = MonthlyRecurrenceMode.DAY_OF_MONTH
                        p.startsWith("mode=POS") -> monthlyMode = MonthlyRecurrenceMode.WEEKDAY_POSITION
                        p.startsWith("day=") -> {
                            val d = p.removePrefix("day=").toIntOrNull() ?: 1
                            if (freq == RecurrenceFrequency.MONTHS) dayOfMonth = d else yearlyDay = d
                        }
                        p.startsWith("pos=") -> {
                            val posName = p.removePrefix("pos=")
                            pos = try { WeekdayPosition.valueOf(posName) } catch (e: Exception) { WeekdayPosition.FIRST }
                        }
                        p.startsWith("dayOfWeek=") -> dayOfWeekPos = p.removePrefix("dayOfWeek=").toIntOrNull() ?: Calendar.MONDAY
                        p.startsWith("month=") -> yearlyMonth = p.removePrefix("month=").toIntOrNull() ?: Calendar.JANUARY
                        p.startsWith("end=NEVER") -> endMode = RecurrenceEndMode.NEVER
                        p.startsWith("end=DATE:") -> {
                            endMode = RecurrenceEndMode.ON_DATE
                            endAt = p.removePrefix("end=DATE:").toLongOrNull()
                        }
                        p.startsWith("end=COUNT:") -> {
                            endMode = RecurrenceEndMode.AFTER_COUNT
                            count = p.removePrefix("end=COUNT:").toIntOrNull()
                        }
                    }
                }

                CustomRecurrenceRule(
                    frequency = freq,
                    interval = interval,
                    selectedDaysOfWeek = days,
                    monthlyMode = monthlyMode,
                    dayOfMonth = dayOfMonth,
                    weekdayPosition = pos,
                    weekdayForPos = dayOfWeekPos,
                    yearlyMonth = yearlyMonth,
                    yearlyDayOfMonth = yearlyDay,
                    endMode = endMode,
                    endAtMillis = endAt,
                    occurrencesCount = count
                )
            } catch (e: Exception) {
                defaultForDate(fallbackStartAt)
            }
        }
    }
}

fun formatRecurrenceSummary(
    recurrence: String,
    interval: Int = 1,
    endAtMillis: Long? = null,
    occurrencesCount: Int? = null,
    startAtMillis: Long = System.currentTimeMillis()
): String {
    if (recurrence == "NONE" || recurrence.isBlank()) return "Does not repeat"

    if (recurrence.startsWith("CUSTOM:")) {
        val rule = CustomRecurrenceRule.fromRuleString(recurrence, startAtMillis)
        val sb = StringBuilder()
        when (rule.frequency) {
            RecurrenceFrequency.DAYS -> {
                if (rule.interval == 1) sb.append("Every day")
                else sb.append("Every ${rule.interval} days")
            }
            RecurrenceFrequency.WEEKS -> {
                val dayNames = listOf(
                    Calendar.SUNDAY to "Sun",
                    Calendar.MONDAY to "Mon",
                    Calendar.TUESDAY to "Tue",
                    Calendar.WEDNESDAY to "Wed",
                    Calendar.THURSDAY to "Thu",
                    Calendar.FRIDAY to "Fri",
                    Calendar.SATURDAY to "Sat"
                )
                val selectedNames = dayNames.filter { rule.selectedDaysOfWeek.contains(it.first) }.map { it.second }
                val daysText = when (selectedNames.size) {
                    0 -> "week"
                    1 -> selectedNames[0]
                    7 -> "day"
                    else -> selectedNames.joinToString(", ")
                }

                if (rule.interval == 1) {
                    if (selectedNames.size == 1) {
                        sb.append("Every ${selectedNames[0]}")
                    } else if (selectedNames.size == 7) {
                        sb.append("Every day")
                    } else {
                        sb.append("Every week on $daysText")
                    }
                } else {
                    sb.append("Every ${rule.interval} weeks on $daysText")
                }
            }
            RecurrenceFrequency.MONTHS -> {
                if (rule.monthlyMode == MonthlyRecurrenceMode.DAY_OF_MONTH) {
                    val suffix = getDaySuffix(rule.dayOfMonth)
                    if (rule.interval == 1) sb.append("Every month on the ${rule.dayOfMonth}$suffix")
                    else sb.append("Every ${rule.interval} months on the ${rule.dayOfMonth}$suffix")
                } else {
                    val dayName = getDayName(rule.weekdayForPos)
                    if (rule.interval == 1) sb.append("Every month on the ${rule.weekdayPosition.displayName.lowercase()} $dayName")
                    else sb.append("Every ${rule.interval} months on the ${rule.weekdayPosition.displayName.lowercase()} $dayName")
                }
            }
            RecurrenceFrequency.YEARS -> {
                val monthName = getMonthName(rule.yearlyMonth)
                val suffix = getDaySuffix(rule.yearlyDayOfMonth)
                if (rule.interval == 1) sb.append("Every year on $monthName ${rule.yearlyDayOfMonth}$suffix")
                else sb.append("Every ${rule.interval} years on $monthName ${rule.yearlyDayOfMonth}$suffix")
            }
        }

        when (rule.endMode) {
            RecurrenceEndMode.NEVER -> {}
            RecurrenceEndMode.ON_DATE -> {
                rule.endAtMillis?.let {
                    val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                    sb.append(" until ${sdf.format(Date(it))}")
                }
            }
            RecurrenceEndMode.AFTER_COUNT -> {
                rule.occurrencesCount?.let {
                    sb.append(" for $it time${if (it > 1) "s" else ""}")
                }
            }
        }
        return sb.toString()
    }

    return when (recurrence.uppercase()) {
        "DAILY" -> if (interval > 1) "Every $interval days" else "Every day"
        "WEEKLY" -> if (interval > 1) "Every $interval weeks" else "Every week"
        "MONTHLY" -> if (interval > 1) "Every $interval months" else "Every month"
        "YEARLY" -> if (interval > 1) "Every $interval years" else "Every year"
        else -> recurrence
    }
}

private fun getDaySuffix(day: Int): String {
    return if (day in 11..13) {
        "th"
    } else {
        when (day % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
    }
}

private fun getDayName(calendarDayOfWeek: Int): String {
    return when (calendarDayOfWeek) {
        Calendar.SUNDAY -> "Sunday"
        Calendar.MONDAY -> "Monday"
        Calendar.TUESDAY -> "Tuesday"
        Calendar.WEDNESDAY -> "Wednesday"
        Calendar.THURSDAY -> "Thursday"
        Calendar.FRIDAY -> "Friday"
        Calendar.SATURDAY -> "Saturday"
        else -> "day"
    }
}

private fun getMonthName(calendarMonth: Int): String {
    val cal = Calendar.getInstance().apply { set(Calendar.MONTH, calendarMonth) }
    val sdf = SimpleDateFormat("MMMM", Locale.getDefault())
    return sdf.format(cal.time)
}
