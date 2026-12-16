package com.hariom.attendancetracker.ui.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hariom.attendancetracker.data.local.maskGeminiApiKey
import com.hariom.attendancetracker.data.remote.TimetableFilePayload
import com.hariom.attendancetracker.ui.viewmodel.DraftTimetableSlot
import com.hariom.attendancetracker.ui.viewmodel.TimetableImportUiState
import com.hariom.attendancetracker.ui.viewmodel.TimetableImportViewModel
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TimetableImportScreen(
    viewModel: TimetableImportViewModel,
    onNavigateToSchedule: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            runCatching { readTimetableFile(context, uri) }
                .onSuccess { payload -> viewModel.onFileSelected(payload) }
                .onFailure { error ->
                    viewModel.onFileLoadFailed(error.message ?: "Unable to read selected file.")
                }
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
                onApiKeyChanged = viewModel::onApiKeyChanged,
                onSaveKeysClick = { viewModel.savePastedApiKeys() },
                onSelectSavedKey = viewModel::selectActiveApiKey,
                onDeleteSavedKey = viewModel::deleteSavedApiKey,
                onExtractClick = viewModel::extractTimetable
            )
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
                            text = "Review Extracted Timetable (${uiState.draftSlots.size} slots)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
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
    onApiKeyChanged: (String) -> Unit,
    onSaveKeysClick: () -> Unit,
    onSelectSavedKey: (String) -> Unit,
    onDeleteSavedKey: (String) -> Unit,
    onExtractClick: () -> Unit
) {
    var showApiKey by remember { mutableStateOf(false) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "Import Timetable with Gemini Vision",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Upload an image or PDF of your college timetable. Extracted classes are staged for review before saving.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            uiState.selectedFile?.let { file ->
                SelectedFilePreview(file = file)
            }

            FilledTonalButton(
                onClick = onPickFile,
                enabled = !uiState.isExtracting && !uiState.isSaving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.UploadFile, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (uiState.selectedFile == null) {
                        "Choose Timetable Image or PDF"
                    } else {
                        "Change File"
                    }
                )
            }

            if (uiState.savedKeys.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Saved Gemini Keys (${uiState.savedKeys.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        uiState.savedKeys.forEach { savedKey ->
                            val isSelected = savedKey.id == uiState.activeSavedKey?.id
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectSavedKey(savedKey.id) },
                                leadingIcon = if (isSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Active key",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else {
                                    null
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { onDeleteSavedKey(savedKey.id) },
                                        modifier = Modifier.size(20.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remove ${savedKey.label}",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                },
                                label = {
                                    Text("${savedKey.label} (${maskGeminiApiKey(savedKey.key)})")
                                }
                            )
                        }
                    }
                    Text(
                        text = "Saved on device. If multiple keys are saved, extraction automatically falls back if one fails.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = uiState.apiKey,
                onValueChange = onApiKeyChanged,
                label = {
                    Text(
                        if (uiState.savedKeys.isEmpty()) {
                            "Gemini API Key(s)"
                        } else {
                            "Add More Gemini API Key(s)"
                        }
                    )
                },
                placeholder = { Text("Paste 1 or multiple keys (comma or newline separated)") },
                maxLines = 3,
                visualTransformation = if (showApiKey) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { showApiKey = !showApiKey }) {
                        Icon(
                            imageVector = if (showApiKey) {
                                Icons.Default.VisibilityOff
                            } else {
                                Icons.Default.Visibility
                            },
                            contentDescription = if (showApiKey) "Hide API key" else "Show API key"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onSaveKeysClick,
                    enabled = uiState.apiKey.isNotBlank() && !uiState.isExtracting && !uiState.isSaving
                ) {
                    Text("Save Key(s)")
                }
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
            }

            uiState.keyFeedbackMessage?.let { feedback ->
                Text(
                    text = feedback,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun SelectedFilePreview(file: TimetableFilePayload) {
    val imageBitmap = remember(file) {
        if (file.mimeType.startsWith("image/", ignoreCase = true)) {
            BitmapFactory.decodeByteArray(file.bytes, 0, file.bytes.size)?.asImageBitmap()
        } else {
            null
        }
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
            } else {
                Icon(
                    imageVector = Icons.Default.PictureAsPdf,
                    contentDescription = "PDF Document",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${file.mimeType} • ${formatFileSize(file.bytes.size)}",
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

private suspend fun readTimetableFile(context: Context, uri: Uri): TimetableFilePayload =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        } ?: uri.lastPathSegment ?: "timetable"

        val mimeType = resolver.getType(uri) ?: when {
            displayName.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
            displayName.endsWith(".png", ignoreCase = true) -> "image/png"
            displayName.endsWith(".webp", ignoreCase = true) -> "image/webp"
            else -> "image/jpeg"
        }

        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not open the selected file.")

        TimetableFilePayload(
            displayName = displayName,
            mimeType = mimeType,
            bytes = bytes
        )
    }

private fun formatFileSize(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
    else -> "$bytes B"
}
