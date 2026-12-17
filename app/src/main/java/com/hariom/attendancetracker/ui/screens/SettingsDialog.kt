package com.hariom.attendancetracker.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.hariom.attendancetracker.BuildConfig
import com.hariom.attendancetracker.data.backup.ValidatedBackupData
import com.hariom.attendancetracker.data.local.maskApiKey
import com.hariom.attendancetracker.data.remote.ParserProviderId
import com.hariom.attendancetracker.ui.viewmodel.TimetableImportUiState
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DEBUG_MODE_UNLOCK_TAPS = 5

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    importUiState: TimetableImportUiState,
    hasNotificationPermission: Boolean,
    canScheduleExactAlarms: Boolean,
    isIgnoringBatteryOptimizations: Boolean = true,
    debugModeUnlocked: Boolean,
    debugStatusMessage: String?,
    onUnlockDebugMode: () -> Unit,
    onHideDebugMode: () -> Unit,
    onTriggerDebugDummyClass: () -> Unit,
    onTriggerDebugSlotEditTest: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit = {},
    onSaveProviderSettings: (
        primaryProvider: ParserProviderId,
        groqApiKey: String,
        openRouterApiKey: String,
        geminiApiKey: String
    ) -> Unit,
    onExportBackupJson: suspend () -> String = { "" },
    onParseBackup: (String) -> Result<ValidatedBackupData> = {
        Result.failure(IllegalStateException("Backup unavailable"))
    },
    onConfirmRestoreBackup: suspend (ValidatedBackupData) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var selectedPrimaryProvider by remember(importUiState.providerConfig.primaryProvider) {
        mutableStateOf(importUiState.providerConfig.primaryProvider)
    }
    var groqKeyInput by remember(importUiState.providerConfig.groqApiKey) {
        mutableStateOf(importUiState.providerConfig.groqApiKey)
    }
    var openRouterKeyInput by remember(importUiState.providerConfig.openRouterApiKey) {
        mutableStateOf(importUiState.providerConfig.openRouterApiKey)
    }
    var geminiKeyInput by remember(importUiState.providerConfig.geminiApiKey) {
        mutableStateOf(importUiState.providerConfig.geminiApiKey)
    }
    var showGroqKey by remember { mutableStateOf(false) }
    var showOpenRouterKey by remember { mutableStateOf(false) }
    var showGeminiKey by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }

    var isBackupBusy by remember { mutableStateOf(false) }
    var backupStatusMessage by remember { mutableStateOf<String?>(null) }
    var backupErrorMessage by remember { mutableStateOf<String?>(null) }
    var pendingRestoreData by remember { mutableStateOf<ValidatedBackupData?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) {
            onShowMessage("Backup export cancelled.")
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            isBackupBusy = true
            backupStatusMessage = null
            backupErrorMessage = null
            val outcome = runCatching {
                val jsonText = onExportBackupJson()
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri)
                        ?: throw IOException("Unable to open destination file for writing.")
                    stream.use { output ->
                        output.write(jsonText.toByteArray(Charsets.UTF_8))
                        output.flush()
                    }
                }
            }
            isBackupBusy = false
            outcome
                .onSuccess {
                    val msg = "Offline backup exported successfully."
                    backupStatusMessage = msg
                    onShowMessage(msg)
                }
                .onFailure { error ->
                    val msg = "Export failed: ${error.message ?: "Unable to write backup file."}"
                    backupErrorMessage = msg
                    onShowMessage(msg)
                }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) {
            onShowMessage("Backup restore cancelled.")
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            isBackupBusy = true
            backupStatusMessage = null
            backupErrorMessage = null
            val parseOutcome = runCatching {
                val rawJson = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open selected backup file.")
                    stream.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    }
                }
                withContext(Dispatchers.Default) {
                    onParseBackup(rawJson).getOrThrow()
                }
            }
            isBackupBusy = false
            parseOutcome
                .onSuccess { validated ->
                    pendingRestoreData = validated
                }
                .onFailure { error ->
                    val msg = error.message ?: "Selected file is not a valid attendance backup."
                    backupErrorMessage = msg
                    onShowMessage(msg)
                }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "App Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close settings")
                    }
                }

                // 1. Notification Reliability (Notifications, Exact Alarms & Battery Saver)
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Notification Reliability",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "Notifications: ${if (hasNotificationPermission) "Allowed" else "Not granted"}\n" +
                                "Exact Alarms: ${if (canScheduleExactAlarms) "Enabled" else "Fallback (standard)"}\n" +
                                "Battery Saver: ${if (isIgnoringBatteryOptimizations) "Unrestricted" else "Restricted / Optimized"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Tip: Set Battery usage to Unrestricted and allow background activity so class-end reminders are not delayed by OEM power savers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!hasNotificationPermission) {
                                OutlinedButton(onClick = onRequestNotificationPermission) {
                                    Text("Allow Notifications")
                                }
                            }
                            if (!canScheduleExactAlarms) {
                                OutlinedButton(onClick = onRequestExactAlarmPermission) {
                                    Text("Exact Alarms")
                                }
                            }
                            OutlinedButton(onClick = onOpenBatteryOptimizationSettings) {
                                Text("Battery Settings")
                            }
                        }
                    }
                }

                // 2. Offline Local Backup & Restore (Storage Access Framework)
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Offline Backup & Restore",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "Export or restore subjects, weekly schedules, and attendance logs as a local JSON file. API keys and debug settings are excluded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = {
                                    exportLauncher.launch("attendance_backup_${LocalDate.now()}.json")
                                },
                                enabled = !isBackupBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export")
                            }
                            OutlinedButton(
                                onClick = {
                                    restoreLauncher.launch(
                                        arrayOf(
                                            "application/json",
                                            "text/plain",
                                            "application/octet-stream"
                                        )
                                    )
                                },
                                enabled = !isBackupBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Restore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Restore")
                            }
                        }

                        if (isBackupBusy) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Processing backup file...",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        backupErrorMessage?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        backupStatusMessage?.let { status ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = status,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // 3. Timetable AI Provider & Encrypted API Keys
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Timetable AI Provider & Keys",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = "Select your primary timetable scanner. Keys are encrypted on-device with Android Keystore and excluded from backups.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Text(
                            text = "Primary Provider",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium
                        )

                        ParserProviderId.entries.forEach { provider ->
                            val subtitle = when (provider) {
                                ParserProviderId.GROQ -> "Default • ${provider.defaultModel}"
                                ParserProviderId.OPENROUTER -> "${provider.defaultModel}"
                                ParserProviderId.GEMINI -> "Optional • ${provider.defaultModel}"
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                RadioButton(
                                    selected = selectedPrimaryProvider == provider,
                                    onClick = { selectedPrimaryProvider = provider }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = provider.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selectedPrimaryProvider == provider) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Normal
                                        }
                                    )
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        val selectedKeyDraft = when (selectedPrimaryProvider) {
                            ParserProviderId.GROQ -> groqKeyInput
                            ParserProviderId.OPENROUTER -> openRouterKeyInput
                            ParserProviderId.GEMINI -> geminiKeyInput
                        }
                        if (selectedKeyDraft.isBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "No API key entered for ${selectedPrimaryProvider.displayName}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        ProviderApiKeyField(
                            label = "Groq API Key",
                            placeholder = "gsk_...",
                            value = groqKeyInput,
                            visible = showGroqKey,
                            onValueChange = { groqKeyInput = it },
                            onToggleVisibility = { showGroqKey = !showGroqKey }
                        )

                        ProviderApiKeyField(
                            label = "OpenRouter API Key (Optional Fallback)",
                            placeholder = "sk-or-...",
                            value = openRouterKeyInput,
                            visible = showOpenRouterKey,
                            onValueChange = { openRouterKeyInput = it },
                            onToggleVisibility = { showOpenRouterKey = !showOpenRouterKey }
                        )

                        ProviderApiKeyField(
                            label = "Gemini API Key (Optional)",
                            placeholder = "AIza...",
                            value = geminiKeyInput,
                            visible = showGeminiKey,
                            onValueChange = { geminiKeyInput = it },
                            onToggleVisibility = { showGeminiKey = !showGeminiKey }
                        )

                        Button(
                            onClick = {
                                onSaveProviderSettings(
                                    selectedPrimaryProvider,
                                    groqKeyInput,
                                    openRouterKeyInput,
                                    geminiKeyInput
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Provider Settings")
                        }

                        importUiState.settingsFeedbackMessage?.let { feedback ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = feedback,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // 3. Hidden Debug Mode (revealed by tapping App Version 5 times or long-pressing)
                if (debugModeUnlocked) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.BugReport,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Debug Mode",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                                TextButton(onClick = {
                                    versionTapCount = 0
                                    onHideDebugMode()
                                }) {
                                    Text("Hide")
                                }
                            }

                            Text(
                                text = "Schedules a dummy class ending 10 seconds from now to test class-end notifications, quick actions, and widget sync.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )

                            Button(
                                onClick = onTriggerDebugDummyClass,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.BugReport,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Debug Mode: Dummy Class (10s)")
                            }

                            OutlinedButton(
                                onClick = onTriggerDebugSlotEditTest,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Test Slot Edit Override (cancels 3s, fires 10s)")
                            }

                            debugStatusMessage?.let { status ->
                                Text(
                                    text = status,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }

                // 4. App Version footer (tap 5 times or long-press to reveal hidden Debug Mode)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {
                                if (!debugModeUnlocked) {
                                    versionTapCount++
                                    if (versionTapCount >= DEBUG_MODE_UNLOCK_TAPS) {
                                        onUnlockDebugMode()
                                    }
                                }
                            },
                            onLongClick = {
                                if (!debugModeUnlocked) {
                                    onUnlockDebugMode()
                                }
                            }
                        )
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "App Version",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!debugModeUnlocked && versionTapCount in 2 until DEBUG_MODE_UNLOCK_TAPS) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${DEBUG_MODE_UNLOCK_TAPS - versionTapCount} more taps for Debug Mode",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }

    pendingRestoreData?.let { validated ->
        val payload = validated.payload
        val formattedDate = remember(payload.exportedAtEpochMillis) {
            runCatching {
                Instant.ofEpochMilli(payload.exportedAtEpochMillis)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("MMM d, yyyy • HH:mm", Locale.getDefault()))
            }.getOrElse { "Unknown date" }
        }

        AlertDialog(
            onDismissRequest = { pendingRestoreData = null },
            title = { Text("Replace Data with Backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Restoring this backup will replace all current subjects, weekly schedules, and attendance logs on this device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                    HorizontalDivider()
                    Text(
                        text = "Exported: $formattedDate\n" +
                            "App Version: ${payload.appVersion}\n" +
                            "Subjects: ${validated.subjects.size}\n" +
                            "Weekly Slots: ${validated.schedules.size}\n" +
                            "Attendance Logs: ${validated.logs.size}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val targetBackup = validated
                        pendingRestoreData = null
                        coroutineScope.launch {
                            isBackupBusy = true
                            backupErrorMessage = null
                            backupStatusMessage = null
                            val restoreOutcome = runCatching {
                                onConfirmRestoreBackup(targetBackup)
                            }
                            isBackupBusy = false
                            restoreOutcome
                                .onSuccess {
                                    val msg = "Restored ${targetBackup.subjects.size} subjects, " +
                                        "${targetBackup.schedules.size} slots, " +
                                        "${targetBackup.logs.size} logs."
                                    backupStatusMessage = msg
                                    onShowMessage(msg)
                                }
                                .onFailure { error ->
                                    val msg = "Restore failed: ${error.message ?: "Unable to write backup."}"
                                    backupErrorMessage = msg
                                    onShowMessage(msg)
                                }
                        }
                    }
                ) {
                    Text("Restore & Replace", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreData = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun ProviderApiKeyField(
    label: String,
    placeholder: String,
    value: String,
    visible: Boolean,
    onValueChange: (String) -> Unit,
    onToggleVisibility: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        supportingText = if (value.isNotBlank()) {
            { Text("Saved: ${maskApiKey(value)}") }
        } else {
            null
        },
        singleLine = true,
        visualTransformation = if (visible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            IconButton(onClick = onToggleVisibility) {
                Icon(
                    imageVector = if (visible) {
                        Icons.Default.VisibilityOff
                    } else {
                        Icons.Default.Visibility
                    },
                    contentDescription = if (visible) "Hide key" else "Show key"
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}
