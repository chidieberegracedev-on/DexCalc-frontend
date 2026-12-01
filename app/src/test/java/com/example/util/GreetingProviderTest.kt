package com.example.util

import com.example.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class GreetingProviderTest {

    @Test
    fun testMorningGreetingAndSubtitles() {
        // 5:00 AM - 11:59 AM
        val morningTimes = listOf(LocalTime.of(5, 0), LocalTime.of(8, 30), LocalTime.of(11, 59))
        for (time in morningTimes) {
            assertEquals(GreetingProvider.TimePeriod.MORNING, GreetingProvider.getTimePeriod(time))
            assertEquals(R.string.greeting_morning, GreetingProvider.getGreetingRes(time))
            val subtitles = GreetingProvider.getSubtitleResOptions(time)
            assertEquals(2, subtitles.size)
            assertEquals(R.string.subtitle_morning_1, subtitles[0])
            assertEquals(R.string.subtitle_morning_2, subtitles[1])
            assertEquals(R.string.subtitle_morning_1, GreetingProvider.getSubtitleRes(time, optionIndex = 0))
            assertEquals(R.string.subtitle_morning_2, GreetingProvider.getSubtitleRes(time, optionIndex = 1))
            assertTrue(subtitles.contains(GreetingProvider.getSubtitleRes(time)))
        }
    }

    @Test
    fun testAfternoonGreetingAndSubtitles() {
        // 12:00 PM - 4:59 PM
        val afternoonTimes = listOf(LocalTime.of(12, 0), LocalTime.of(14, 15), LocalTime.of(16, 59))
        for (time in afternoonTimes) {
            assertEquals(GreetingProvider.TimePeriod.AFTERNOON, GreetingProvider.getTimePeriod(time))
            assertEquals(R.string.greeting_afternoon, GreetingProvider.getGreetingRes(time))
            val subtitles = GreetingProvider.getSubtitleResOptions(time)
            assertEquals(2, subtitles.size)
            assertEquals(R.string.subtitle_afternoon_1, subtitles[0])
            assertEquals(R.string.subtitle_afternoon_2, subtitles[1])
            assertEquals(R.string.subtitle_afternoon_1, GreetingProvider.getSubtitleRes(time, optionIndex = 0))
            assertEquals(R.string.subtitle_afternoon_2, GreetingProvider.getSubtitleRes(time, optionIndex = 1))
            assertTrue(subtitles.contains(GreetingProvider.getSubtitleRes(time)))
        }
    }

    @Test
    fun testEveningGreetingAndSubtitles() {
        // 5:00 PM - 8:59 PM
        val eveningTimes = listOf(LocalTime.of(17, 0), LocalTime.of(19, 45), LocalTime.of(20, 59))
        for (time in eveningTimes) {
            assertEquals(GreetingProvider.TimePeriod.EVENING, GreetingProvider.getTimePeriod(time))
            assertEquals(R.string.greeting_evening, GreetingProvider.getGreetingRes(time))
            val subtitles = GreetingProvider.getSubtitleResOptions(time)
            assertEquals(2, subtitles.size)
            assertEquals(R.string.subtitle_evening_1, subtitles[0])
            assertEquals(R.string.subtitle_evening_2, subtitles[1])
            assertEquals(R.string.subtitle_evening_1, GreetingProvider.getSubtitleRes(time, optionIndex = 0))
            assertEquals(R.string.subtitle_evening_2, GreetingProvider.getSubtitleRes(time, optionIndex = 1))
            assertTrue(subtitles.contains(GreetingProvider.getSubtitleRes(time)))
        }
    }

    @Test
    fun testNightGreetingAndSubtitles() {
        // 9:00 PM - 4:59 AM
        val nightTimes = listOf(
            LocalTime.of(21, 0),
            LocalTime.of(23, 59),
            LocalTime.of(0, 0),
            LocalTime.of(3, 30),
            LocalTime.of(4, 59)
        )
        for (time in nightTimes) {
            assertEquals(GreetingProvider.TimePeriod.NIGHT, GreetingProvider.getTimePeriod(time))
            assertEquals(R.string.greeting_night, GreetingProvider.getGreetingRes(time))
            val subtitles = GreetingProvider.getSubtitleResOptions(time)
            assertEquals(2, subtitles.size)
            assertEquals(R.string.subtitle_night_1, subtitles[0])
            assertEquals(R.string.subtitle_night_2, subtitles[1])
            assertEquals(R.string.subtitle_night_1, GreetingProvider.getSubtitleRes(time, optionIndex = 0))
            assertEquals(R.string.subtitle_night_2, GreetingProvider.getSubtitleRes(time, optionIndex = 1))
            assertTrue(subtitles.contains(GreetingProvider.getSubtitleRes(time)))
        }
    }
}
