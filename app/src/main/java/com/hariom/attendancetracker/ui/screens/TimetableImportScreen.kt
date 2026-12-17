package com.hariom.attendancetracker.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hariom.attendancetracker.data.local.maskApiKey
import com.hariom.attendancetracker.data.remote.ParserProviderId
import com.hariom.attendancetracker.data.remote.PreparedTimetableFile
import com.hariom.attendancetracker.ui.viewmodel.DraftTimetableSlot
import com.hariom.attendancetracker.ui.viewmodel.ParserFailureDiagnostics
import com.hariom.attendancetracker.ui.viewmodel.TimetableImportUiState
import com.hariom.attendancetracker.ui.viewmodel.TimetableImportViewModel
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun TimetableImportScreen(
    viewModel: TimetableImportViewModel,
    onNavigateToSchedule: () -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onUriSelected(uri)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item {
            UploadTimetableCard(
                uiState = uiState,
                onPickFile = {
                    filePickerLauncher.launch(arrayOf("image/*", "application/pdf"))
                },
                onSelectPdfPage = viewModel::selectPdfPage,
                onOpenSettings = onOpenSettings,
                onExtractClick = viewModel::extractTimetable,
                onCancelClick = viewModel::cancelExtraction
            )
        }

        uiState.failureDiagnostics?.let { diagnostics ->
            item {
                ParserErrorDiagnosticsCard(
                    diagnostics = diagnostics,
                    onOpenSettings = onOpenSettings
                )
            }
        }

        uiState.errorMessage?.let { message ->
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }

        uiState.successMessage?.let { message ->
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = message,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        TextButton(onClick = onNavigateToSchedule) {
                            Text("View Schedule")
                        }
                    }
                }
            }
        }

        if (uiState.draftSlots.isNotEmpty() || uiState.hasExtractedOnce) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Review & Edit Schedule (${uiState.draftSlots.size} slots)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        if (uiState.lastProviderUsed != null && uiState.lastModelUsed != null) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Parsed via ${uiState.lastProviderUsed!!.displayName} (${uiState.lastModelUsed})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Edit subject names, fix 24h times, or delete hallucinated slots. Nothing is saved to your device until you tap Confirm & Save to Device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            items(uiState.draftSlots, key = { it.localId }) { slot ->
                EditableDraftSlotCard(
                    slot = slot,
                    onSubjectChanged = { viewModel.updateSlotSubject(slot.localId, it) },
                    onDayChanged = { viewModel.updateSlotDay(slot.localId, it) },
                    onStartTimeChanged = { viewModel.updateSlotStartTime(slot.localId, it) },
                    onEndTimeChanged = { viewModel.updateSlotEndTime(slot.localId, it) },
                    onDelete = { viewModel.deleteSlot(slot.localId) }
                )
            }

            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = viewModel::addEmptyDraftSlot,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Slot")
                    }
                    TextButton(
                        onClick = viewModel::discardDraft,
                        enabled = !uiState.isSaving
                    ) {
                        Text("Discard")
                    }
                }
            }

            item {
                Button(
                    onClick = viewModel::confirmAndSaveToDevice,
                    enabled = uiState.canConfirmSave,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (uiState.isSaving) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Saving...")
                    } else {
                        Text("Confirm & Save to Device")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UploadTimetableCard(
    uiState: TimetableImportUiState,
    onPickFile: () -> Unit,
    onSelectPdfPage: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onExtractClick: () -> Unit,
    onCancelClick: () -> Unit
) {
    val primaryProvider = uiState.providerConfig.primaryProvider
    val primaryKey = uiState.providerConfig.apiKeyFor(primaryProvider)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "Import Timetable with AI Vision",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Upload an image or PDF of your college timetable. Sharp screenshots are preserved without recompression; extracted classes go through Review & Edit before saving.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Active Provider Summary
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Primary: ${primaryProvider.displayName} (${primaryProvider.defaultModel})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onOpenSettings) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Settings")
                        }
                    }

                    if (primaryKey.isBlank()) {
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
                                text = "No ${primaryProvider.displayName} API key saved. Add one in Settings to scan.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        val fallbackLabel = if (primaryProvider != ParserProviderId.OPENROUTER && uiState.hasOpenRouterFallbackKey) {
                            "Fallback: OpenRouter (${ParserProviderId.OPENROUTER.defaultModel})"
                        } else if (primaryProvider != ParserProviderId.OPENROUTER) {
                            "Fallback: None (add optional OpenRouter key in Settings)"
                        } else {
                            "No secondary fallback active"
                        }
                        Text(
                            text = "Key: ${maskApiKey(primaryKey)} • $fallbackLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (uiState.isPreparingFile) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Preparing image/PDF...",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            uiState.preparedFile?.let { file ->
                PreparedFilePreview(file = file)

                if (file.pdfPageCount > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "PDF Page (${file.selectedPdfPage + 1} of ${file.pdfPageCount})",
                            style = MaterialTheme.typography.labelMedium
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            for (pageIdx in 0 until file.pdfPageCount) {
                                FilterChip(
                                    selected = pageIdx == file.selectedPdfPage,
                                    onClick = { onSelectPdfPage(pageIdx) },
                                    label = { Text("Page ${pageIdx + 1}") }
                                )
                            }
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = onPickFile,
                enabled = !uiState.isPreparingFile && !uiState.isExtracting && !uiState.isSaving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (uiState.preparedFile == null) {
                        "Choose Timetable Image or PDF"
                    } else {
                        "Change File"
                    }
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onExtractClick,
                    enabled = uiState.canExtract,
                    modifier = Modifier.weight(1f)
                ) {
                    if (uiState.isExtracting) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Extracting...")
                    } else {
                        Text("Extract Timetable")
                    }
                }

                if (uiState.isExtracting) {
                    OutlinedButton(onClick = onCancelClick) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Cancel")
                    }
                }
            }
        }
    }
}

@Composable
private fun ParserErrorDiagnosticsCard(
    diagnostics: ParserFailureDiagnostics,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    var copiedFeedback by remember(diagnostics) { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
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
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "Timetable Parsing Failed",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }

            diagnostics.attempts.forEachIndexed { index, attempt ->
                val statusLabel = attempt.httpCode?.let { "HTTP $it" } ?: attempt.errorType
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${index + 1}. ${attempt.provider.displayName} (${attempt.model}) • $statusLabel",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = attempt.sanitizedMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            if (diagnostics.suggestOpenRouterFallback) {
                Text(
                    text = "Tip: Groq returned rate-limit/service unavailability and no OpenRouter fallback key is configured. Add an optional OpenRouter API key in Settings for automatic free fallback.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(
                            ClipData.newPlainText(
                                "Timetable Error Details",
                                diagnostics.formatForClipboard()
                            )
                        )
                        copiedFeedback = true
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (copiedFeedback) "Copied" else "Copy Error Details")
                }

                TextButton(onClick = onOpenSettings) {
                    Text("Open Settings")
                }
            }
        }
    }
}

@Composable
private fun PreparedFilePreview(file: PreparedTimetableFile) {
    val prepared = file.preparedImage
    val imageBitmap = remember(prepared) {
        BitmapFactory.decodeByteArray(prepared.bytes, 0, prepared.bytes.size)?.asImageBitmap()
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = file.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(MaterialTheme.shapes.small)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${prepared.width}×${prepared.height} px • ${prepared.mimeType} • ${formatFileSize(prepared.bytes.size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditableDraftSlotCard(
    slot: DraftTimetableSlot,
    onSubjectChanged: (String) -> Unit,
    onDayChanged: (Int) -> Unit,
    onStartTimeChanged: (String) -> Unit,
    onEndTimeChanged: (String) -> Unit,
    onDelete: () -> Unit
) {
    var dayDropdownExpanded by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                ExposedDropdownMenuBox(
                    expanded = dayDropdownExpanded,
                    onExpandedChange = { dayDropdownExpanded = it },
                    modifier = Modifier.weight(1f)
                ) {
                    OutlinedTextField(
                        value = DayOfWeek.of(slot.dayOfWeek.coerceIn(1, 7))
                            .getDisplayName(TextStyle.FULL, Locale.getDefault()),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Day (1-7)") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = dayDropdownExpanded)
                        },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = dayDropdownExpanded,
                        onDismissRequest = { dayDropdownExpanded = false }
                    ) {
                        DayOfWeek.entries.forEach { day ->
                            DropdownMenuItem(
                                text = {
                                    Text("${day.value} - ${day.getDisplayName(TextStyle.FULL, Locale.getDefault())}")
                                },
                                onClick = {
                                    onDayChanged(day.value)
                                    dayDropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Delete slot",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            OutlinedTextField(
                value = slot.subjectName,
                onValueChange = onSubjectChanged,
                label = { Text("Subject Name") },
                isError = !slot.isValidSubject,
                supportingText = if (!slot.isValidSubject) {
                    { Text("Subject name cannot be empty") }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = slot.startTime,
                    onValueChange = onStartTimeChanged,
                    label = { Text("Start (24h HH:mm)") },
                    isError = !slot.isValidStartTime,
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = slot.endTime,
                    onValueChange = onEndTimeChanged,
                    label = { Text("End (24h HH:mm)") },
                    isError = !slot.isValidEndTimeFormat || !slot.isValidTimeRange,
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!slot.isValidTimeRange) {
                Text(
                    text = "Use 24h HH:mm format with end time after start time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun formatFileSize(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
    else -> "$bytes B"
}
