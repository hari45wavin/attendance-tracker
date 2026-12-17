package com.hariom.attendancetracker.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hariom.attendancetracker.notifications.ClassAlarmTimeCalculator
import com.hariom.attendancetracker.ui.viewmodel.SubjectAttendanceUiModel
import com.hariom.attendancetracker.ui.viewmodel.WeeklyScheduleUiModel
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/**
 * Material 3 bottom sheet for editing an individual [WeeklyScheduleUiModel] slot in place
 * (subject, day of week, 24h start/end times) with non-blocking overlap detection and
 * separate delete confirmation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleSlotEditorSheet(
    slot: WeeklyScheduleUiModel,
    subjects: List<SubjectAttendanceUiModel>,
    allSchedules: List<WeeklyScheduleUiModel>,
    onDismiss: () -> Unit,
    onSave: (subjectId: Long, dayOfWeek: Int, startTime: String, endTime: String) -> Unit,
    onDeleteConfirmed: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedSubjectId by remember(slot.schedule.id) { mutableStateOf(slot.schedule.subjectId) }
    var subjectExpanded by remember { mutableStateOf(false) }
    var selectedDay by remember(slot.schedule.id) { mutableIntStateOf(slot.schedule.dayOfWeek) }
    var dayExpanded by remember { mutableStateOf(false) }
    var startTime by remember(slot.schedule.id) { mutableStateOf(slot.schedule.startTime) }
    var endTime by remember(slot.schedule.id) { mutableStateOf(slot.schedule.endTime) }
    var pickingStartTime by remember { mutableStateOf(false) }
    var pickingEndTime by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val selectedSubjectName = subjects.firstOrNull { it.subject.id == selectedSubjectId }?.subject?.name
        ?: slot.subjectName

    val parsedStart = ClassAlarmTimeCalculator.parseTimeOrNull(startTime)
    val parsedEnd = ClassAlarmTimeCalculator.parseTimeOrNull(endTime)
    val isTimeOrderValid = parsedStart != null && parsedEnd != null && parsedEnd.isAfter(parsedStart)

    val timeValidationError = when {
        parsedStart == null || parsedEnd == null -> "Enter valid 24h HH:mm times (e.g. 09:00)"
        !parsedEnd.isAfter(parsedStart) -> "End time must be after start time"
        else -> null
    }

    val overlappingSlots = remember(selectedDay, startTime, endTime, allSchedules, slot.schedule.id) {
        if (!isTimeOrderValid) {
            emptyList()
        } else {
            allSchedules.filter { other ->
                other.schedule.id != slot.schedule.id &&
                    other.schedule.dayOfWeek == selectedDay &&
                    ClassAlarmTimeCalculator.doTimeRangesOverlap(
                        startTime,
                        endTime,
                        other.schedule.startTime,
                        other.schedule.endTime
                    )
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "Edit Weekly Slot",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            ExposedDropdownMenuBox(
                expanded = subjectExpanded,
                onExpandedChange = { subjectExpanded = it }
            ) {
                OutlinedTextField(
                    value = selectedSubjectName,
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
                                selectedSubjectId = item.subject.id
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
                            text = { Text(day.getDisplayName(TextStyle.FULL, Locale.getDefault())) },
                            onClick = {
                                selectedDay = day.value
                                dayExpanded = false
                            }
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = startTime,
                    onValueChange = { startTime = it },
                    label = { Text("Start (HH:mm)") },
                    isError = parsedStart == null,
                    trailingIcon = {
                        IconButton(onClick = { pickingStartTime = true }) {
                            Icon(Icons.Default.AccessTime, contentDescription = "Pick start time")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = endTime,
                    onValueChange = { endTime = it },
                    label = { Text("End (HH:mm)") },
                    isError = parsedEnd == null || (parsedStart != null && !parsedEnd.isAfter(parsedStart)),
                    trailingIcon = {
                        IconButton(onClick = { pickingEndTime = true }) {
                            Icon(Icons.Default.AccessTime, contentDescription = "Pick end time")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            if (timeValidationError != null) {
                Text(
                    text = timeValidationError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (overlappingSlots.isNotEmpty()) {
                val dayLabel = DayOfWeek.of(selectedDay)
                    .getDisplayName(TextStyle.FULL, Locale.getDefault())
                val conflictSummary = overlappingSlots.joinToString(", ") {
                    "${it.subjectName} (${it.schedule.startTime}-${it.schedule.endTime})"
                }
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Overlaps on $dayLabel with $conflictSummary. You can still save if intentional.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Delete Slot", color = MaterialTheme.colorScheme.error)
                }
                Button(
                    onClick = {
                        onSave(
                            selectedSubjectId,
                            selectedDay,
                            formatNormalizedTime(parsedStart!!),
                            formatNormalizedTime(parsedEnd!!)
                        )
                    },
                    enabled = isTimeOrderValid,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save Changes")
                }
            }
        }
    }

    if (pickingStartTime) {
        TimePicker24hDialog(
            title = "Start Time",
            initialHour = parsedStart?.hour ?: 9,
            initialMinute = parsedStart?.minute ?: 0,
            onDismiss = { pickingStartTime = false },
            onConfirm = { hour, minute ->
                startTime = String.format(Locale.US, "%02d:%02d", hour, minute)
                pickingStartTime = false
            }
        )
    }

    if (pickingEndTime) {
        TimePicker24hDialog(
            title = "End Time",
            initialHour = parsedEnd?.hour ?: 10,
            initialMinute = parsedEnd?.minute ?: 0,
            onDismiss = { pickingEndTime = false },
            onConfirm = { hour, minute ->
                endTime = String.format(Locale.US, "%02d:%02d", hour, minute)
                pickingEndTime = false
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Weekly Slot?") },
            text = {
                Text(
                    "Remove ${slot.subjectName} (${slot.schedule.startTime} - ${slot.schedule.endTime}) from your weekly schedule and cancel its reminder alarm?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteConfirmed()
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePicker24hDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit
) {
    val state = rememberTimePickerState(
        initialHour = initialHour.coerceIn(0, 23),
        initialMinute = initialMinute.coerceIn(0, 59),
        is24Hour = true
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour, state.minute) }) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ExtraClassBadge(modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = MaterialTheme.shapes.extraSmall,
        modifier = modifier
    ) {
        Text(
            text = "Extra",
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun formatNormalizedTime(time: java.time.LocalTime): String =
    String.format(Locale.US, "%02d:%02d", time.hour, time.minute)
