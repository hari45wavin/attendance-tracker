package com.hariom.attendancetracker.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.notifications.ClassAlarmTimeCalculator
import com.hariom.attendancetracker.ui.viewmodel.SubjectAttendanceUiModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Material 3 bottom sheet for logging or scheduling a one-off extra class directly into
 * [com.hariom.attendancetracker.data.local.AttendanceLog] without modifying [com.hariom.attendancetracker.data.local.WeeklySchedule].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExtraClassBottomSheet(
    subjects: List<SubjectAttendanceUiModel>,
    initialSubjectId: Long? = null,
    initialDate: LocalDate? = null,
    onDismiss: () -> Unit,
    onSave: (
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String,
        status: AttendanceStatus
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedSubjectId by remember(subjects, initialSubjectId) {
        mutableStateOf(
            initialSubjectId?.takeIf { id -> subjects.any { it.subject.id == id } }
                ?: subjects.firstOrNull()?.subject?.id
        )
    }
    var subjectExpanded by remember { mutableStateOf(false) }

    val now = remember { ZonedDateTime.now() }
    var selectedDate by remember(initialDate) { mutableStateOf(initialDate ?: now.toLocalDate()) }
    var showDatePicker by remember { mutableStateOf(false) }

    val defaultStart = remember {
        now.toLocalTime().withSecond(0).withNano(0)
    }
    val defaultEnd = remember {
        val plusOne = defaultStart.plusHours(1)
        if (plusOne.isAfter(defaultStart)) plusOne else java.time.LocalTime.of(23, 59)
    }

    var startTime by remember {
        mutableStateOf(String.format(Locale.US, "%02d:%02d", defaultStart.hour, defaultStart.minute))
    }
    var endTime by remember {
        mutableStateOf(String.format(Locale.US, "%02d:%02d", defaultEnd.hour, defaultEnd.minute))
    }
    var pickingStartTime by remember { mutableStateOf(false) }
    var pickingEndTime by remember { mutableStateOf(false) }

    val isFutureEndTime = remember(selectedDate, endTime) {
        ClassAlarmTimeCalculator.computeExtraClassTriggerMillis(
            date = selectedDate.toString(),
            endTime = endTime
        ) != null
    }
    var selectedStatus by remember {
        mutableStateOf(
            if (isFutureEndTime) AttendanceStatus.PENDING else AttendanceStatus.PRESENT
        )
    }

    val selectedSubjectName = subjects.firstOrNull { it.subject.id == selectedSubjectId }?.subject?.name
        .orEmpty()
    val parsedStart = ClassAlarmTimeCalculator.parseTimeOrNull(startTime)
    val parsedEnd = ClassAlarmTimeCalculator.parseTimeOrNull(endTime)
    val isTimeValid = parsedStart != null && parsedEnd != null && parsedEnd.isAfter(parsedStart)

    val timeError = when {
        parsedStart == null || parsedEnd == null -> "Enter valid 24h HH:mm times"
        !parsedEnd.isAfter(parsedStart) -> "End time must be after start time"
        else -> null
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
                text = "Add Extra Class",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (subjects.isEmpty()) {
                Text(
                    text = "Add a subject first using the + button on Dashboard before logging an extra class.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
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

                OutlinedTextField(
                    value = selectedDate.toString(),
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Date") },
                    trailingIcon = {
                        IconButton(onClick = { showDatePicker = true }) {
                            Icon(Icons.Default.CalendarToday, contentDescription = "Pick date")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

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

                if (timeError != null) {
                    Text(
                        text = timeError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Text(
                    text = "Status",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val statusChoices = listOf(
                        AttendanceStatus.PRESENT to "Present",
                        AttendanceStatus.ABSENT to "Absent",
                        AttendanceStatus.CANCELLED to "Cancelled",
                        AttendanceStatus.PENDING to "Pending"
                    )
                    statusChoices.forEach { (status, label) ->
                        FilterChip(
                            selected = selectedStatus == status,
                            onClick = { selectedStatus = status },
                            label = { Text(label) }
                        )
                    }
                }

                if (selectedStatus == AttendanceStatus.PENDING) {
                    Text(
                        text = if (isFutureEndTime) {
                            "Schedules a one-off end-of-class notification at $endTime on $selectedDate."
                        } else {
                            "End time is not in the future; saved as Pending without scheduling an alarm."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = {
                        val subjectId = selectedSubjectId ?: return@Button
                        val normStart = String.format(Locale.US, "%02d:%02d", parsedStart!!.hour, parsedStart.minute)
                        val normEnd = String.format(Locale.US, "%02d:%02d", parsedEnd!!.hour, parsedEnd.minute)
                        onSave(subjectId, selectedDate.toString(), normStart, normEnd, selectedStatus)
                    },
                    enabled = selectedSubjectId != null && isTimeValid,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Extra Class")
                }
            }
        }
    }

    if (showDatePicker) {
        val initialMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            selectedDate = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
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
}
