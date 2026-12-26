package com.hariom.attendancetracker.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.domain.AttendanceCalculator
import com.hariom.attendancetracker.domain.SubjectCalendarModel
import com.hariom.attendancetracker.ui.viewmodel.SubjectAttendanceUiModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow

private val PresentGreen = Color(0xFF2E7D32)
private val AbsentRed = Color(0xFFC62828)
private val CancelledGrey = Color(0xFF757575)
private val PendingBlue = Color(0xFF1565C0)

@Composable
fun SubjectDetailScreen(
    subjectItem: SubjectAttendanceUiModel,
    allSubjects: List<SubjectAttendanceUiModel>,
    monthLogsProvider: (Long, YearMonth) -> Flow<List<AttendanceLog>>,
    onUpdateSubject: (Subject, String, Int, Int, Int, Int) -> Unit,
    onUpdateLogStatus: (Long, AttendanceStatus) -> Unit,
    onDeleteLog: (AttendanceLog) -> Unit,
    onAddExtraClass: (
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String,
        status: AttendanceStatus
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val today = remember { LocalDate.now() }
    val currentMonth = remember { YearMonth.from(today) }
    var displayedMonth by remember { mutableStateOf(currentMonth) }
    var selectedDate by remember { mutableStateOf<LocalDate?>(null) }
    var showEditSubjectDialog by remember { mutableStateOf(false) }
    var addClassOnDate by remember { mutableStateOf<LocalDate?>(null) }

    val subject = subjectItem.subject
    val monthLogsFlow = remember(subject.id, displayedMonth) {
        monthLogsProvider(subject.id, displayedMonth)
    }
    val monthLogs by monthLogsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val logsByDate = remember(monthLogs) {
        SubjectCalendarModel.groupLogsByDate(monthLogs)
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        SubjectDetailHeaderCard(
            item = subjectItem,
            onEditClick = { showEditSubjectDialog = true }
        )

        MonthlyHeatmapCalendarCard(
            displayedMonth = displayedMonth,
            currentMonth = currentMonth,
            today = today,
            logsByDate = logsByDate,
            onPreviousMonth = { displayedMonth = displayedMonth.minusMonths(1) },
            onNextMonth = { displayedMonth = displayedMonth.plusMonths(1) },
            onJumpToday = { displayedMonth = currentMonth },
            onSelectDate = { date -> selectedDate = date }
        )
    }

    selectedDate?.let { activeDate ->
        val dayLogs = logsByDate[activeDate].orEmpty()
        DayInspectorBottomSheet(
            date = activeDate,
            logs = dayLogs,
            onDismiss = { selectedDate = null },
            onUpdateLogStatus = onUpdateLogStatus,
            onDeleteLog = onDeleteLog,
            onAddClassOnDate = {
                addClassOnDate = activeDate
            }
        )
    }

    addClassOnDate?.let { targetDate ->
        ExtraClassBottomSheet(
            subjects = allSubjects,
            initialSubjectId = subject.id,
            initialDate = targetDate,
            onDismiss = { addClassOnDate = null },
            onSave = { subjectId, date, startTime, endTime, status ->
                onAddExtraClass(subjectId, date, startTime, endTime, status)
                addClassOnDate = null
            }
        )
    }

    if (showEditSubjectDialog) {
        SubjectFormDialog(
            existingSubject = subject,
            onDismiss = { showEditSubjectDialog = false },
            onConfirm = { name, targetPct, initialAttended, initialTotal, initialCancelled ->
                onUpdateSubject(
                    subject,
                    name,
                    targetPct,
                    initialAttended,
                    initialTotal,
                    initialCancelled
                )
                showEditSubjectDialog = false
            }
        )
    }
}

@Composable
private fun SubjectDetailHeaderCard(
    item: SubjectAttendanceUiModel,
    onEditClick: () -> Unit
) {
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

    val badgeContainer = when (item.status) {
        AttendanceCalculator.Status.NoClasses -> MaterialTheme.colorScheme.surfaceVariant
        is AttendanceCalculator.Status.SafeToSkip -> MaterialTheme.colorScheme.primaryContainer
        is AttendanceCalculator.Status.NeedToAttend,
        AttendanceCalculator.Status.TargetUnreachable -> MaterialTheme.colorScheme.errorContainer
    }
    val badgeContent = when (item.status) {
        AttendanceCalculator.Status.NoClasses -> MaterialTheme.colorScheme.onSurfaceVariant
        is AttendanceCalculator.Status.SafeToSkip -> MaterialTheme.colorScheme.onPrimaryContainer
        is AttendanceCalculator.Status.NeedToAttend,
        AttendanceCalculator.Status.TargetUnreachable -> MaterialTheme.colorScheme.onErrorContainer
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = subject.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Target: ${subject.targetPercentage.roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = percentageText,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = progressColor
                )
                IconButton(onClick = onEditClick) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit ${subject.name}"
                    )
                }
            }

            Text(
                text = "${item.attendedTotal} / ${item.effectiveClasses} attended • ${item.cancelledTotal} cancelled",
                style = MaterialTheme.typography.bodyMedium
            )

            if (subject.initialTotal > 0 || subject.initialCancelled > 0) {
                val cancelledSuffix = if (subject.initialCancelled > 0) {
                    ", ${subject.initialCancelled} prior cancelled"
                } else {
                    ""
                }
                Text(
                    text = "Includes baseline ${subject.initialAttended}/${subject.initialTotal}$cancelledSuffix",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                color = badgeContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = item.statusReadout,
                    color = badgeContent,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            LinearProgressIndicator(
                progress = { ((item.attendancePercentage ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f) },
                color = progressColor,
                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthlyHeatmapCalendarCard(
    displayedMonth: YearMonth,
    currentMonth: YearMonth,
    today: LocalDate,
    logsByDate: Map<LocalDate, List<AttendanceLog>>,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onJumpToday: () -> Unit,
    onSelectDate: (LocalDate) -> Unit
) {
    val monthFormatter = remember {
        DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
    }
    val monthGrid = remember(displayedMonth) {
        SubjectCalendarModel.buildMonthGrid(displayedMonth)
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = onPreviousMonth) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "Previous month"
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = displayedMonth.atDay(1).format(monthFormatter),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (displayedMonth != currentMonth) {
                        TextButton(
                            onClick = onJumpToday,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("Today", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                IconButton(onClick = onNextMonth) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Next month"
                    )
                }
            }

            // Weekday Header (Mon - Sun)
            Row(modifier = Modifier.fillMaxWidth()) {
                DayOfWeek.entries.forEach { dayOfWeek ->
                    Text(
                        text = dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Custom 7-column x up to 6-row calendar grid
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                monthGrid.forEach { week ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        week.forEach { date ->
                            if (date == null) {
                                Spacer(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(52.dp)
                                )
                            } else {
                                val dayLogs = logsByDate[date].orEmpty()
                                CalendarDayCell(
                                    date = date,
                                    isToday = date == today,
                                    logs = dayLogs,
                                    onClick = { onSelectDate(date) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LegendItem(status = AttendanceStatus.PRESENT, label = "Present")
                LegendItem(status = AttendanceStatus.ABSENT, label = "Absent")
                LegendItem(status = AttendanceStatus.CANCELLED, label = "Cancelled")
                LegendItem(status = AttendanceStatus.PENDING, label = "Pending")
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    isToday: Boolean,
    logs: List<AttendanceLog>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val description = remember(date, logs, isToday) {
        SubjectCalendarModel.buildDayAccessibilityDescription(
            date = date,
            logs = logs,
            isToday = isToday
        )
    }

    val backgroundColor = when {
        logs.any { it.isExtra } -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
        logs.isNotEmpty() -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        else -> Color.Transparent
    }
    val border = if (isToday) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    Surface(
        shape = MaterialTheme.shapes.small,
        color = backgroundColor,
        border = border,
        modifier = modifier
            .height(52.dp)
            .clip(MaterialTheme.shapes.small)
            .semantics { contentDescription = description }
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 4.dp, horizontal = 2.dp)
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isToday || logs.isNotEmpty()) FontWeight.Bold else FontWeight.Normal,
                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )

            if (logs.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    logs.take(3).forEach { log ->
                        StatusDot(status = log.status)
                    }
                    if (logs.size > 3) {
                        Text(
                            text = "+${logs.size - 3}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusDot(status: AttendanceStatus) {
    when (status) {
        AttendanceStatus.PRESENT -> Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(PresentGreen)
        )
        AttendanceStatus.ABSENT -> Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(AbsentRed)
        )
        AttendanceStatus.CANCELLED -> Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(CancelledGrey)
        )
        AttendanceStatus.PENDING -> Box(
            modifier = Modifier
                .size(7.dp)
                .border(width = 1.5.dp, color = PendingBlue, shape = CircleShape)
        )
    }
}

@Composable
private fun LegendItem(status: AttendanceStatus, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        StatusDot(status = status)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayInspectorBottomSheet(
    date: LocalDate,
    logs: List<AttendanceLog>,
    onDismiss: () -> Unit,
    onUpdateLogStatus: (Long, AttendanceStatus) -> Unit,
    onDeleteLog: (AttendanceLog) -> Unit,
    onAddClassOnDate: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dateFormatter = remember {
        DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy", Locale.getDefault())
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
                text = date.format(dateFormatter),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (logs.isEmpty()) {
                Text(
                    text = "No classes logged for this subject on this date.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                logs.forEach { log ->
                    DayInspectorLogCard(
                        log = log,
                        onSelectStatus = { newStatus -> onUpdateLogStatus(log.id, newStatus) },
                        onDelete = { onDeleteLog(log) }
                    )
                }
            }

            Button(
                onClick = onAddClassOnDate,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Class on This Date")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayInspectorLogCard(
    log: AttendanceLog,
    onSelectStatus: (AttendanceStatus) -> Unit,
    onDelete: () -> Unit
) {
    val containerColor = if (log.isExtra) {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val border = if (log.isExtra) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary)
    } else {
        null
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = border,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "${log.startTime} - ${log.endTime}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (log.isExtra) {
                        ExtraClassBadge()
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete class log"
                    )
                }
            }

            val options = listOf(
                AttendanceStatus.PRESENT to "Yes",
                AttendanceStatus.ABSENT to "No",
                AttendanceStatus.CANCELLED to "Cancelled"
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (status, label) ->
                    SegmentedButton(
                        selected = log.status == status,
                        onClick = { onSelectStatus(status) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = options.size
                        ),
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
        }
    }
}
