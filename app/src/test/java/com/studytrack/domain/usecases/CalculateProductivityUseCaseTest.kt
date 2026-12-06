package com.studytrack.domain.usecases

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale

class CalculateProductivityUseCaseTest {

    private val calculator = CalculateProductivityUseCase()
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 1, 15)

    @Test
    fun `aggregates a simple session`() {
        val analytics = calculator(
            sessions = listOf(session(today, 10, 0, 12, 0)),
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertEquals(2 * 3_600_000L, analytics.totalTodayMillis)
        assertEquals(1, analytics.sessionsLast7Days)
        assertEquals(1, analytics.activeDaysLast7Days)
        assertEquals(2 * 3_600_000L, analytics.longestSessionMillis)
        assertEquals(10, analytics.peakHour)
        assertTrue(analytics.focusScore in 1..100)
    }

    @Test
    fun `splits a session across midnight and hour buckets`() {
        val analytics = calculator(
            sessions = listOf(session(today.minusDays(1), 23, 30, 0, 30, nextDay = today)),
            today = today,
            zone = zone,
            locale = Locale.US
        )

        val lastDay = analytics.last14Days.last()
        assertEquals(30 * 60_000L, lastDay.totalMillis)
        assertEquals(30 * 60_000L, analytics.hourlyTotals.first { it.hour == 23 }.totalMillis)
        assertEquals(30 * 60_000L, analytics.hourlyTotals.first { it.hour == 0 }.totalMillis)
        assertEquals(30 * 60_000L, analytics.totalTodayMillis)
    }

    @Test
    fun `computes week over week trend`() {
        val analytics = calculator(
            sessions = listOf(
                session(today.minusDays(10), 10, 0, 11, 0),
                session(today, 10, 0, 12, 0)
            ),
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertEquals(100, analytics.trendPercent)
    }

    @Test
    fun `computes consecutive streak`() {
        val analytics = calculator(
            sessions = listOf(
                session(today, 9, 0, 10, 0),
                session(today.minusDays(1), 9, 0, 10, 0),
                session(today.minusDays(2), 9, 0, 10, 0)
            ),
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertEquals(3, analytics.streakDays)
    }

    @Test
    fun `more hours per day increase the focus score`() {
        val shortSessions = (0..6).map { offset ->
            session(today.minusDays(offset.toLong()), 9, 0, 9, 15)
        }
        val longSessions = (0..6).map { offset ->
            session(today.minusDays(offset.toLong()), 9, 0, 10, 0)
        }

        val short = calculator(
            sessions = shortSessions,
            dailyGoalMinutes = 120,
            today = today,
            zone = zone,
            locale = Locale.US
        )
        val long = calculator(
            sessions = longSessions,
            dailyGoalMinutes = 120,
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertTrue(long.focusScore > short.focusScore)
        assertTrue(long.goalCompletionPercent > short.goalCompletionPercent)
    }

    @Test
    fun `counts partial goal progress and goal streak`() {
        val analytics = calculator(
            sessions = listOf(
                session(today, 9, 0, 10, 0),
                session(today.minusDays(1), 9, 0, 10, 0),
                session(today.minusDays(2), 9, 0, 9, 30)
            ),
            dailyGoalMinutes = 60,
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertEquals(7, analytics.dailyGoalProgress.size)
        assertEquals(2, analytics.goalMetDaysLast7Days)
        assertEquals(2, analytics.goalStreakDays)
        assertEquals(36, analytics.goalCompletionPercent)
    }

    @Test
    fun `custom daily goal changes the score`() {
        val sessions = (0..6).map { offset ->
            session(today.minusDays(offset.toLong()), 9, 0, 10, 0)
        }
        val oneHourGoal = calculator(
            sessions = sessions,
            dailyGoalMinutes = 60,
            today = today,
            zone = zone,
            locale = Locale.US
        )
        val twoHourGoal = calculator(
            sessions = sessions,
            dailyGoalMinutes = 120,
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertEquals(100, oneHourGoal.focusScore)
        assertTrue(twoHourGoal.focusScore < oneHourGoal.focusScore)
    }

    @Test
    fun `reaches full focus score with seven consistent two hour days`() {
        val sessions = (0..6).map { offset ->
            session(today.minusDays(offset.toLong()), 9, 0, 11, 0)
        }
        val analytics = calculator(
            sessions = sessions,
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertEquals(100, analytics.focusScore)
        assertEquals(7, analytics.activeDaysLast7Days)
        assertEquals(100, analytics.consistencyPercent)
    }

    @Test
    fun `rest day preserves goal streak and is excluded from focus score denominator`() {
        // today = 2026-01-15 (Thursday). Let's mark Wednesday (2026-01-14) as rest day.
        val analytics = calculator(
            sessions = listOf(
                session(today, 9, 0, 11, 0),
                // skipped 2026-01-14 (Wednesday, rest day)
                session(today.minusDays(2), 9, 0, 11, 0)
            ),
            dailyGoalMinutes = 120,
            restDays = setOf(DayOfWeek.WEDNESDAY),
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertEquals(2, analytics.goalStreakDays)
        assertEquals(2, analytics.bestGoalStreakDays)
        // 2 full days out of 6 non-rest days in last 7 days = 33%
        assertEquals(33, analytics.goalCompletionPercent)
    }

    @Test
    fun `computes best goal streak across historical gaps`() {
        val analytics = calculator(
            sessions = listOf(
                session(today, 9, 0, 10, 0),
                // gap on today.minusDays(1)
                session(today.minusDays(10), 9, 0, 10, 0),
                session(today.minusDays(11), 9, 0, 10, 0),
                session(today.minusDays(12), 9, 0, 10, 0)
            ),
            dailyGoalMinutes = 60,
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertEquals(1, analytics.goalStreakDays)
        assertEquals(3, analytics.bestGoalStreakDays)
    }

    @Test
    fun `computes duration buckets and deep work percent`() {
        val analytics = calculator(
            sessions = listOf(
                session(today, 8, 0, 8, 10),   // 10m -> <15m
                session(today, 9, 0, 9, 20),   // 20m -> 15-30m
                session(today, 10, 0, 10, 45), // 45m -> 30-60m (deep work)
                session(today, 14, 0, 15, 30)  // 90m -> >60m (deep work)
            ),
            today = today,
            zone = zone,
            locale = Locale.US
        )

        assertEquals(4, analytics.durationBuckets.size)
        assertEquals(1, analytics.durationBuckets[0].sessionCount)
        assertEquals(1, analytics.durationBuckets[1].sessionCount)
        assertEquals(1, analytics.durationBuckets[2].sessionCount)
        assertEquals(1, analytics.durationBuckets[3].sessionCount)
        // Deep work = 135m / 165m = 82%
        assertEquals(82, analytics.deepWorkPercent)
    }

    @Test
    fun `populates dailyDetailsByDate with project breakdown across midnight`() {
        val yesterday = today.minusDays(1)
        val start = yesterday.atTime(LocalTime.of(23, 30)).toInstant(zone).toEpochMilli()
        val end = today.atTime(LocalTime.of(0, 30)).toInstant(zone).toEpochMilli()
        val analytics = calculator(
            sessions = listOf(StudySession(startTime = start, endTime = end, projectId = 7L)),
            today = today,
            zone = zone,
            locale = Locale.US
        )

        val todayDetail = analytics.dailyDetailsByDate[today]!!
        assertEquals(30 * 60_000L, todayDetail.totalMillis)
        assertEquals(1, todayDetail.sessionCount)
        assertEquals(1, todayDetail.projectTotals.size)
        assertEquals(7L, todayDetail.projectTotals.first().projectId)
    }

    private fun session(
        date: LocalDate,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        nextDay: LocalDate = date
    ): StudySession {
        val start = date.atTime(LocalTime.of(startHour, startMinute))
            .toInstant(zone)
            .toEpochMilli()
        val end = nextDay.atTime(LocalTime.of(endHour, endMinute))
            .toInstant(zone)
            .toEpochMilli()
        return StudySession(startTime = start, endTime = end)
    }
}
