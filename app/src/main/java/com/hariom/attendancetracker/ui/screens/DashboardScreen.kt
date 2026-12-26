package com.hariom.attendancetracker.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.domain.AttendanceCalculator
import com.hariom.attendancetracker.ui.viewmodel.AttendanceLogUiModel
import com.hariom.attendancetracker.ui.viewmodel.AttendanceUiState
import com.hariom.attendancetracker.ui.viewmodel.SubjectAttendanceUiModel
import com.hariom.attendancetracker.ui.viewmodel.TodayClassUiModel
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    uiState: AttendanceUiState,
    hasNotificationPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onMarkTodayClass: (TodayClassUiModel, AttendanceStatus) -> Unit,
    onUpdateLogStatus: (Long, AttendanceStatus) -> Unit,
    onDeleteLog: (AttendanceLogUiModel) -> Unit,
    onUpdateSubject: (Subject, String, Int, Int, Int, Int) -> Unit,
    onDeleteSubject: (Subject) -> Unit,
    onSubjectClick: (Subject) -> Unit,
    onAddExtraClass: () -> Unit,
    onOpenImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingLog by remember { mutableStateOf<AttendanceLogUiModel?>(null) }
    var editingSubject by remember { mutableStateOf<Subject?>(null) }
    var deletingSubject by remember { mutableStateOf<Subject?>(null) }
    var permissionBannerDismissed by remember { mutableStateOf(false) }
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val logsBySubjectId = remember(uiState.logs) {
        uiState.logs.groupBy { it.log.subjectId }
    }
    val pastCompletedLogs = remember(uiState.logs) {
        uiState.logs.filter { it.log.status != AttendanceStatus.PENDING }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            DashboardOverallCard(uiState = uiState)
        }

        if ((!hasNotificationPermission || !canScheduleExactAlarms) && !permissionBannerDismissed) {
            item {
                ReminderPermissionsCard(
                    hasNotificationPermission = hasNotificationPermission,
                    canScheduleExactAlarms = canScheduleExactAlarms,
                    onAllowNotifications = onRequestNotificationPermission,
                    onEnableExactAlarms = onRequestExactAlarmPermission,
                    onDismiss = { permissionBannerDismissed = true }
                )
            }
        }

        // 1. Today's Classes Queue
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, end = if (isLandscape) 72.dp else 0.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Today's Classes",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    if (uiState.todayDayLabel.isNotBlank()) {
                        Text(
                            text = "${uiState.todayDayLabel} • ${uiState.todayDate}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onAddExtraClass,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Extra Class")
                }
            }
        }

        if (uiState.todayClasses.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "No classes scheduled for today",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Add classes in the Schedule tab or import your college timetable from an image or PDF.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = onOpenImport) {
                            Text("Import Timetable")
                        }
                    }
                }
            }
        } else {
            items(
                items = uiState.todayClasses,
                key = { item ->
                    "today_${item.scheduleId ?: "adhoc"}_${item.logId ?: item.startTime}_${item.subjectId}"
                }
            ) { classItem ->
                TodayClassCard(
                    item = classItem,
                    onSelectStatus = { status -> onMarkTodayClass(classItem, status) }
                )
            }
        }

        // 2. Subject Summaries with Percentage + Progress Bar + Expandable Past Logs
        item {
            Text(
                text = "Subjects Summary",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (uiState.subjects.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "No subjects added yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap + to add a subject or import your timetable.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(
                items = uiState.subjects,
                key = { "subject_${it.subject.id}" }
            ) { subjectItem ->
                DashboardSubjectCard(
                    item = subjectItem,
                    subjectLogs = logsBySubjectId[subjectItem.subject.id].orEmpty(),
                    onSubjectClick = { onSubjectClick(subjectItem.subject) },
                    onTapLog = { logItem -> editingLog = logItem },
                    onEditSubject = { editingSubject = subjectItem.subject },
                    onDeleteSubject = { deletingSubject = subjectItem.subject }
                )
            }
        }

        // 3. Past Logs List (Tap any log to edit its status)
        item {
            Text(
                text = "Past Logs",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (pastCompletedLogs.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (uiState.logs.isEmpty()) {
                                "No attendance logs recorded yet"
                            } else {
                                "No completed logs yet (answer pending classes above)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(
                items = pastCompletedLogs,
                key = { "past_log_${it.log.id}" }
            ) { logItem ->
                PastLogCard(
                    item = logItem,
                    onClick = { editingLog = logItem }
                )
            }
        }
    }

    editingLog?.let { targetLog ->
        EditPastLogStatusDialog(
            item = targetLog,
            onDismiss = { editingLog = null },
            onSelectStatus = { newStatus ->
                onUpdateLogStatus(targetLog.log.id, newStatus)
                editingLog = null
            },
            onDelete = {
                onDeleteLog(targetLog)
                editingLog = null
            }
        )
    }

    editingSubject?.let { targetSubject ->
        SubjectFormDialog(
            existingSubject = targetSubject,
            onDismiss = { editingSubject = null },
            onConfirm = { name, targetPct, initialAttended, initialTotal, initialCancelled ->
                onUpdateSubject(
                    targetSubject,
                    name,
                    targetPct,
                    initialAttended,
                    initialTotal,
                    initialCancelled
                )
                editingSubject = null
            }
        )
    }

    deletingSubject?.let { targetSubject ->
        AlertDialog(
            onDismissRequest = { deletingSubject = null },
            title = { Text("Delete ${targetSubject.name}?") },
            text = {
                Text(
                    "This permanently deletes the subject, its weekly schedule slots, " +
                        "all attendance logs, and dismisses any active notifications for it."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSubject(targetSubject)
                        deletingSubject = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingSubject = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DashboardOverallCard(uiState: AttendanceUiState) {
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
                text = uiState.overallPercentage?.let {
                    String.format(Locale.US, "%.1f%%", it)
                } ?: "—",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (uiState.totalEffectiveClasses > 0) {
                    "${uiState.totalAttended} / ${uiState.totalEffectiveClasses} conducted classes attended"
                } else {
                    "No classes yet"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun ReminderPermissionsCard(
    hasNotificationPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    onAllowNotifications: () -> Unit,
    onEnableExactAlarms: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = "Enable End-of-Class Alerts",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Text(
                text = "Allow notifications and exact alarms so you receive a Yes / No / Cancelled prompt right when each class ends.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!hasNotificationPermission) {
                    Button(
                        onClick = onAllowNotifications,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Allow Notifications")
                    }
                }
                if (!canScheduleExactAlarms) {
                    Button(
                        onClick = onEnableExactAlarms,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Alarm,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Exact Alarms")
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Not now")
                }
            }
        }
    }
}

@Composable
private fun TodayClassCard(
    item: TodayClassUiModel,
    onSelectStatus: (AttendanceStatus) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.subjectName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (item.isExtra) {
                            ExtraClassBadge()
                        }
                    }
                    Text(
                        text = "${item.startTime} - ${item.endTime}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusBadge(status = item.status)
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                TodayOptionButton(
                    label = "Yes",
                    selected = item.status == AttendanceStatus.PRESENT,
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedContentColor = MaterialTheme.colorScheme.onPrimary,
                    onClick = { onSelectStatus(AttendanceStatus.PRESENT) },
                    modifier = Modifier.weight(1f)
                )
                TodayOptionButton(
                    label = "No",
                    selected = item.status == AttendanceStatus.ABSENT,
                    selectedContainerColor = MaterialTheme.colorScheme.error,
                    selectedContentColor = MaterialTheme.colorScheme.onError,
                    onClick = { onSelectStatus(AttendanceStatus.ABSENT) },
                    modifier = Modifier.weight(1f)
                )
                TodayOptionButton(
                    label = "Cancelled",
                    selected = item.status == AttendanceStatus.CANCELLED,
                    selectedContainerColor = MaterialTheme.colorScheme.tertiary,
                    selectedContentColor = MaterialTheme.colorScheme.onTertiary,
                    onClick = { onSelectStatus(AttendanceStatus.CANCELLED) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TodayOptionButton(
    label: String,
    selected: Boolean,
    selectedContainerColor: Color,
    selectedContentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (selected) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(
                containerColor = selectedContainerColor,
                contentColor = selectedContentColor
            ),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier = modifier
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = label, maxLines = 1)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            modifier = modifier
        ) {
            Text(text = label, maxLines = 1)
        }
    }
}

@Composable
private fun DashboardSubjectCard(
    item: SubjectAttendanceUiModel,
    subjectLogs: List<AttendanceLogUiModel>,
    onSubjectClick: () -> Unit,
    onTapLog: (AttendanceLogUiModel) -> Unit,
    onEditSubject: () -> Unit,
    onDeleteSubject: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val subject = item.subject
    val percentageText = item.attendancePercentage?.let {
        String.format(Locale.US, "%.1f%%", it)
    } ?: "—"

    val progressColor = when (item.status) {
        AttendanceCalculator.Status.NoClasses -> MaterialTheme.colorScheme.outline
        is AttendanceCalculator.Status.SafeToSkip -> MaterialTheme.colorScheme.primary
        is AttendanceCalculator.Status.NeedToAttend,
        AttendanceCalculator.Status.TargetUnreachable -> MaterialTheme.colorScheme.error
    }

    val statusBadgeContainer = when (item.status) {
        AttendanceCalculator.Status.NoClasses -> MaterialTheme.colorScheme.surfaceVariant
        is AttendanceCalculator.Status.SafeToSkip -> MaterialTheme.colorScheme.primaryContainer
        is AttendanceCalculator.Status.NeedToAttend,
        AttendanceCalculator.Status.TargetUnreachable -> MaterialTheme.colorScheme.errorContainer
    }
    val statusBadgeContent = when (item.status) {
        AttendanceCalculator.Status.NoClasses -> MaterialTheme.colorScheme.onSurfaceVariant
        is AttendanceCalculator.Status.SafeToSkip -> MaterialTheme.colorScheme.onPrimaryContainer
        is AttendanceCalculator.Status.NeedToAttend,
        AttendanceCalculator.Status.TargetUnreachable -> MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSubjectClick)
    ) {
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
                        text = "Target: ${subject.targetPercentage.roundToInt()}% • " +
                            "${item.attendedTotal}/${item.effectiveClasses} attended " +
                            "(${item.cancelledTotal} cancelled)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = percentageText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = progressColor
                )
                IconButton(onClick = onEditSubject) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit ${subject.name}"
                    )
                }
                IconButton(onClick = onDeleteSubject) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete ${subject.name}"
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = statusBadgeContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = item.statusReadout,
                    color = statusBadgeContent,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { ((item.attendancePercentage ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f) },
                color = progressColor,
                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth()
            )

            if (subjectLogs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = "Logs (${subjectLogs.size}) • Tap a log to edit",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Collapse logs" else "Expand logs",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                if (expanded) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    subjectLogs.forEach { logItem ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onTapLog(logItem) }
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                text = "${logItem.log.date} • ${logItem.log.startTime}-${logItem.log.endTime}",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            if (logItem.log.isExtra) {
                                ExtraClassBadge()
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            StatusBadge(status = logItem.log.status)
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit log status",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PastLogCard(
    item: AttendanceLogUiModel,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.subjectName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (item.log.isExtra) {
                        ExtraClassBadge()
                    }
                }
                Text(
                    text = "${item.log.date} • ${item.log.startTime} - ${item.log.endTime}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusBadge(status = item.log.status)
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = "Edit status",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatusBadge(status: AttendanceStatus) {
    val (container, content, label) = when (status) {
        AttendanceStatus.PRESENT -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            "Present"
        )
        AttendanceStatus.ABSENT -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            "Absent"
        )
        AttendanceStatus.CANCELLED -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            "Cancelled"
        )
        AttendanceStatus.PENDING -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Pending"
        )
    }

    Surface(
        color = container,
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = label,
            color = content,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun EditPastLogStatusDialog(
    item: AttendanceLogUiModel,
    onDismiss: () -> Unit,
    onSelectStatus: (AttendanceStatus) -> Unit,
    onDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Attendance Log") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${item.subjectName}\n${item.log.date} • ${item.log.startTime} - ${item.log.endTime}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                AttendanceStatus.entries.forEach { status ->
                    val isSelected = item.log.status == status
                    val label = when (status) {
                        AttendanceStatus.PRESENT -> "Yes (Present)"
                        AttendanceStatus.ABSENT -> "No (Absent)"
                        AttendanceStatus.CANCELLED -> "Cancelled"
                        AttendanceStatus.PENDING -> "Pending"
                    }
                    if (isSelected) {
                        Button(
                            onClick = { onSelectStatus(status) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(label)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onSelectStatus(status) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(label)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
        dismissButton = {
            TextButton(onClick = onDelete) {
                Text("Delete Log", color = MaterialTheme.colorScheme.error)
            }
        }
    )
}
