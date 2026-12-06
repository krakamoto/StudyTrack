package com.studytrack.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studytrack.data.entities.ProjectEntity
import com.studytrack.ui.components.ColorPicker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    viewModel: ProjectsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var deleteTarget by remember { mutableStateOf<ProjectEntity?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = viewModel::openAddDialog,
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Filled.Add, "Add Project", tint = Color.White)
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Header
            Text(
                text = "Projects",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp)
            )

            if (state.projects.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No projects yet.\nTap + to add one.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.projects, key = { it.id }) { project ->
                        val pColor = try {
                            Color(android.graphics.Color.parseColor(project.colorHex))
                        } catch (e: Exception) {
                            MaterialTheme.colorScheme.primary
                        }
                        val studiedMillis = state.studiedMillisByProject[project.id] ?: 0L
                        val targetMillis = project.targetMinutes?.let { it * 60_000L }
                        val today = LocalDate.now()
                        val dateFormatter = remember {
                            DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN)
                        }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(pColor)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = project.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { viewModel.openEditDialog(project) }) {
                                        Icon(Icons.Filled.Edit, "Edit", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { deleteTarget = project }) {
                                        Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error)
                                    }
                                }

                                if (targetMillis != null && targetMillis > 0L) {
                                    val ratio = (studiedMillis.toFloat() / targetMillis).coerceIn(0f, 1f)
                                    val pct = (ratio * 100).toInt()
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${formatProjectDuration(studiedMillis)} / ${formatProjectDuration(targetMillis)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "$pct%",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (ratio >= 1f) Color(0xFF4CAF50) else pColor
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { ratio },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(50)),
                                        color = if (ratio >= 1f) Color(0xFF4CAF50) else pColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                } else if (studiedMillis > 0L) {
                                    Text(
                                        text = "Totale studiato: ${formatProjectDuration(studiedMillis)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                project.examDateEpochDay?.let { epochDay ->
                                    val examDate = LocalDate.ofEpochDay(epochDay)
                                    val daysLeft = ChronoUnit.DAYS.between(today, examDate)
                                    val countdown = when {
                                        daysLeft > 1 -> "tra $daysLeft giorni"
                                        daysLeft == 1L -> "domani"
                                        daysLeft == 0L -> "oggi"
                                        else -> "passato"
                                    }
                                    val paceText = if (targetMillis != null && daysLeft > 0L) {
                                        val remaining = (targetMillis - studiedMillis).coerceAtLeast(0L)
                                        if (remaining > 0L) {
                                            " · ~${formatProjectDuration(remaining / daysLeft)}/giorno"
                                        } else {
                                            ""
                                        }
                                    } else {
                                        ""
                                    }
                                    Text(
                                        text = "Esame ${examDate.format(dateFormatter)} ($countdown)$paceText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Add/Edit dialog
    if (state.showAddDialog) {
        var showDatePicker by remember { mutableStateOf(false) }
        val dateFormatter = remember { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN) }

        AlertDialog(
            onDismissRequest = viewModel::closeDialog,
            title = { Text(if (state.editingProject != null) "Modifica Progetto" else "Nuovo Progetto") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    OutlinedTextField(
                        value = state.newName,
                        onValueChange = viewModel::onNameChange,
                        label = { Text("Nome progetto") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = state.nameError != null,
                        supportingText = state.nameError?.let { error ->
                            { Text(error, color = MaterialTheme.colorScheme.error) }
                        }
                    )
                    OutlinedTextField(
                        value = state.newTargetHoursText,
                        onValueChange = viewModel::onTargetHoursChange,
                        label = { Text("Obiettivo ore (opzionale)") },
                        placeholder = { Text("es. 40") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = state.targetError != null,
                        supportingText = state.targetError?.let { error ->
                            { Text(error, color = MaterialTheme.colorScheme.error) }
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showDatePicker = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CalendarToday,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = state.newExamDateEpochDay?.let {
                                    "Esame: ${LocalDate.ofEpochDay(it).format(dateFormatter)}"
                                } ?: "Data esame (opzionale)"
                            )
                        }
                        if (state.newExamDateEpochDay != null) {
                            IconButton(onClick = { viewModel.onExamDateSelected(null) }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Rimuovi data esame",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Text("Colore", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ColorPicker(
                        selectedColor = state.newColorHex,
                        onColorSelected = viewModel::onColorChange
                    )
                }
            },
            confirmButton = {
                Button(onClick = viewModel::save, enabled = state.newName.isNotBlank()) {
                    Text("Salva")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::closeDialog) { Text("Annulla") }
            }
        )

        if (showDatePicker) {
            val initialMillis = state.newExamDateEpochDay?.let {
                LocalDate.ofEpochDay(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }
            val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val selected = datePickerState.selectedDateMillis?.let { millis ->
                                Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                            }
                            viewModel.onExamDateSelected(selected)
                            showDatePicker = false
                        }
                    ) { Text("Conferma") }
                },
                dismissButton = {
                    TextButton(onClick = { showDatePicker = false }) { Text("Annulla") }
                }
            ) {
                DatePicker(state = datePickerState)
            }
        }
    }

    // Delete confirm
    deleteTarget?.let { project ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Project?") },
            text = { Text("\"${project.name}\" will be removed. Time entries won't be deleted.") },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(project); deleteTarget = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

private fun formatProjectDuration(millis: Long): String {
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
