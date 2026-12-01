package com.example.util

import androidx.annotation.StringRes
import com.example.R
import java.time.LocalTime

/**
 * Utility provider for computing dynamic time-based greetings and contextual subtitles using Android String resources.
 */
object GreetingProvider {

    enum class TimePeriod {
        MORNING,
        AFTERNOON,
        EVENING,
        NIGHT
    }

    /**
     * Identifies the current time period:
     * - 5:00 AM – 11:59 AM: MORNING
     * - 12:00 PM – 4:59 PM: AFTERNOON
     * - 5:00 PM – 8:59 PM: EVENING
     * - 9:00 PM – 4:59 AM: NIGHT
     */
    fun getTimePeriod(time: LocalTime = LocalTime.now()): TimePeriod {
        val hour = time.hour
        return when (hour) {
            in 5..11 -> TimePeriod.MORNING
            in 12..16 -> TimePeriod.AFTERNOON
            in 17..20 -> TimePeriod.EVENING
            else -> TimePeriod.NIGHT
        }
    }

    /**
     * Greeting String resource by time period.
     */
    @StringRes
    fun getGreetingRes(time: LocalTime = LocalTime.now()): Int {
        return when (getTimePeriod(time)) {
            TimePeriod.MORNING -> R.string.greeting_morning
            TimePeriod.AFTERNOON -> R.string.greeting_afternoon
            TimePeriod.EVENING -> R.string.greeting_evening
            TimePeriod.NIGHT -> R.string.greeting_night
        }
    }

    /**
     * Returns the list of curated subtitle String resource options for the specified time period.
     */
    @StringRes
    fun getSubtitleResOptions(time: LocalTime = LocalTime.now()): List<Int> {
        return when (getTimePeriod(time)) {
            TimePeriod.MORNING -> listOf(
                R.string.subtitle_morning_1,
                R.string.subtitle_morning_2
            )
            TimePeriod.AFTERNOON -> listOf(
                R.string.subtitle_afternoon_1,
                R.string.subtitle_afternoon_2
            )
            TimePeriod.EVENING -> listOf(
                R.string.subtitle_evening_1,
                R.string.subtitle_evening_2
            )
            TimePeriod.NIGHT -> listOf(
                R.string.subtitle_night_1,
                R.string.subtitle_night_2
            )
        }
    }

    /**
     * Returns a subtitle String resource for the given time.
     */
    @StringRes
    fun getSubtitleRes(time: LocalTime = LocalTime.now(), optionIndex: Int? = null): Int {
        val options = getSubtitleResOptions(time)
        return if (optionIndex != null) {
            options[Math.floorMod(optionIndex, options.size)]
        } else {
            options.random()
        }
    }
}
