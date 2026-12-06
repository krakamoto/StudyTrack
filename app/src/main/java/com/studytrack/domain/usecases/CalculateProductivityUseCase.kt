package com.studytrack.domain.usecases

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Pure, testable aggregation for the Statistics screen.
 *
 * Durations are split at hour and day boundaries so a session that crosses
 * midnight or 14:00-16:00 contributes correctly to every affected bucket.
 */
class CalculateProductivityUseCase @Inject constructor() {

    operator fun invoke(
        sessions: List<StudySession>,
        dailyGoalMinutes: Int = DEFAULT_DAILY_GOAL_MINUTES,
        restDays: Set<DayOfWeek> = emptySet(),
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault()
    ): ProductivityAnalytics {
        val completed = sessions.filter { it.endTime > it.startTime }
        val byDate = mutableMapOf<LocalDate, Long>()
        val byDateProject = mutableMapOf<LocalDate, MutableMap<Long?, Long>>()
        val sessionCountByDate = mutableMapOf<LocalDate, Int>()
        val allTimeProjectTotals = mutableMapOf<Long, Long>()
        val last30Start = today.minusDays(29)
        val hourly = LongArray(24)
        val weekday = LongArray(7)

        completed.forEach { session ->
            val touchedDays = HashSet<LocalDate>(2)
            val totalDuration = session.endTime - session.startTime
            session.projectId?.let { pid ->
                allTimeProjectTotals[pid] = (allTimeProjectTotals[pid] ?: 0L) + totalDuration
            }

            var cursor = session.startTime
            while (cursor < session.endTime) {
                val dateTime = Instant.ofEpochMilli(cursor).atZone(zone)
                val day = dateTime.toLocalDate()
                val nextHour = dateTime.truncatedTo(ChronoUnit.HOURS)
                    .plusHours(1)
                    .toInstant()
                    .toEpochMilli()
                val nextDay = day.plusDays(1)
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli()
                val sliceEnd = minOf(session.endTime, nextHour, nextDay)
                val sliceMillis = sliceEnd - cursor
                if (sliceMillis <= 0L) break

                byDate[day] = (byDate[day] ?: 0L) + sliceMillis
                val dayProjects = byDateProject.getOrPut(day) { mutableMapOf() }
                dayProjects[session.projectId] = (dayProjects[session.projectId] ?: 0L) + sliceMillis
                touchedDays.add(day)

                if (!day.isBefore(last30Start) && !day.isAfter(today)) {
                    hourly[dateTime.hour] += sliceMillis
                    weekday[day.dayOfWeek.value - 1] += sliceMillis
                }
                cursor = sliceEnd
            }
            touchedDays.forEach { d ->
                sessionCountByDate[d] = (sessionCountByDate[d] ?: 0) + 1
            }
        }

        val dayFormatter = DateTimeFormatter.ofPattern("EEE", locale)
        val monthFormatter = DateTimeFormatter.ofPattern("MMM", locale)
        val weekFields = WeekFields.ISO

        val last7Days = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val safeGoalMinutes = dailyGoalMinutes.coerceAtLeast(15)
        val goalMillis = safeGoalMinutes * 60_000L
        val daily = last7Days.map { day ->
            ChartPoint(
                label = day.format(dayFormatter),
                totalMillis = byDate[day] ?: 0L
            )
        }
        val dailyGoalProgress = last7Days.map { day ->
            val millis = byDate[day] ?: 0L
            DailyGoalPoint(
                label = day.format(dayFormatter),
                date = day,
                totalMillis = millis,
                goalMillis = goalMillis,
                achieved = millis >= goalMillis
            )
        }

        val currentWeekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weeks = (7 downTo 0).map { currentWeekStart.minusWeeks(it.toLong()) }
        val weekly = weeks.map { weekStart ->
            ChartPoint(
                label = "W${weekStart.get(weekFields.weekOfWeekBasedYear())}",
                totalMillis = millisBetween(weekStart, weekStart.plusDays(6), byDate)
            )
        }

        val currentMonth = YearMonth.from(today)
        val months = (11 downTo 0).map { currentMonth.minusMonths(it.toLong()) }
        val monthly = months.map { month ->
            ChartPoint(
                label = month.atDay(1).format(monthFormatter),
                totalMillis = millisBetween(month.atDay(1), month.atEndOfMonth(), byDate)
            )
        }

        val last14Days = (13 downTo 0).map { offset ->
            val day = today.minusDays(offset.toLong())
            val movingAverageStart = day.minusDays(6)
            val movingAverage = (0..6).sumOf { back ->
                byDate[movingAverageStart.plusDays(back.toLong())] ?: 0L
            } / 7L
            TrendPoint(
                label = day.format(dayFormatter),
                date = day,
                totalMillis = byDate[day] ?: 0L,
                movingAverageMillis = movingAverage
            )
        }

        val totalLast7 = last7Days.sumOf { byDate[it] ?: 0L }
        val previous7Start = today.minusDays(13)
        val previous7End = today.minusDays(7)
        val previous7Millis = millisBetween(previous7Start, previous7End, byDate)
        val trendPercent = if (previous7Millis > 0L) {
            ((totalLast7 - previous7Millis).toDouble() / previous7Millis * 100.0).roundToInt()
        } else {
            null
        }

        val sessionsLast7 = completed.filter { session ->
            val date = Instant.ofEpochMilli(session.startTime).atZone(zone).toLocalDate()
            !date.isBefore(today.minusDays(6)) && !date.isAfter(today)
        }
        val activeDays = last7Days.count { (byDate[it] ?: 0L) > 0L }
        val avgSessionMillis = if (sessionsLast7.isEmpty()) 0L else {
            sessionsLast7.sumOf { it.endTime - it.startTime } / sessionsLast7.size
        }
        val streak = computeStreak(byDate.keys, today, restDays)
        val goalStreak = computeGoalStreak(byDate, goalMillis, today, restDays)
        val bestGoalStreak = computeBestGoalStreak(byDate, goalMillis, today, restDays)
        val goalMetDays = dailyGoalProgress.count { it.achieved }

        // Exclude unstudied rest days from the 7-day denominator so planned rest
        // doesn't penalize the Focus Score; studying on a rest day counts as bonus.
        val scoredGoalDays = dailyGoalProgress.filter { point ->
            point.date.dayOfWeek !in restDays || point.totalMillis > 0L
        }
        val goalCompletion = if (scoredGoalDays.isEmpty()) {
            0.0
        } else {
            scoredGoalDays.sumOf { point ->
                (point.totalMillis.toDouble() / goalMillis).coerceIn(0.0, 1.0)
            } / scoredGoalDays.size.toDouble()
        }

        // 50% weighted daily-goal completion (partial hours count), 30%
        // session quality vs. 45 minutes, 20% consecutive goal-hit streak.
        val consistencyScore = goalCompletion.toFloat() * 50f
        val sessionScore = (avgSessionMillis / (45 * 60_000f)).coerceIn(0f, 1f) * 30f
        val goalStreakScore = (goalStreak / 7f).coerceIn(0f, 1f) * 20f
        val focusScore = (consistencyScore + sessionScore + goalStreakScore)
            .roundToInt()
            .coerceIn(0, 100)

        val hourlyTotals = hourly.mapIndexed { hour, millis ->
            HourlyPoint(hour = hour, totalMillis = millis)
        }
        val peakHourPoint = hourlyTotals.maxByOrNull { it.totalMillis }
            ?.takeIf { it.totalMillis > 0L }

        val weekdayTotals = (1..7).map { dayNumber ->
            val day = DayOfWeek.of(dayNumber)
            WeekdayPoint(
                day = day,
                label = day.getDisplayName(TextStyle.SHORT, locale),
                totalMillis = weekday[dayNumber - 1]
            )
        }
        val peakWeekdayPoint = weekdayTotals.maxByOrNull { it.totalMillis }
            ?.takeIf { it.totalMillis > 0L }

        val sessionsLast30 = completed.filter { session ->
            val date = Instant.ofEpochMilli(session.startTime).atZone(zone).toLocalDate()
            !date.isBefore(last30Start) && !date.isAfter(today)
        }

        val projectTotals = sessionsLast30
            .groupBy { it.projectId }
            .map { (projectId, projectSessions) ->
                ProjectDuration(
                    projectId = projectId,
                    totalMillis = projectSessions.sumOf { it.endTime - it.startTime }
                )
            }
            .sortedByDescending { it.totalMillis }

        val durationBuckets = computeDurationBuckets(sessionsLast30)
        val totalLast30SessionMillis = sessionsLast30.sumOf { it.endTime - it.startTime }
        val deepWorkMillis = sessionsLast30
            .filter { (it.endTime - it.startTime) >= DEEP_WORK_THRESHOLD_MILLIS }
            .sumOf { it.endTime - it.startTime }
        val deepWorkPercent = if (totalLast30SessionMillis > 0L) {
            ((deepWorkMillis.toDouble() / totalLast30SessionMillis) * 100.0).roundToInt().coerceIn(0, 100)
        } else {
            0
        }

        val weekdayVsWeekend = computeWeekdayVsWeekend(last30Start, today, byDate)
        val bestDayEntry = byDate.maxByOrNull { it.value }
        val monthStart = currentMonth.atDay(1)
        val totalThisMonthMillis = millisBetween(monthStart, today, byDate)
        val activeMonthSpanDays = countNonRestOrStudiedDays(monthStart, today, byDate, restDays)
            .coerceAtLeast(1)
        val avgDailyThisMonthMillis = totalThisMonthMillis / activeMonthSpanDays

        val dailyDetailsByDate = byDate.keys.associateWith { date ->
            val projList = byDateProject[date]
                ?.map { (projectId, millis) -> ProjectDuration(projectId, millis) }
                ?.sortedByDescending { it.totalMillis }
                ?: emptyList()
            CalendarDayData(
                date = date,
                totalMillis = byDate[date] ?: 0L,
                goalMillis = goalMillis,
                sessionCount = sessionCountByDate[date] ?: 0,
                isRestDay = date.dayOfWeek in restDays,
                projectTotals = projList
            )
        }

        return ProductivityAnalytics(
            dailyTotals = daily,
            weeklyTotals = weekly,
            monthlyTotals = monthly,
            last14Days = last14Days,
            hourlyTotals = hourlyTotals,
            weekdayTotals = weekdayTotals,
            dailyGoalProgress = dailyGoalProgress,
            projectTotals = projectTotals,
            dailyDetailsByDate = dailyDetailsByDate,
            restDays = restDays,
            durationBuckets = durationBuckets,
            deepWorkPercent = deepWorkPercent,
            weekdayVsWeekend = weekdayVsWeekend,
            totalTodayMillis = byDate[today] ?: 0L,
            totalThisWeekMillis = millisBetween(currentWeekStart, today, byDate),
            totalThisMonthMillis = totalThisMonthMillis,
            totalAllTimeMillis = byDate.values.sum(),
            avgDailyThisMonthMillis = avgDailyThisMonthMillis,
            sessionsLast7Days = sessionsLast7.size,
            avgSessionMillis = avgSessionMillis,
            activeDaysLast7Days = activeDays,
            consistencyPercent = (activeDays / 7f * 100f).roundToInt(),
            dailyGoalMinutes = safeGoalMinutes,
            goalCompletionPercent = (goalCompletion * 100.0).roundToInt().coerceIn(0, 100),
            goalMetDaysLast7Days = goalMetDays,
            goalStreakDays = goalStreak,
            bestGoalStreakDays = bestGoalStreak,
            trendPercent = trendPercent,
            peakHour = peakHourPoint?.hour,
            peakHourMillis = peakHourPoint?.totalMillis ?: 0L,
            peakWeekday = peakWeekdayPoint?.day,
            peakWeekdayMillis = peakWeekdayPoint?.totalMillis ?: 0L,
            focusScore = focusScore,
            bestDayMillis = bestDayEntry?.value ?: 0L,
            bestDayDate = bestDayEntry?.key,
            longestSessionMillis = completed.maxOfOrNull { it.endTime - it.startTime } ?: 0L,
            streakDays = streak,
            topProjectId = projectTotals.firstOrNull()?.projectId,
            allTimeProjectTotals = allTimeProjectTotals,
            hasData = completed.isNotEmpty()
        )
    }

    private fun millisBetween(
        start: LocalDate,
        end: LocalDate,
        byDate: Map<LocalDate, Long>
    ): Long {
        if (end.isBefore(start)) return 0L
        var cursor = start
        var total = 0L
        while (!cursor.isAfter(end)) {
            total += byDate[cursor] ?: 0L
            cursor = cursor.plusDays(1)
        }
        return total
    }

    private fun computeGoalStreak(
        byDate: Map<LocalDate, Long>,
        goalMillis: Long,
        today: LocalDate,
        restDays: Set<DayOfWeek>
    ): Int {
        val earliest = byDate.keys.minOrNull() ?: return 0
        var cursor = when {
            (byDate[today] ?: 0L) >= goalMillis -> today
            else -> today.minusDays(1)
        }
        var streak = 0
        while (!cursor.isBefore(earliest)) {
            val millis = byDate[cursor] ?: 0L
            when {
                millis >= goalMillis -> streak++
                cursor.dayOfWeek in restDays -> Unit
                else -> break
            }
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun computeBestGoalStreak(
        byDate: Map<LocalDate, Long>,
        goalMillis: Long,
        today: LocalDate,
        restDays: Set<DayOfWeek>
    ): Int {
        val earliest = byDate.keys.minOrNull() ?: return 0
        var cursor = earliest
        var current = 0
        var best = 0
        while (!cursor.isAfter(today)) {
            val millis = byDate[cursor] ?: 0L
            when {
                millis >= goalMillis -> {
                    current++
                    if (current > best) best = current
                }
                cursor.dayOfWeek in restDays -> Unit
                else -> current = 0
            }
            cursor = cursor.plusDays(1)
        }
        return best
    }

    private fun computeStreak(
        studiedDays: Set<LocalDate>,
        today: LocalDate,
        restDays: Set<DayOfWeek>
    ): Int {
        val earliest = studiedDays.minOrNull() ?: return 0
        var cursor = when {
            today in studiedDays -> today
            else -> today.minusDays(1)
        }
        var streak = 0
        while (!cursor.isBefore(earliest)) {
            when {
                cursor in studiedDays -> streak++
                cursor.dayOfWeek in restDays -> Unit
                else -> break
            }
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun computeDurationBuckets(sessions: List<StudySession>): List<DurationBucket> {
        var b1Count = 0; var b1Millis = 0L
        var b2Count = 0; var b2Millis = 0L
        var b3Count = 0; var b3Millis = 0L
        var b4Count = 0; var b4Millis = 0L

        sessions.forEach { session ->
            val duration = session.endTime - session.startTime
            when {
                duration < 15 * 60_000L -> { b1Count++; b1Millis += duration }
                duration < 30 * 60_000L -> { b2Count++; b2Millis += duration }
                duration < 60 * 60_000L -> { b3Count++; b3Millis += duration }
                else -> { b4Count++; b4Millis += duration }
            }
        }

        return listOf(
            DurationBucket("<15m", b1Count, b1Millis),
            DurationBucket("15-30m", b2Count, b2Millis),
            DurationBucket("30-60m", b3Count, b3Millis),
            DurationBucket(">60m", b4Count, b4Millis)
        )
    }

    private fun computeWeekdayVsWeekend(
        start: LocalDate,
        end: LocalDate,
        byDate: Map<LocalDate, Long>
    ): WeekdayVsWeekendStats {
        var weekdayTotal = 0L
        var weekdayCount = 0
        var weekendTotal = 0L
        var weekendCount = 0
        var cursor = start
        while (!cursor.isAfter(end)) {
            val millis = byDate[cursor] ?: 0L
            if (cursor.dayOfWeek == DayOfWeek.SATURDAY || cursor.dayOfWeek == DayOfWeek.SUNDAY) {
                weekendTotal += millis
                weekendCount++
            } else {
                weekdayTotal += millis
                weekdayCount++
            }
            cursor = cursor.plusDays(1)
        }
        return WeekdayVsWeekendStats(
            weekdayAvgMillis = if (weekdayCount > 0) weekdayTotal / weekdayCount else 0L,
            weekendAvgMillis = if (weekendCount > 0) weekendTotal / weekendCount else 0L
        )
    }

    private fun countNonRestOrStudiedDays(
        start: LocalDate,
        end: LocalDate,
        byDate: Map<LocalDate, Long>,
        restDays: Set<DayOfWeek>
    ): Int {
        var cursor = start
        var count = 0
        while (!cursor.isAfter(end)) {
            if (cursor.dayOfWeek !in restDays || (byDate[cursor] ?: 0L) > 0L) {
                count++
            }
            cursor = cursor.plusDays(1)
        }
        return count
    }

    companion object {
        const val DEFAULT_DAILY_GOAL_MINUTES = 120
        const val DEEP_WORK_THRESHOLD_MILLIS = 25 * 60_000L
    }
}
