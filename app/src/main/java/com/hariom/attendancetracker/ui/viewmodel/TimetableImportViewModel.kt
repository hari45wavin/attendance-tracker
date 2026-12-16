package com.hariom.attendancetracker.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hariom.attendancetracker.BuildConfig
import com.hariom.attendancetracker.data.local.ApiKeyStore
import com.hariom.attendancetracker.data.local.InMemoryApiKeyStore
import com.hariom.attendancetracker.data.local.SavedGeminiApiKey
import com.hariom.attendancetracker.data.local.StoredGeminiKeys
import com.hariom.attendancetracker.data.local.parseGeminiApiKeys
import com.hariom.attendancetracker.data.remote.TimetableFilePayload
import com.hariom.attendancetracker.data.remote.TimetableScannerService
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.ImportedTimetableEntry
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Editable staging representation of a class slot returned by Gemini Vision.
 * Kept strictly in memory until the user explicitly confirms saving to Room.
 */
data class DraftTimetableSlot(
    val localId: Long,
    val subjectName: String,
    val dayOfWeek: Int,
    val startTime: String,
    val endTime: String
) {
    val isValidSubject: Boolean
        get() = subjectName.isNotBlank()

    val isValidDay: Boolean
        get() = dayOfWeek in 1..7

    val isValidStartTime: Boolean
        get() = TIME_24H_REGEX.matches(startTime.trim())

    val isValidEndTimeFormat: Boolean
        get() = TIME_24H_REGEX.matches(endTime.trim())

    val isValidTimeRange: Boolean
        get() = isValidStartTime && isValidEndTimeFormat && endTime.trim() > startTime.trim()

    val isValid: Boolean
        get() = isValidSubject && isValidDay && isValidTimeRange

    companion object {
        val TIME_24H_REGEX = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
    }
}

/**
 * Immutable UI state for uploading a timetable image/PDF, extracting slots with Gemini,
 * reviewing/editing the staged slots, and confirming persistence to Room.
 */
data class TimetableImportUiState(
    val selectedFile: TimetableFilePayload? = null,
    val apiKey: String = "",
    val savedKeys: List<SavedGeminiApiKey> = emptyList(),
    val activeKeyId: String? = null,
    val isExtracting: Boolean = false,
    val isSaving: Boolean = false,
    val hasExtractedOnce: Boolean = false,
    val draftSlots: List<DraftTimetableSlot> = emptyList(),
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val keyFeedbackMessage: String? = null
) {
    val activeSavedKey: SavedGeminiApiKey?
        get() = savedKeys.firstOrNull { it.id == activeKeyId } ?: savedKeys.firstOrNull()

    val canExtract: Boolean
        get() = selectedFile != null &&
            (apiKey.isNotBlank() || savedKeys.isNotEmpty()) &&
            !isExtracting &&
            !isSaving

    val canConfirmSave: Boolean
        get() = draftSlots.isNotEmpty() && draftSlots.all { it.isValid } && !isExtracting && !isSaving
}

/**
 * Coordinates Gemini timetable extraction, persistent multi-key storage/fallback,
 * and in-memory staging before saving to Room.
 */
class TimetableImportViewModel(
    private val scannerService: TimetableScannerService,
    private val repository: AttendanceRepository,
    initialApiKey: String = BuildConfig.GEMINI_API_KEY,
    private val apiKeyStore: ApiKeyStore = InMemoryApiKeyStore()
) : ViewModel() {

    private var nextDraftId = 1L

    private val _uiState = MutableStateFlow(TimetableImportUiState())
    val uiState: StateFlow<TimetableImportUiState> = _uiState.asStateFlow()

    init {
        val loaded = loadOrSeedKeys(initialApiKey)
        _uiState.update {
            it.copy(
                savedKeys = loaded.keys,
                activeKeyId = loaded.activeKey?.id
            )
        }
    }

    fun onApiKeyChanged(apiKey: String) {
        _uiState.update {
            it.copy(
                apiKey = apiKey,
                errorMessage = null,
                keyFeedbackMessage = null
            )
        }
    }

    fun savePastedApiKeys(
        rawInput: String = _uiState.value.apiKey,
        customLabel: String = ""
    ): Boolean {
        val tokens = parseGeminiApiKeys(rawInput)
        if (tokens.isEmpty()) {
            _uiState.update {
                it.copy(keyFeedbackMessage = "Paste one or more Gemini API keys first.")
            }
            return false
        }
        val outcome = persistPastedKeys(rawInput = rawInput, customLabel = customLabel)
        val message = when {
            outcome.addedCount == 1 -> "Saved Gemini API key to device."
            outcome.addedCount > 1 -> "Saved ${outcome.addedCount} Gemini API keys to device."
            else -> "Selected existing saved Gemini API key."
        }
        _uiState.update {
            it.copy(
                apiKey = "",
                savedKeys = outcome.stored.keys,
                activeKeyId = outcome.stored.activeKey?.id,
                errorMessage = null,
                keyFeedbackMessage = message
            )
        }
        return true
    }

    fun selectActiveApiKey(keyId: String) {
        val currentStored = currentStoredKeys()
        if (currentStored.keys.none { it.id == keyId }) return
        val updated = currentStored.copy(activeKeyId = keyId)
        apiKeyStore.save(updated)
        _uiState.update {
            it.copy(
                savedKeys = updated.keys,
                activeKeyId = updated.activeKeyId,
                errorMessage = null,
                keyFeedbackMessage = null
            )
        }
    }

    fun deleteSavedApiKey(keyId: String) {
        val currentStored = currentStoredKeys()
        val remaining = currentStored.keys.filterNot { it.id == keyId }
        val nextActive = if (currentStored.activeKeyId == keyId) {
            remaining.firstOrNull()?.id
        } else {
            currentStored.activeKeyId
        }
        val updated = StoredGeminiKeys(keys = remaining, activeKeyId = nextActive)
        apiKeyStore.save(updated)
        _uiState.update {
            it.copy(
                savedKeys = updated.keys,
                activeKeyId = updated.activeKey?.id,
                keyFeedbackMessage = if (remaining.isEmpty()) "All saved keys removed." else null
            )
        }
    }

    fun clearKeyFeedback() {
        _uiState.update { it.copy(keyFeedbackMessage = null) }
    }

    fun onFileSelected(payload: TimetableFilePayload) {
        _uiState.update {
            it.copy(
                selectedFile = payload,
                errorMessage = null,
                successMessage = null
            )
        }
    }

    fun onFileLoadFailed(message: String) {
        _uiState.update {
            it.copy(errorMessage = message, successMessage = null)
        }
    }

    fun extractTimetable() {
        val current = _uiState.value
        val file = current.selectedFile ?: run {
            _uiState.update { it.copy(errorMessage = "Please select an image or PDF first.") }
            return
        }

        // Auto-save pasted key(s) so the user never has to paste them again in future tasks.
        val storedForAttempt = if (current.apiKey.isNotBlank()) {
            val outcome = persistPastedKeys(current.apiKey)
            _uiState.update {
                it.copy(
                    apiKey = "",
                    savedKeys = outcome.stored.keys,
                    activeKeyId = outcome.stored.activeKey?.id
                )
            }
            outcome.stored
        } else {
            currentStoredKeys()
        }

        val candidates = storedForAttempt.orderedForAttempt()
        if (candidates.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Please enter or save at least one Gemini API key.") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExtracting = true,
                    errorMessage = null,
                    successMessage = null,
                    keyFeedbackMessage = null
                )
            }
            val keyErrors = mutableListOf<String>()
            var winningKey: SavedGeminiApiKey? = null
            var winningSlots: List<DraftTimetableSlot>? = null
            var fatalValidationError: String? = null

            for ((index, candidate) in candidates.withIndex()) {
                try {
                    // Only populates draftSlots in memory; never writes to Room here.
                    val extracted = scannerService.extractTimetable(file = file, apiKey = candidate.key)
                    winningSlots = extracted.map { slot ->
                        DraftTimetableSlot(
                            localId = nextDraftId++,
                            subjectName = slot.subjectName,
                            dayOfWeek = slot.dayOfWeek.coerceIn(1, 7),
                            startTime = slot.startTime,
                            endTime = slot.endTime
                        )
                    }
                    winningKey = candidate
                    if (index > 0) {
                        val updated = storedForAttempt.copy(activeKeyId = candidate.id)
                        apiKeyStore.save(updated)
                    }
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    fatalValidationError = e.message ?: "Invalid timetable upload."
                    break
                } catch (e: Exception) {
                    keyErrors += "${candidate.label}: ${e.message ?: "Request failed"}"
                }
            }

            if (winningSlots != null && winningKey != null) {
                val usedFallback = candidates.firstOrNull()?.id != winningKey.id
                _uiState.update {
                    it.copy(
                        isExtracting = false,
                        hasExtractedOnce = true,
                        draftSlots = winningSlots,
                        activeKeyId = winningKey.id,
                        keyFeedbackMessage = if (usedFallback) {
                            "Primary key failed; extracted using ${winningKey.label}."
                        } else {
                            it.keyFeedbackMessage
                        },
                        errorMessage = if (winningSlots.isEmpty()) {
                            "No classes were detected in the uploaded timetable. You can add slots manually or try a clearer file."
                        } else {
                            null
                        }
                    )
                }
            } else {
                val combinedError = fatalValidationError ?: if (keyErrors.size == 1) {
                    keyErrors.first()
                } else {
                    "All ${keyErrors.size} saved Gemini API keys failed:\n" +
                        keyErrors.joinToString("\n") { "• $it" }
                }
                _uiState.update {
                    it.copy(
                        isExtracting = false,
                        errorMessage = combinedError
                    )
                }
            }
        }
    }

    fun updateSlotSubject(localId: Long, subjectName: String) {
        updateDraftSlot(localId) { it.copy(subjectName = subjectName) }
    }

    fun updateSlotDay(localId: Long, dayOfWeek: Int) {
        if (dayOfWeek !in 1..7) return
        updateDraftSlot(localId) { it.copy(dayOfWeek = dayOfWeek) }
    }

    fun updateSlotStartTime(localId: Long, startTime: String) {
        updateDraftSlot(localId) { it.copy(startTime = startTime) }
    }

    fun updateSlotEndTime(localId: Long, endTime: String) {
        updateDraftSlot(localId) { it.copy(endTime = endTime) }
    }

    fun deleteSlot(localId: Long) {
        _uiState.update { state ->
            state.copy(
                draftSlots = state.draftSlots.filterNot { it.localId == localId },
                errorMessage = null
            )
        }
    }

    fun addEmptyDraftSlot() {
        _uiState.update { state ->
            state.copy(
                hasExtractedOnce = true,
                draftSlots = state.draftSlots + DraftTimetableSlot(
                    localId = nextDraftId++,
                    subjectName = "",
                    dayOfWeek = 1,
                    startTime = "09:00",
                    endTime = "10:00"
                ),
                errorMessage = null,
                successMessage = null
            )
        }
    }

    fun discardDraft() {
        _uiState.update {
            it.copy(
                draftSlots = emptyList(),
                hasExtractedOnce = false,
                errorMessage = null
            )
        }
    }

    fun confirmAndSaveToDevice() {
        val current = _uiState.value
        if (current.draftSlots.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "There are no class slots to save.") }
            return
        }
        if (current.draftSlots.any { !it.isValid }) {
            _uiState.update {
                it.copy(
                    errorMessage = "Please fix highlighted fields (non-empty subject name and valid 24h HH:mm start/end times) before saving."
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null, successMessage = null) }
            try {
                val entries = current.draftSlots.map { draft ->
                    ImportedTimetableEntry(
                        subjectName = draft.subjectName.trim(),
                        dayOfWeek = draft.dayOfWeek,
                        startTime = draft.startTime.trim(),
                        endTime = draft.endTime.trim()
                    )
                }
                val result = repository.saveImportedTimetable(entries)
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        draftSlots = emptyList(),
                        hasExtractedOnce = false,
                        successMessage = "Saved ${result.schedulesSaved} classes (${result.subjectsCreated} new subjects) to device."
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        errorMessage = e.message ?: "Failed to save timetable to device."
                    )
                }
            }
        }
    }

    private fun updateDraftSlot(
        localId: Long,
        transform: (DraftTimetableSlot) -> DraftTimetableSlot
    ) {
        _uiState.update { state ->
            state.copy(
                draftSlots = state.draftSlots.map { slot ->
                    if (slot.localId == localId) transform(slot) else slot
                },
                errorMessage = null
            )
        }
    }

    private fun loadOrSeedKeys(initialApiKey: String): StoredGeminiKeys {
        val loaded = apiKeyStore.load()
        if (loaded.keys.isNotEmpty() || initialApiKey.isBlank()) {
            return loaded
        }
        val outcome = persistPastedKeys(initialApiKey, baseKeys = loaded)
        return outcome.stored
    }

    private fun currentStoredKeys(): StoredGeminiKeys =
        StoredGeminiKeys(
            keys = _uiState.value.savedKeys,
            activeKeyId = _uiState.value.activeKeyId
        )

    private data class SaveKeysOutcome(
        val stored: StoredGeminiKeys,
        val addedCount: Int
    )

    private fun persistPastedKeys(
        rawInput: String,
        customLabel: String = "",
        baseKeys: StoredGeminiKeys = currentStoredKeys()
    ): SaveKeysOutcome {
        val tokens = parseGeminiApiKeys(rawInput)
        if (tokens.isEmpty()) {
            return SaveKeysOutcome(stored = baseKeys, addedCount = 0)
        }

        val mutableKeys = baseKeys.keys.toMutableList()
        var nextIndex = mutableKeys.size + 1
        var addedCount = 0
        var firstTargetedId: String? = null
        val trimmedLabel = customLabel.trim()

        for (token in tokens) {
            val existing = mutableKeys.firstOrNull { it.key == token }
            if (existing != null) {
                if (firstTargetedId == null) {
                    firstTargetedId = existing.id
                }
                continue
            }
            val label = if (tokens.size == 1 && trimmedLabel.isNotEmpty()) {
                trimmedLabel
            } else {
                "Key $nextIndex"
            }
            val entry = SavedGeminiApiKey(
                id = UUID.randomUUID().toString(),
                label = label,
                key = token
            )
            mutableKeys += entry
            nextIndex++
            addedCount++
            if (firstTargetedId == null) {
                firstTargetedId = entry.id
            }
        }

        val updated = StoredGeminiKeys(
            keys = mutableKeys,
            activeKeyId = firstTargetedId ?: baseKeys.activeKey?.id
        )
        apiKeyStore.save(updated)
        return SaveKeysOutcome(stored = updated, addedCount = addedCount)
    }

    class Factory(
        private val scannerService: TimetableScannerService,
        private val repository: AttendanceRepository,
        private val apiKeyStore: ApiKeyStore = InMemoryApiKeyStore()
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(TimetableImportViewModel::class.java)) {
                return TimetableImportViewModel(
                    scannerService = scannerService,
                    repository = repository,
                    apiKeyStore = apiKeyStore
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
