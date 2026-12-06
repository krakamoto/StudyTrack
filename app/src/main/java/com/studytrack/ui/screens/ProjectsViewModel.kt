package com.studytrack.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studytrack.data.entities.ProjectEntity
import com.studytrack.data.repository.StudyTrackRepository
import com.studytrack.ui.components.PROJECT_COLORS
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

data class ProjectsUiState(
    val projects: List<ProjectEntity> = emptyList(),
    val studiedMillisByProject: Map<Long, Long> = emptyMap(),
    val showAddDialog: Boolean = false,
    val editingProject: ProjectEntity? = null,
    val newName: String = "",
    val newColorHex: String = PROJECT_COLORS.first(),
    val newTargetHoursText: String = "",
    val newExamDateEpochDay: Long? = null,
    val nameError: String? = null,
    val targetError: String? = null
)

@HiltViewModel
class ProjectsViewModel @Inject constructor(
    private val repository: StudyTrackRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProjectsUiState())
    val uiState: StateFlow<ProjectsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.getAllProjects().collect { list ->
                _uiState.update { it.copy(projects = list) }
            }
        }
        viewModelScope.launch {
            repository.getAllEntries().collect { entries ->
                val totals = entries
                    .filter { !it.isRunning && it.endTime != null && it.projectId != null }
                    .groupBy { it.projectId!! }
                    .mapValues { (_, list) ->
                        list.sumOf { (it.endTime ?: it.startTime) - it.startTime }
                    }
                _uiState.update { it.copy(studiedMillisByProject = totals) }
            }
        }
    }

    fun openAddDialog() {
        _uiState.update {
            it.copy(
                showAddDialog = true,
                editingProject = null,
                newName = "",
                newColorHex = PROJECT_COLORS.first(),
                newTargetHoursText = "",
                newExamDateEpochDay = null,
                nameError = null,
                targetError = null
            )
        }
    }

    fun openEditDialog(project: ProjectEntity) {
        val hoursText = project.targetMinutes?.let { mins ->
            if (mins % 60 == 0) (mins / 60).toString()
            else "%.1f".format(Locale.US, mins / 60.0)
        } ?: ""
        _uiState.update {
            it.copy(
                showAddDialog = true,
                editingProject = project,
                newName = project.name,
                newColorHex = project.colorHex,
                newTargetHoursText = hoursText,
                newExamDateEpochDay = project.examDateEpochDay,
                nameError = null,
                targetError = null
            )
        }
    }

    fun closeDialog() {
        _uiState.update {
            it.copy(
                showAddDialog = false,
                editingProject = null,
                newName = "",
                newColorHex = PROJECT_COLORS.first(),
                newTargetHoursText = "",
                newExamDateEpochDay = null,
                nameError = null,
                targetError = null
            )
        }
    }

    fun onNameChange(value: String) {
        _uiState.update { it.copy(newName = value, nameError = null) }
    }

    fun onColorChange(hex: String) {
        _uiState.update { it.copy(newColorHex = hex) }
    }

    fun onTargetHoursChange(value: String) {
        _uiState.update { it.copy(newTargetHoursText = value, targetError = null) }
    }

    fun onExamDateSelected(epochDay: Long?) {
        _uiState.update { it.copy(newExamDateEpochDay = epochDay) }
    }

    fun save() {
        val state = _uiState.value
        val name = state.newName.trim()
        if (name.isBlank()) {
            _uiState.update { it.copy(nameError = "Inserisci un nome per il progetto.") }
            return
        }
        val duplicate = state.projects.any { project ->
            project.id != state.editingProject?.id && project.name.equals(name, ignoreCase = true)
        }
        if (duplicate) {
            _uiState.update { it.copy(nameError = "Esiste già un progetto con questo nome.") }
            return
        }

        val rawTarget = state.newTargetHoursText.trim().replace(',', '.')
        val targetMinutes: Int? = if (rawTarget.isBlank()) {
            null
        } else {
            val hours = rawTarget.toDoubleOrNull()
            if (hours == null || hours <= 0.0 || hours > 5000.0) {
                _uiState.update { it.copy(targetError = "Inserisci un numero di ore valido (es. 40).") }
                return
            }
            (hours * 60.0).roundToInt().coerceAtLeast(15)
        }

        viewModelScope.launch {
            if (state.editingProject != null) {
                repository.updateProject(
                    state.editingProject.copy(
                        name = name,
                        colorHex = state.newColorHex,
                        targetMinutes = targetMinutes,
                        examDateEpochDay = state.newExamDateEpochDay
                    )
                )
            } else {
                repository.insertProject(
                    ProjectEntity(
                        name = name,
                        colorHex = state.newColorHex,
                        createdAt = System.currentTimeMillis(),
                        targetMinutes = targetMinutes,
                        examDateEpochDay = state.newExamDateEpochDay
                    )
                )
            }
            closeDialog()
        }
    }

    fun delete(project: ProjectEntity) {
        viewModelScope.launch {
            repository.deleteProject(project.id)
        }
    }
}
