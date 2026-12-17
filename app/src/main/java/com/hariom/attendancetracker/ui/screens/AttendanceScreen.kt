package com.hariom.attendancetracker.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hariom.attendancetracker.BuildConfig
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.notifications.AlarmPermissionHelper
import com.hariom.attendancetracker.notifications.TimetableAlarmScheduler
import com.hariom.attendancetracker.ui.viewmodel.AttendanceLogUiModel
import com.hariom.attendancetracker.ui.viewmodel.AttendanceUiState
import com.hariom.attendancetracker.ui.viewmodel.AttendanceViewModel
import com.hariom.attendancetracker.ui.viewmodel.SubjectAttendanceUiModel
import com.hariom.attendancetracker.ui.viewmodel.TimetableImportViewModel
import com.hariom.attendancetracker.ui.viewmodel.WeeklyScheduleUiModel
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

private enum class AttendanceTab(val label: String) {
    DASHBOARD("Dashboard"),
    SCHEDULE("Schedule"),
    LOGS("Logs"),
    IMPORT("Import")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceScreen(
    viewModel: AttendanceViewModel,
    importViewModel: TimetableImportViewModel,
    alarmScheduler: TimetableAlarmScheduler? = null,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val importUiState by importViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(AttendanceTab.DASHBOARD) }
    var selectedSubjectId by remember { mutableStateOf<Long?>(null) }
    var showAddSubjectDialog by remember { mutableStateOf(false) }
    var showAddScheduleDialog by remember { mutableStateOf(false) }
    var showExtraClassSheet by remember { mutableStateOf(false) }
    var editingScheduleSlot by remember { mutableStateOf<WeeklyScheduleUiModel?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var debugModeUnlocked by remember { mutableStateOf(false) }
    var debugStatusMessage by remember { mutableStateOf<String?>(null) }

    var hasNotificationPermission by remember {
        mutableStateOf(AlarmPermissionHelper.hasNotificationPermission(context))
    }
    var canScheduleExactAlarms by remember {
        mutableStateOf(AlarmPermissionHelper.canScheduleExactAlarms(context))
    }
    var isIgnoringBatteryOptimizations by remember {
        mutableStateOf(AlarmPermissionHelper.isIgnoringBatteryOptimizations(context))
    }
    var hasPromptedNotificationPermission by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPromptedNotificationPermission = true
        hasNotificationPermission = granted || AlarmPermissionHelper.hasNotificationPermission(context)
    }

    DisposableEffect(lifecycleOwner, alarmScheduler) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = AlarmPermissionHelper.hasNotificationPermission(context)
                val exactAllowed = AlarmPermissionHelper.canScheduleExactAlarms(context)
                canScheduleExactAlarms = exactAllowed
                isIgnoringBatteryOptimizations =
                    AlarmPermissionHelper.isIgnoringBatteryOptimizations(context)
                if (exactAllowed && alarmScheduler != null) {
                    coroutineScope.launch {
                        alarmScheduler.syncAllClassAlarms()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(canScheduleExactAlarms, alarmScheduler) {
        if (canScheduleExactAlarms && alarmScheduler != null) {
            alarmScheduler.syncAllClassAlarms()
        }
    }

    val requestNotificationPermission = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = context.findActivity()
            val shouldOpenSettings = hasPromptedNotificationPermission &&
                activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.POST_NOTIFICATIONS
                )
            if (shouldOpenSettings) {
                context.startActivity(AlarmPermissionHelper.createAppNotificationSettingsIntent(context))
            } else {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            hasNotificationPermission = true
        }
    }

    val requestExactAlarmPermission = {
        context.startActivity(AlarmPermissionHelper.createExactAlarmSettingsIntent(context))
    }

    val openBatteryOptimizationSettings = {
        context.startActivity(AlarmPermissionHelper.createBatteryOptimizationSettingsIntent(context))
    }

    val selectedSubjectItem = selectedSubjectId?.let { targetId ->
        uiState.subjects.firstOrNull { it.subject.id == targetId }
    }
    BackHandler(enabled = selectedSubjectItem != null) {
        selectedSubjectId = null
    }

    val snackbarHostState = remember { SnackbarHostState() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (selectedSubjectItem != null) {
                TopAppBar(
                    title = { Text(selectedSubjectItem.subject.name) },
                    navigationIcon = {
                        IconButton(onClick = { selectedSubjectId = null }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to dashboard"
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSettingsDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "App Settings"
                            )
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = { Text("Attendance Tracker") },
                    actions = {
                        IconButton(onClick = { showSettingsDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "App Settings"
                            )
                        }
                    }
                )
            }
        },
        bottomBar = {
            if (selectedSubjectItem == null) {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == AttendanceTab.DASHBOARD,
                        onClick = { selectedTab = AttendanceTab.DASHBOARD },
                        icon = { Icon(Icons.Default.Dashboard, contentDescription = null) },
                        label = { Text(AttendanceTab.DASHBOARD.label) }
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
            }
        },
        floatingActionButton = {
            if (selectedSubjectItem == null) {
                when (selectedTab) {
                    AttendanceTab.DASHBOARD -> {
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
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            if (selectedSubjectItem != null) {
                SubjectDetailScreen(
                    subjectItem = selectedSubjectItem,
                    allSubjects = uiState.subjects,
                    monthLogsProvider = viewModel::observeSubjectLogsForMonth,
                    onUpdateSubject = viewModel::updateSubject,
                    onUpdateLogStatus = viewModel::updateLogStatus,
                    onDeleteLog = viewModel::deleteLog,
                    onAddExtraClass = viewModel::addExtraClass
                )
            } else {
                when (selectedTab) {
                    AttendanceTab.DASHBOARD -> DashboardScreen(
                        uiState = uiState,
                        hasNotificationPermission = hasNotificationPermission,
                        canScheduleExactAlarms = canScheduleExactAlarms,
                        onRequestNotificationPermission = requestNotificationPermission,
                        onRequestExactAlarmPermission = requestExactAlarmPermission,
                        onMarkTodayClass = viewModel::markTodayClass,
                        onUpdateLogStatus = viewModel::updateLogStatus,
                        onDeleteLog = { viewModel.deleteLog(it.log) },
                        onUpdateSubject = viewModel::updateSubject,
                        onDeleteSubject = viewModel::deleteSubject,
                        onSubjectClick = { subject -> selectedSubjectId = subject.id },
                        onAddExtraClass = { showExtraClassSheet = true },
                        onOpenImport = { selectedTab = AttendanceTab.IMPORT }
                    )
                AttendanceTab.SCHEDULE -> ScheduleTabContent(
                    schedules = uiState.schedules,
                    onEditSchedule = { slot -> editingScheduleSlot = slot },
                    onLogSlot = { slot, status ->
                        viewModel.recordClassAttendance(
                            subjectId = slot.schedule.subjectId,
                            status = status,
                            startTime = slot.schedule.startTime,
                            endTime = slot.schedule.endTime,
                            isExtra = false,
                            scheduleSlotId = slot.schedule.id
                        )
                    }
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
    }

    if (showAddSubjectDialog) {
        SubjectFormDialog(
            existingSubject = null,
            onDismiss = { showAddSubjectDialog = false },
            onConfirm = { name, target, initialAttended, initialTotal, initialCancelled ->
                viewModel.addSubject(
                    name = name,
                    targetPercentage = target.toFloat(),
                    initialAttended = initialAttended,
                    initialTotal = initialTotal,
                    initialCancelled = initialCancelled
                )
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

    if (showSettingsDialog) {
        SettingsDialog(
            importUiState = importUiState,
            hasNotificationPermission = hasNotificationPermission,
            canScheduleExactAlarms = canScheduleExactAlarms,
            isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
            debugModeUnlocked = debugModeUnlocked,
            debugStatusMessage = debugStatusMessage,
            onUnlockDebugMode = { debugModeUnlocked = true },
            onHideDebugMode = {
                debugModeUnlocked = false
                debugStatusMessage = null
            },
            onTriggerDebugDummyClass = {
                val scheduler = alarmScheduler
                if (scheduler == null) {
                    debugStatusMessage = "Alarm scheduler is unavailable in this preview."
                } else {
                    coroutineScope.launch {
                        val result = viewModel.scheduleDebugDummyClass(
                            alarmScheduler = scheduler,
                            delaySeconds = 10L
                        )
                        debugStatusMessage = buildString {
                            if (result.scheduled) {
                                append("Scheduled '${AttendanceViewModel.DEBUG_DUMMY_SUBJECT_NAME}' ending at ${result.endTimeLabel} (10s from now).")
                                if (!result.usedExactAlarm) {
                                    append(" Exact alarm permission is off; using standard alarm fallback.")
                                }
                                if (!hasNotificationPermission) {
                                    append(" Allow Notifications above to see the tray alert.")
                                }
                            } else {
                                append("Failed to schedule dummy class alarm.")
                            }
                        }
                    }
                }
            },
            onTriggerDebugSlotEditTest = {
                val scheduler = alarmScheduler
                if (scheduler == null) {
                    debugStatusMessage = "Alarm scheduler is unavailable in this preview."
                } else {
                    coroutineScope.launch {
                        val result = viewModel.runDebugSlotEditTest(alarmScheduler = scheduler)
                        debugStatusMessage = if (result.scheduled) {
                            "Cancelled ${result.cancelledOldTimeLabel} trigger; only edited ${result.newEndTimeLabel} (+10s) trigger will fire." +
                                if (!result.usedExactAlarm) " (Standard alarm fallback active.)" else ""
                        } else {
                            "Failed to run slot-edit override test."
                        }
                    }
                }
            },
            onRequestNotificationPermission = requestNotificationPermission,
            onRequestExactAlarmPermission = requestExactAlarmPermission,
            onOpenBatteryOptimizationSettings = openBatteryOptimizationSettings,
            onSaveApiKeys = { rawKeys, label ->
                importViewModel.savePastedApiKeys(rawInput = rawKeys, customLabel = label)
            },
            onSelectSavedKey = importViewModel::selectActiveApiKey,
            onDeleteSavedKey = importViewModel::deleteSavedApiKey,
            onExportBackupJson = {
                viewModel.exportBackupJson(appVersion = BuildConfig.VERSION_NAME)
            },
            onParseBackup = viewModel::parseAndValidateBackup,
            onConfirmRestoreBackup = viewModel::confirmRestoreBackup,
            onShowMessage = { message ->
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(message)
                }
            },
            onDismiss = {
                importViewModel.clearKeyFeedback()
                showSettingsDialog = false
            }
        )
    }

    editingScheduleSlot?.let { slot ->
        ScheduleSlotEditorSheet(
            slot = slot,
            subjects = uiState.subjects,
            allSchedules = uiState.schedules,
            onDismiss = { editingScheduleSlot = null },
            onSave = { subjectId, dayOfWeek, startTime, endTime ->
                viewModel.updateSchedule(
                    schedule = slot.schedule,
                    dayOfWeek = dayOfWeek,
                    subjectId = subjectId,
                    startTime = startTime,
                    endTime = endTime
                )
                editingScheduleSlot = null
            },
            onDeleteConfirmed = {
                viewModel.deleteSchedule(slot.schedule)
                editingScheduleSlot = null
            }
        )
    }

    if (showExtraClassSheet) {
        ExtraClassBottomSheet(
            subjects = uiState.subjects,
            onDismiss = { showExtraClassSheet = false },
            onSave = { subjectId, date, startTime, endTime, status ->
                viewModel.addExtraClass(
                    subjectId = subjectId,
                    date = date,
                    startTime = startTime,
                    endTime = endTime,
                    status = status
                )
                showExtraClassSheet = false
            }
        )
    }
}

@Composable
private fun ScheduleTabContent(
    schedules: List<WeeklyScheduleUiModel>,
    onEditSchedule: (WeeklyScheduleUiModel) -> Unit,
    onLogSlot: (WeeklyScheduleUiModel, AttendanceStatus) -> Unit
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
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditSchedule(slot) }
                ) {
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
                                    text = "${slot.schedule.startTime} - ${slot.schedule.endTime} • Tap row to edit",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onEditSchedule(slot) }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit slot")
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
