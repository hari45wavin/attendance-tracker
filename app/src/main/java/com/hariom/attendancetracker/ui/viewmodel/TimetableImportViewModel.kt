package com.hariom.attendancetracker.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hariom.attendancetracker.BuildConfig
import com.hariom.attendancetracker.data.remote.TimetableFilePayload
import com.hariom.attendancetracker.data.remote.TimetableScannerService
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.ImportedTimetableEntry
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
    val isExtracting: Boolean = false,
    val isSaving: Boolean = false,
    val hasExtractedOnce: Boolean = false,
    val draftSlots: List<DraftTimetableSlot> = emptyList(),
    val errorMessage: String? = null,
    val successMessage: String? = null
) {
    val canExtract: Boolean
        get() = selectedFile != null && apiKey.isNotBlank() && !isExtracting && !isSaving

    val canConfirmSave: Boolean
        get() = draftSlots.isNotEmpty() && draftSlots.all { it.isValid } && !isExtracting && !isSaving
}

/**
 * Coordinates Gemini timetable extraction and in-memory staging before saving to Room.
 */
class TimetableImportViewModel(
    private val scannerService: TimetableScannerService,
    private val repository: AttendanceRepository,
    initialApiKey: String = BuildConfig.GEMINI_API_KEY
) : ViewModel() {

    private var nextDraftId = 1L

    private val _uiState = MutableStateFlow(TimetableImportUiState(apiKey = initialApiKey))
    val uiState: StateFlow<TimetableImportUiState> = _uiState.asStateFlow()

    fun onApiKeyChanged(apiKey: String) {
        _uiState.update { it.copy(apiKey = apiKey, errorMessage = null) }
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
        val apiKey = current.apiKey.trim()
        if (apiKey.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Please enter your Gemini API key.") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExtracting = true,
                    errorMessage = null,
                    successMessage = null
                )
            }
            try {
                // Only populates draftSlots in memory; never writes to Room here.
                val extracted = scannerService.extractTimetable(file = file, apiKey = apiKey)
                val drafts = extracted.map { slot ->
                    DraftTimetableSlot(
                        localId = nextDraftId++,
                        subjectName = slot.subjectName,
                        dayOfWeek = slot.dayOfWeek.coerceIn(1, 7),
                        startTime = slot.startTime,
                        endTime = slot.endTime
                    )
                }
                _uiState.update {
                    it.copy(
                        isExtracting = false,
                        hasExtractedOnce = true,
                        draftSlots = drafts,
                        errorMessage = if (drafts.isEmpty()) {
                            "No classes were detected in the uploaded timetable. You can add slots manually or try a clearer file."
                        } else {
                            null
                        }
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExtracting = false,
                        errorMessage = e.message ?: "Failed to extract timetable from file."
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

    class Factory(
        private val scannerService: TimetableScannerService,
        private val repository: AttendanceRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(TimetableImportViewModel::class.java)) {
                return TimetableImportViewModel(scannerService, repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
