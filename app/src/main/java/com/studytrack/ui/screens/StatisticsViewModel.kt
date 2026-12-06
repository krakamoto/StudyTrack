package com.studytrack.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studytrack.data.entities.ProjectEntity
import com.studytrack.data.repository.StudyTrackRepository
import com.studytrack.data.settings.SettingsRepository
import com.studytrack.domain.usecases.CalculateProductivityUseCase
import com.studytrack.domain.usecases.ProductivityAnalytics
import com.studytrack.domain.usecases.StudySession
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

data class ProjectGoalItem(
    val project: ProjectEntity,
    val studiedMillis: Long,
    val targetMillis: Long?,
    val daysRemaining: Long?,
    val recommendedDailyMillis: Long?
)

data class StatisticsUiState(
    val selectedTab: Int = 0,                     // 0=Daily, 1=Weekly, 2=Monthly
    val analytics: ProductivityAnalytics = ProductivityAnalytics(),
    val projects: List<ProjectEntity> = emptyList(),
    val projectGoals: List<ProjectGoalItem> = emptyList()
) {
    fun projectName(id: Long?) = projects.firstOrNull { it.id == id }?.name
    fun projectColor(id: Long?) = projects.firstOrNull { it.id == id }?.colorHex
}

@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val repository: StudyTrackRepository,
    private val settingsRepository: SettingsRepository,
    private val calculateProductivity: CalculateProductivityUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatisticsUiState())
    val uiState: StateFlow<StatisticsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                repository.getAllEntries(),
                repository.getAllProjects(),
                settingsRepository.dailyGoalMinutes,
                settingsRepository.restDays
            ) { entries, projects, dailyGoalMinutes, restDays ->
                val today = LocalDate.now()
                val sessions = entries
                    .filter { !it.isRunning && it.endTime != null }
                    .map { entry ->
                        StudySession(
                            startTime = entry.startTime,
                            endTime = entry.endTime ?: entry.startTime,
                            projectId = entry.projectId
                        )
                    }
                val analytics = calculateProductivity(
                    sessions = sessions,
                    dailyGoalMinutes = dailyGoalMinutes,
                    restDays = restDays,
                    today = today
                )
                val projectGoals = projects
                    .filter { it.targetMinutes != null || it.examDateEpochDay != null }
                    .map { project ->
                        val studied = analytics.allTimeProjectTotals[project.id] ?: 0L
                        val targetMs = project.targetMinutes?.let { it * 60_000L }
                        val daysRem = project.examDateEpochDay?.let { epochDay ->
                            ChronoUnit.DAYS.between(today, LocalDate.ofEpochDay(epochDay))
                        }
                        val recDaily = if (targetMs != null && daysRem != null && daysRem > 0L) {
                            val remaining = (targetMs - studied).coerceAtLeast(0L)
                            if (remaining > 0L) remaining / daysRem else 0L
                        } else {
                            null
                        }
                        ProjectGoalItem(
                            project = project,
                            studiedMillis = studied,
                            targetMillis = targetMs,
                            daysRemaining = daysRem,
                            recommendedDailyMillis = recDaily
                        )
                    }
                StatisticsUiState(
                    selectedTab = _uiState.value.selectedTab,
                    analytics = analytics,
                    projects = projects,
                    projectGoals = projectGoals
                )
            }.collect { newState ->
                _uiState.value = newState
            }
        }
    }

    fun selectTab(index: Int) {
        _uiState.update { it.copy(selectedTab = index) }
    }
}
