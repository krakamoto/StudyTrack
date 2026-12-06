package com.studytrack.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studytrack.domain.usecases.CalendarDayData
import com.studytrack.domain.usecases.ProductivityAnalytics
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

private val CalendarZeroDarkRed = Color(0xFF4A1C24)
private val CalendarRestSlate = Color(0xFF3A405A)
private val CalendarRed = Color(0xFFD32F2F)
private val CalendarOrange = Color(0xFFFB8C00)
private val CalendarYellow = Color(0xFFFDD835)
private val CalendarGreen = Color(0xFF4CAF50)
private val CalendarEmeraldBonus = Color(0xFF00E676)

fun calendarDayColor(
    progress: Float,
    totalMillis: Long,
    isFuture: Boolean,
    isRestDay: Boolean,
    surfaceVariant: Color
): Color = when {
    isFuture -> surfaceVariant.copy(alpha = 0.25f)
    isRestDay && totalMillis == 0L -> CalendarRestSlate
    totalMillis == 0L -> CalendarZeroDarkRed
    progress >= 1.2f -> CalendarEmeraldBonus
    progress >= 1.0f -> CalendarGreen
    progress < 0.33f -> lerp(CalendarRed, CalendarOrange, (progress / 0.33f).coerceIn(0f, 1f))
    progress < 0.66f -> lerp(CalendarOrange, CalendarYellow, ((progress - 0.33f) / 0.33f).coerceIn(0f, 1f))
    else -> lerp(CalendarYellow, CalendarGreen, ((progress - 0.66f) / 0.34f).coerceIn(0f, 1f))
}

private enum class CalendarMode { MONTH, THREE_MONTHS }

@Composable
fun StudyCalendarCard(
    analytics: ProductivityAnalytics,
    projectName: (Long?) -> String?,
    projectColor: (Long?) -> String?,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now()
) {
    var mode by remember { mutableStateOf(CalendarMode.MONTH) }
    var displayedMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(today) }

    val currentMonth = YearMonth.from(today)
    val goalMillis = analytics.dailyGoalMinutes.coerceAtLeast(15) * 60_000L

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CALENDARIO DI STUDIO",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CalendarModeChip(
                        label = "Mese",
                        selected = mode == CalendarMode.MONTH,
                        onClick = { mode = CalendarMode.MONTH }
                    )
                    CalendarModeChip(
                        label = "3 Mesi",
                        selected = mode == CalendarMode.THREE_MONTHS,
                        onClick = { mode = CalendarMode.THREE_MONTHS }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (mode == CalendarMode.MONTH) {
                MonthlyCalendarGrid(
                    displayedMonth = displayedMonth,
                    canGoNext = displayedMonth.isBefore(currentMonth),
                    onPrevMonth = { displayedMonth = displayedMonth.minusMonths(1) },
                    onNextMonth = {
                        if (displayedMonth.isBefore(currentMonth)) {
                            displayedMonth = displayedMonth.plusMonths(1)
                        }
                    },
                    today = today,
                    selectedDate = selectedDate,
                    goalMillis = goalMillis,
                    analytics = analytics,
                    onSelectDate = { date ->
                        selectedDate = if (selectedDate == date) null else date
                    }
                )
            } else {
                ThreeMonthHeatmapGrid(
                    today = today,
                    selectedDate = selectedDate,
                    goalMillis = goalMillis,
                    analytics = analytics,
                    onSelectDate = { date ->
                        selectedDate = if (selectedDate == date) null else date
                    }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            CalendarLegend(showRestDay = analytics.restDays.isNotEmpty())

            val activeDate = selectedDate
            AnimatedVisibility(visible = activeDate != null && !activeDate.isAfter(today)) {
                activeDate?.let { date ->
                    val detail = analytics.dailyDetailsByDate[date] ?: CalendarDayData(
                        date = date,
                        totalMillis = 0L,
                        goalMillis = goalMillis,
                        sessionCount = 0,
                        isRestDay = date.dayOfWeek in analytics.restDays,
                        projectTotals = emptyList()
                    )
                    Column {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        Spacer(modifier = Modifier.height(12.dp))
                        DayDetailPanel(
                            data = detail,
                            projectName = projectName,
                            projectColor = projectColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        },
        modifier = Modifier.height(28.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
            selectedLabelColor = MaterialTheme.colorScheme.primary
        )
    )
}

@Composable
private fun MonthlyCalendarGrid(
    displayedMonth: YearMonth,
    canGoNext: Boolean,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    today: LocalDate,
    selectedDate: LocalDate?,
    goalMillis: Long,
    analytics: ProductivityAnalytics,
    onSelectDate: (LocalDate) -> Unit
) {
    val italian = remember { Locale.ITALIAN }
    val monthTitle = remember(displayedMonth) {
        displayedMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", italian))
            .replaceFirstChar { it.titlecase(italian) }
    }
    val dayHeaders = listOf("L", "M", "M", "G", "V", "S", "D")
    val firstOfMonth = displayedMonth.atDay(1)
    val leadingEmpty = firstOfMonth.dayOfWeek.value - 1
    val totalDays = displayedMonth.lengthOfMonth()
    val totalCells = ((leadingEmpty + totalDays + 6) / 7) * 7
    val rows = totalCells / 7
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPrevMonth, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Filled.ChevronLeft,
                    contentDescription = "Mese precedente",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = monthTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(
                onClick = onNextMonth,
                enabled = canGoNext,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Mese successivo",
                    tint = if (canGoNext) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            dayHeaders.forEach { header ->
                Text(
                    text = header,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for (row in 0 until rows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    for (col in 0 until 7) {
                        val cellIndex = row * 7 + col
                        val dayNumber = cellIndex - leadingEmpty + 1
                        if (dayNumber !in 1..totalDays) {
                            Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                        } else {
                            val date = displayedMonth.atDay(dayNumber)
                            val isFuture = date.isAfter(today)
                            val isToday = date == today
                            val isSelected = date == selectedDate
                            val dayData = analytics.dailyDetailsByDate[date]
                            val totalMillis = dayData?.totalMillis ?: 0L
                            val isRest = date.dayOfWeek in analytics.restDays
                            val progress = if (goalMillis > 0L) totalMillis.toFloat() / goalMillis else 0f
                            val bgColor = calendarDayColor(
                                progress = progress,
                                totalMillis = totalMillis,
                                isFuture = isFuture,
                                isRestDay = isRest,
                                surfaceVariant = surfaceVariant
                            )
                            val borderModifier = when {
                                isSelected -> Modifier.border(
                                    width = 2.dp,
                                    color = Color.White,
                                    shape = RoundedCornerShape(7.dp)
                                )
                                isToday -> Modifier.border(
                                    width = 1.5.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(7.dp)
                                )
                                else -> Modifier
                            }
                            val textColor = when {
                                isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                totalMillis > 0L && progress in 0.4f..0.95f -> Color(0xFF1A1A2E)
                                totalMillis > 0L && progress >= 1.2f -> Color(0xFF0A2E1A)
                                else -> Color.White.copy(alpha = 0.92f)
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(bgColor)
                                    .then(borderModifier)
                                    .then(
                                        if (!isFuture) Modifier.clickable { onSelectDate(date) }
                                        else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = dayNumber.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = textColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreeMonthHeatmapGrid(
    today: LocalDate,
    selectedDate: LocalDate?,
    goalMillis: Long,
    analytics: ProductivityAnalytics,
    onSelectDate: (LocalDate) -> Unit
) {
    val weekCount = 13
    val currentWeekMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val gridStart = currentWeekMonday.minusWeeks((weekCount - 1).toLong())
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val italian = remember { Locale.ITALIAN }
    val monthFormatter = remember { DateTimeFormatter.ofPattern("MMM", italian) }
    val rowLabels = listOf("L", "", "M", "", "V", "", "D")

    Column {
        // Month labels row aligned to week columns
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            var lastMonth: Int? = null
            for (week in 0 until weekCount) {
                val weekMonday = gridStart.plusWeeks(week.toLong())
                val monthLabel = if (weekMonday.monthValue != lastMonth) {
                    lastMonth = weekMonday.monthValue
                    weekMonday.format(monthFormatter).replaceFirstChar { it.titlecase(italian) }
                } else {
                    ""
                }
                Text(
                    text = monthLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.width(18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                rowLabels.forEach { label ->
                    Box(
                        modifier = Modifier.height(16.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (week in 0 until weekCount) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (dow in 0 until 7) {
                            val date = gridStart.plusWeeks(week.toLong()).plusDays(dow.toLong())
                            val isFuture = date.isAfter(today)
                            val isToday = date == today
                            val isSelected = date == selectedDate
                            val dayData = analytics.dailyDetailsByDate[date]
                            val totalMillis = dayData?.totalMillis ?: 0L
                            val isRest = date.dayOfWeek in analytics.restDays
                            val progress = if (goalMillis > 0L) totalMillis.toFloat() / goalMillis else 0f
                            val bgColor = calendarDayColor(
                                progress = progress,
                                totalMillis = totalMillis,
                                isFuture = isFuture,
                                isRestDay = isRest,
                                surfaceVariant = surfaceVariant
                            )
                            val borderModifier = when {
                                isSelected -> Modifier.border(
                                    width = 1.5.dp,
                                    color = Color.White,
                                    shape = RoundedCornerShape(4.dp)
                                )
                                isToday -> Modifier.border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(4.dp)
                                )
                                else -> Modifier
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(bgColor)
                                    .then(borderModifier)
                                    .then(
                                        if (!isFuture) Modifier.clickable { onSelectDate(date) }
                                        else Modifier
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarLegend(showRestDay: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "0h",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(CalendarZeroDarkRed)
            )
            Box(
                modifier = Modifier
                    .width(72.dp)
                    .height(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                CalendarRed,
                                CalendarOrange,
                                CalendarYellow,
                                CalendarGreen
                            )
                        )
                    )
            )
            Text(
                text = "Obiettivo",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (showRestDay) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(CalendarRestSlate)
                )
                Text(
                    text = "Riposo",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayDetailPanel(
    data: CalendarDayData,
    projectName: (Long?) -> String?,
    projectColor: (Long?) -> String?
) {
    val italian = remember { Locale.ITALIAN }
    val dateLabel = remember(data.date) {
        data.date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", italian))
            .replaceFirstChar { it.titlecase(italian) }
    }
    val pct = (data.progress * 100f).roundToInt()
    val statusText: String
    val statusColor: Color
    when {
        data.achieved -> {
            statusText = "Obiettivo raggiunto"
            statusColor = CalendarGreen
        }
        data.isRestDay && data.totalMillis == 0L -> {
            statusText = "Giorno di riposo"
            statusColor = MaterialTheme.colorScheme.onSurfaceVariant
        }
        data.totalMillis > 0L -> {
            statusText = "$pct% obiettivo"
            statusColor = CalendarOrange
        }
        else -> {
            statusText = "Nessuno studio"
            statusColor = Color(0xFFE57373)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dateLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = statusColor.copy(alpha = 0.16f)
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        val sessionWord = if (data.sessionCount == 1) "sessione" else "sessioni"
        Text(
            text = "Studiato: ${formatCalendarDuration(data.totalMillis)} / " +
                "${formatCalendarDuration(data.goalMillis)} · ${data.sessionCount} $sessionWord",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (data.projectTotals.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                data.projectTotals.forEach { proj ->
                    val name = projectName(proj.projectId) ?: "Senza progetto"
                    val color = projectColor(proj.projectId)?.let { hex ->
                        runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
                    } ?: MaterialTheme.colorScheme.primary
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(color)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "$name · ${formatCalendarDuration(proj.totalMillis)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatCalendarDuration(millis: Long): String {
    val totalMinutes = millis / 60_000L
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
        hours > 0 -> "${hours}h"
        minutes > 0 -> "${minutes}m"
        else -> "0m"
    }
}
