package com.hariom.attendancetracker.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.ui.viewmodel.AttendanceLogUiModel
import com.hariom.attendancetracker.ui.viewmodel.AttendanceUiState
import com.hariom.attendancetracker.ui.viewmodel.AttendanceViewModel
import com.hariom.attendancetracker.ui.viewmodel.SubjectAttendanceUiModel
import com.hariom.attendancetracker.ui.viewmodel.TimetableImportViewModel
import com.hariom.attendancetracker.ui.viewmodel.WeeklyScheduleUiModel
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

private enum class AttendanceTab(val label: String) {
    SUBJECTS("Subjects"),
    SCHEDULE("Schedule"),
    LOGS("Logs"),
    IMPORT("Import")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceScreen(
    viewModel: AttendanceViewModel,
    importViewModel: TimetableImportViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableStateOf(AttendanceTab.SUBJECTS) }
    var showAddSubjectDialog by remember { mutableStateOf(false) }
    var showAddScheduleDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Attendance Tracker") }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == AttendanceTab.SUBJECTS,
                    onClick = { selectedTab = AttendanceTab.SUBJECTS },
                    icon = { Icon(Icons.Default.Book, contentDescription = null) },
                    label = { Text(AttendanceTab.SUBJECTS.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == AttendanceTab.SCHEDULE,
                    onClick = { selectedTab = AttendanceTab.SCHEDULE },
                    icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                    label = { Text(AttendanceTab.SCHEDULE.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == AttendanceTab.LOGS,
                    onClick = { selectedTab = AttendanceTab.LOGS },
                    icon = { Icon(Icons.Default.History, contentDescription = null) },
                    label = { Text(AttendanceTab.LOGS.label) }
                )
                NavigationBarItem(
                    selected = selectedTab == AttendanceTab.IMPORT,
                    onClick = { selectedTab = AttendanceTab.IMPORT },
                    icon = { Icon(Icons.Default.UploadFile, contentDescription = null) },
                    label = { Text(AttendanceTab.IMPORT.label) }
                )
            }
        },
        floatingActionButton = {
            when (selectedTab) {
                AttendanceTab.SUBJECTS -> {
                    FloatingActionButton(onClick = { showAddSubjectDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add Subject")
                    }
                }
                AttendanceTab.SCHEDULE -> {
                    if (uiState.subjects.isNotEmpty()) {
                        FloatingActionButton(onClick = { showAddScheduleDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = "Add Schedule")
                        }
                    }
                }
                AttendanceTab.LOGS, AttendanceTab.IMPORT -> Unit
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                AttendanceTab.SUBJECTS -> SubjectsTabContent(
                    uiState = uiState,
                    onMarkAttendance = { subjectId, status ->
                        viewModel.recordClassAttendance(subjectId = subjectId, status = status)
                    },
                    onDeleteSubject = { viewModel.deleteSubject(it.subject) }
                )
                AttendanceTab.SCHEDULE -> ScheduleTabContent(
                    schedules = uiState.schedules,
                    onLogSlot = { slot, status ->
                        viewModel.recordClassAttendance(
                            subjectId = slot.schedule.subjectId,
                            status = status,
                            startTime = slot.schedule.startTime,
                            endTime = slot.schedule.endTime
                        )
                    },
                    onDeleteSchedule = { viewModel.deleteSchedule(it.schedule) }
                )
                AttendanceTab.LOGS -> LogsTabContent(
                    logs = uiState.logs,
                    onUpdateStatus = { logId, status ->
                        viewModel.updateLogStatus(logId, status)
                    },
                    onDeleteLog = { viewModel.deleteLog(it.log) }
                )
                AttendanceTab.IMPORT -> TimetableImportScreen(
                    viewModel = importViewModel,
                    onNavigateToSchedule = { selectedTab = AttendanceTab.SCHEDULE }
                )
            }
        }
    }

    if (showAddSubjectDialog) {
        AddSubjectDialog(
            onDismiss = { showAddSubjectDialog = false },
            onConfirm = { name, target ->
                viewModel.addSubject(name = name, targetPercentage = target)
                showAddSubjectDialog = false
            }
        )
    }

    if (showAddScheduleDialog) {
        AddScheduleDialog(
            subjects = uiState.subjects,
            onDismiss = { showAddScheduleDialog = false },
            onConfirm = { dayOfWeek, subjectId, startTime, endTime ->
                viewModel.addSchedule(
                    dayOfWeek = dayOfWeek,
                    subjectId = subjectId,
                    startTime = startTime,
                    endTime = endTime
                )
                showAddScheduleDialog = false
            }
        )
    }
}

@Composable
private fun SubjectsTabContent(
    uiState: AttendanceUiState,
    onMarkAttendance: (Long, AttendanceStatus) -> Unit,
    onDeleteSubject: (SubjectAttendanceUiModel) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            OverallSummaryCard(uiState = uiState)
        }

        if (uiState.subjects.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No subjects yet",
                    subtitle = "Tap + to add your first subject and start tracking attendance."
                )
            }
        } else {
            items(uiState.subjects, key = { it.subject.id }) { item ->
                SubjectCard(
                    item = item,
                    onMarkAttendance = { status -> onMarkAttendance(item.subject.id, status) },
                    onDelete = { onDeleteSubject(item) }
                )
            }
        }
    }
}

@Composable
private fun OverallSummaryCard(uiState: AttendanceUiState) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Overall Attendance",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (uiState.totalEffectiveClasses > 0) {
                    String.format(Locale.US, "%.1f%%", uiState.overallPercentage)
                } else {
                    "No classes held yet"
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${uiState.totalAttended} / ${uiState.totalEffectiveClasses} effective classes attended",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun SubjectCard(
    item: SubjectAttendanceUiModel,
    onMarkAttendance: (AttendanceStatus) -> Unit,
    onDelete: () -> Unit
) {
    val subject = item.subject
    val percentageText = if (item.effectiveClasses > 0) {
        String.format(Locale.US, "%.1f%%", item.attendancePercentage)
    } else {
        "--%"
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Target: ${subject.targetPercentage.toInt()}% • " +
                            "${subject.attendedClasses}/${item.effectiveClasses} held " +
                            "(${subject.cancelledClasses} cancelled)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = percentageText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        item.effectiveClasses == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                        item.isOnTrack -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.error
                    }
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete ${subject.name}"
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (item.attendancePercentage / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { onMarkAttendance(AttendanceStatus.PRESENT) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Present")
                }
                OutlinedButton(
                    onClick = { onMarkAttendance(AttendanceStatus.ABSENT) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Absent")
                }
                OutlinedButton(
                    onClick = { onMarkAttendance(AttendanceStatus.CANCELLED) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun ScheduleTabContent(
    schedules: List<WeeklyScheduleUiModel>,
    onLogSlot: (WeeklyScheduleUiModel, AttendanceStatus) -> Unit,
    onDeleteSchedule: (WeeklyScheduleUiModel) -> Unit
) {
    if (schedules.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            EmptyStateCard(
                title = "No weekly schedule yet",
                subtitle = "Add subjects first, then tap + to build your weekly timetable."
            )
        }
        return
    }

    val grouped = schedules.groupBy { it.schedule.dayOfWeek }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        grouped.toSortedMap().forEach { (dayInt, daySlots) ->
            val dayName = DayOfWeek.of(dayInt)
                .getDisplayName(TextStyle.FULL, Locale.getDefault())
            item(key = "day_$dayInt") {
                Text(
                    text = dayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(daySlots, key = { it.schedule.id }) { slot ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = slot.subjectName,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "${slot.schedule.startTime} - ${slot.schedule.endTime}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onDeleteSchedule(slot) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete slot")
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onLogSlot(slot, AttendanceStatus.PENDING) }
                            ) {
                                Text("Queue Pending")
                            }
                            OutlinedButton(
                                onClick = { onLogSlot(slot, AttendanceStatus.PRESENT) }
                            ) {
                                Text("Log Present")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogsTabContent(
    logs: List<AttendanceLogUiModel>,
    onUpdateStatus: (Long, AttendanceStatus) -> Unit,
    onDeleteLog: (AttendanceLogUiModel) -> Unit
) {
    if (logs.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            EmptyStateCard(
                title = "No attendance logs",
                subtitle = "Mark a class from Subjects or Schedule to see history here."
            )
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(logs, key = { it.log.id }) { item ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.subjectName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${item.log.date} • ${item.log.startTime} - ${item.log.endTime}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteLog(item) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete log")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AttendanceStatus.entries.forEach { status ->
                            FilterChip(
                                selected = item.log.status == status,
                                onClick = { onUpdateStatus(item.log.id, status) },
                                label = { Text(status.name) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateCard(title: String, subtitle: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AddSubjectDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Float) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var targetText by remember { mutableStateOf("75") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Subject") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it },
                    label = { Text("Target Percentage (%)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val target = targetText.toFloatOrNull() ?: 75f
                    onConfirm(name, target)
                },
                enabled = name.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddScheduleDialog(
    subjects: List<SubjectAttendanceUiModel>,
    onDismiss: () -> Unit,
    onConfirm: (Int, Long, String, String) -> Unit
) {
    var selectedSubject by remember(subjects) { mutableStateOf(subjects.firstOrNull()?.subject) }
    var subjectExpanded by remember { mutableStateOf(false) }
    var selectedDay by remember { mutableIntStateOf(DayOfWeek.MONDAY.value) }
    var dayExpanded by remember { mutableStateOf(false) }
    var startTime by remember { mutableStateOf("09:00") }
    var endTime by remember { mutableStateOf("10:00") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Weekly Slot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(
                    expanded = subjectExpanded,
                    onExpandedChange = { subjectExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedSubject?.name.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Subject") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = subjectExpanded)
                        },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = subjectExpanded,
                        onDismissRequest = { subjectExpanded = false }
                    ) {
                        subjects.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item.subject.name) },
                                onClick = {
                                    selectedSubject = item.subject
                                    subjectExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = dayExpanded,
                    onExpandedChange = { dayExpanded = it }
                ) {
                    OutlinedTextField(
                        value = DayOfWeek.of(selectedDay)
                            .getDisplayName(TextStyle.FULL, Locale.getDefault()),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Day of Week") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = dayExpanded)
                        },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = dayExpanded,
                        onDismissRequest = { dayExpanded = false }
                    ) {
                        DayOfWeek.entries.forEach { day ->
                            DropdownMenuItem(
                                text = {
                                    Text(day.getDisplayName(TextStyle.FULL, Locale.getDefault()))
                                },
                                onClick = {
                                    selectedDay = day.value
                                    dayExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = startTime,
                    onValueChange = { startTime = it },
                    label = { Text("Start Time (HH:mm)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = endTime,
                    onValueChange = { endTime = it },
                    label = { Text("End Time (HH:mm)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val subject = selectedSubject ?: return@TextButton
                    onConfirm(selectedDay, subject.id, startTime, endTime)
                },
                enabled = selectedSubject != null && startTime.isNotBlank() && endTime.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
