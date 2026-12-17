package com.hariom.attendancetracker.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.hariom.attendancetracker.data.local.InMemoryProviderConfigStore
import com.hariom.attendancetracker.data.local.ProviderConfigStore
import com.hariom.attendancetracker.data.local.ProviderSettingsConfig
import com.hariom.attendancetracker.data.remote.ParserOutcome
import com.hariom.attendancetracker.data.remote.ParserProviderId
import com.hariom.attendancetracker.data.remote.PreparedTimetableFile
import com.hariom.attendancetracker.data.remote.ProviderAttemptError
import com.hariom.attendancetracker.data.remote.TimetableFilePreprocessor
import com.hariom.attendancetracker.data.remote.TimetableParserCoordinator
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.ImportedTimetableEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Editable staging representation of a class slot returned by vision parsing.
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
 * Structured failure diagnostics rendered on the Import screen when parsing fails.
 */
data class ParserFailureDiagnostics(
    val attempts: List<ProviderAttemptError>,
    val suggestOpenRouterFallback: Boolean
) {
    fun formatForClipboard(): String = buildString {
        appendLine("Timetable Extraction Failure Report")
        attempts.forEachIndexed { index, attempt ->
            val codeLabel = attempt.httpCode?.let { "HTTP $it" } ?: attempt.errorType
            appendLine("${index + 1}. ${attempt.provider.displayName} (${attempt.model}) — $codeLabel")
            appendLine("   ${attempt.sanitizedMessage}")
        }
        if (suggestOpenRouterFallback) {
            appendLine("Tip: Add an optional OpenRouter API key in Settings for automatic fallback on rate limits or service outages.")
        }
    }.trimEnd()
}

/**
 * Immutable UI state for uploading a timetable image/PDF, preprocessing, running
 * Groq/OpenRouter/Gemini parsing, reviewing staged slots, and saving to Room.
 */
data class TimetableImportUiState(
    val preparedFile: PreparedTimetableFile? = null,
    val selectedUri: Uri? = null,
    val providerConfig: ProviderSettingsConfig = ProviderSettingsConfig(),
    val isPreparingFile: Boolean = false,
    val isExtracting: Boolean = false,
    val isSaving: Boolean = false,
    val hasExtractedOnce: Boolean = false,
    val draftSlots: List<DraftTimetableSlot> = emptyList(),
    val lastProviderUsed: ParserProviderId? = null,
    val lastModelUsed: String? = null,
    val failureDiagnostics: ParserFailureDiagnostics? = null,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val settingsFeedbackMessage: String? = null
) {
    val hasPrimaryKey: Boolean
        get() = providerConfig.apiKeyFor(providerConfig.primaryProvider).isNotBlank()

    val hasOpenRouterFallbackKey: Boolean
        get() = providerConfig.openRouterApiKey.isNotBlank()

    val canExtract: Boolean
        get() = preparedFile != null &&
            hasPrimaryKey &&
            !isPreparingFile &&
            !isExtracting &&
            !isSaving

    val canConfirmSave: Boolean
        get() = draftSlots.isNotEmpty() &&
            draftSlots.all { it.isValid } &&
            !isPreparingFile &&
            !isExtracting &&
            !isSaving
}

/**
 * Coordinates timetable file preprocessing, multi-provider parsing (Groq primary + OpenRouter fallback),
 * encrypted API key configuration, and in-memory staging before saving to Room.
 */
class TimetableImportViewModel(
    private val parserCoordinator: TimetableParserCoordinator,
    private val repository: AttendanceRepository,
    private val configStore: ProviderConfigStore = InMemoryProviderConfigStore(),
    private val filePreprocessor: TimetableFilePreprocessor? = null
) : ViewModel() {

    private var nextDraftId = 1L
    private var activeParseJob: Job? = null

    private val _uiState = MutableStateFlow(
        TimetableImportUiState(providerConfig = configStore.load())
    )
    val uiState: StateFlow<TimetableImportUiState> = _uiState.asStateFlow()

    fun updateProviderSettings(
        primaryProvider: ParserProviderId,
        groqApiKey: String,
        openRouterApiKey: String,
        geminiApiKey: String
    ) {
        val updated = ProviderSettingsConfig(
            primaryProvider = primaryProvider,
            groqApiKey = groqApiKey.trim(),
            openRouterApiKey = openRouterApiKey.trim(),
            geminiApiKey = geminiApiKey.trim()
        )
        configStore.save(updated)
        _uiState.update {
            it.copy(
                providerConfig = updated,
                errorMessage = null,
                failureDiagnostics = null,
                settingsFeedbackMessage = "Saved provider settings (${primaryProvider.displayName} primary)."
            )
        }
    }

    fun clearSettingsFeedback() {
        _uiState.update { it.copy(settingsFeedbackMessage = null) }
    }

    fun onUriSelected(uri: Uri, pdfPageIndex: Int = 0) {
        val preprocessor = filePreprocessor ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedUri = uri,
                    isPreparingFile = true,
                    errorMessage = null,
                    failureDiagnostics = null,
                    successMessage = null
                )
            }
            runCatching { preprocessor.prepareFromUri(uri, pdfPageIndex) }
                .onSuccess { prepared ->
                    _uiState.update {
                        it.copy(
                            preparedFile = prepared,
                            isPreparingFile = false,
                            errorMessage = null
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            isPreparingFile = false,
                            errorMessage = error.message ?: "Unable to prepare selected file."
                        )
                    }
                }
        }
    }

    fun onFilePrepared(prepared: PreparedTimetableFile) {
        _uiState.update {
            it.copy(
                preparedFile = prepared,
                isPreparingFile = false,
                errorMessage = null,
                failureDiagnostics = null,
                successMessage = null
            )
        }
    }

    fun onFileLoadFailed(message: String) {
        _uiState.update {
            it.copy(
                isPreparingFile = false,
                errorMessage = message,
                successMessage = null
            )
        }
    }

    fun selectPdfPage(pageIndex: Int) {
        val uri = _uiState.value.selectedUri ?: return
        onUriSelected(uri, pdfPageIndex = pageIndex)
    }

    fun extractTimetable() {
        val current = _uiState.value
        if (current.isExtracting || current.isPreparingFile || current.isSaving) return

        val prepared = current.preparedFile ?: run {
            _uiState.update { it.copy(errorMessage = "Please select a timetable image or PDF first.") }
            return
        }

        val config = current.providerConfig
        if (config.apiKeyFor(config.primaryProvider).isBlank()) {
            _uiState.update {
                it.copy(
                    errorMessage = "No ${config.primaryProvider.displayName} API key saved. Open Settings to configure your API key."
                )
            }
            return
        }

        activeParseJob?.cancel()
        activeParseJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isExtracting = true,
                    errorMessage = null,
                    failureDiagnostics = null,
                    successMessage = null,
                    lastProviderUsed = null,
                    lastModelUsed = null
                )
            }

            try {
                // Only stages draftSlots in memory; never writes to Room here.
                when (val outcome = parserCoordinator.parse(prepared.preparedImage, config)) {
                    is ParserOutcome.Success -> {
                        val drafts = outcome.slots.map { slot ->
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
                                lastProviderUsed = outcome.providerUsed,
                                lastModelUsed = outcome.modelUsed,
                                failureDiagnostics = null,
                                errorMessage = if (drafts.isEmpty()) {
                                    "No classes were detected in the uploaded timetable. You can add slots manually or try a clearer image."
                                } else {
                                    null
                                }
                            )
                        }
                    }

                    is ParserOutcome.Failure -> {
                        val groqRateOrOutage = outcome.attempts.any { attempt ->
                            attempt.provider == ParserProviderId.GROQ &&
                                (attempt.httpCode == 429 || attempt.httpCode == 503)
                        }
                        val suggestFallback = groqRateOrOutage &&
                            config.openRouterApiKey.isBlank()

                        _uiState.update {
                            it.copy(
                                isExtracting = false,
                                failureDiagnostics = ParserFailureDiagnostics(
                                    attempts = outcome.attempts,
                                    suggestOpenRouterFallback = suggestFallback
                                ),
                                errorMessage = null
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                _uiState.update {
                    it.copy(
                        isExtracting = false,
                        errorMessage = "Timetable scan cancelled."
                    )
                }
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExtracting = false,
                        errorMessage = e.message ?: "Unexpected error while parsing timetable."
                    )
                }
            } finally {
                activeParseJob = null
            }
        }
    }

    fun cancelExtraction() {
        val job = activeParseJob ?: return
        job.cancel()
        activeParseJob = null
        _uiState.update {
            it.copy(
                isExtracting = false,
                errorMessage = "Timetable scan cancelled."
            )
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
                failureDiagnostics = null,
                successMessage = null
            )
        }
    }

    fun discardDraft() {
        _uiState.update {
            it.copy(
                draftSlots = emptyList(),
                hasExtractedOnce = false,
                lastProviderUsed = null,
                lastModelUsed = null,
                errorMessage = null,
                failureDiagnostics = null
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
                        lastProviderUsed = null,
                        lastModelUsed = null,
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
        private val parserCoordinator: TimetableParserCoordinator,
        private val repository: AttendanceRepository,
        private val configStore: ProviderConfigStore,
        private val filePreprocessor: TimetableFilePreprocessor? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(TimetableImportViewModel::class.java)) {
                return TimetableImportViewModel(
                    parserCoordinator = parserCoordinator,
                    repository = repository,
                    configStore = configStore,
                    filePreprocessor = filePreprocessor
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
