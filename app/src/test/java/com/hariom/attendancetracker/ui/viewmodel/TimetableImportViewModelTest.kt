package com.hariom.attendancetracker.ui.viewmodel

import com.hariom.attendancetracker.data.backup.BackupPayload
import com.hariom.attendancetracker.data.backup.ValidatedBackupData
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.InMemoryProviderConfigStore
import com.hariom.attendancetracker.data.local.ProviderSettingsConfig
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.data.remote.GroqTimetableParserProvider
import com.hariom.attendancetracker.data.remote.OpenRouterTimetableParserProvider
import com.hariom.attendancetracker.data.remote.ParserOutcome
import com.hariom.attendancetracker.data.remote.ParserProviderId
import com.hariom.attendancetracker.data.remote.PreparedImage
import com.hariom.attendancetracker.data.remote.PreparedTimetableFile
import com.hariom.attendancetracker.data.remote.TimetableHttpResponse
import com.hariom.attendancetracker.data.remote.TimetableHttpTransport
import com.hariom.attendancetracker.data.remote.TimetableParserCoordinator
import com.hariom.attendancetracker.data.remote.TimetableParserProvider
import com.hariom.attendancetracker.data.remote.ParsedClassSlot
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.ImportSaveResult
import com.hariom.attendancetracker.data.repository.ImportedTimetableEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimetableImportViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val samplePreparedFile = PreparedTimetableFile(
        displayName = "tt.png",
        sourceMimeType = "image/png",
        preparedImage = PreparedImage(
            bytes = byteArrayOf(1, 2, 3),
            mimeType = "image/png",
            width = 1080,
            height = 1920
        )
    )

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun extractTimetable_stagesDraftWithoutSavingUntilConfirmed() = runTest(testDispatcher) {
        val fakeCoordinator = TimetableParserCoordinator(
            providers = listOf(
                object : TimetableParserProvider {
                    override val id: ParserProviderId = ParserProviderId.GROQ
                    override suspend fun parseTimetable(
                        image: PreparedImage,
                        apiKey: String
                    ): ParserOutcome = ParserOutcome.Success(
                        slots = listOf(
                            ParsedClassSlot("Data Structures", 1, "09:00", "10:00"),
                            ParsedClassSlot("Lunch Hallucination", 1, "12:00", "13:00")
                        ),
                        providerUsed = ParserProviderId.GROQ,
                        modelUsed = ParserProviderId.GROQ.defaultModel
                    )
                }
            ),
            delayMs = {}
        )
        val recordingRepo = RecordingAttendanceRepository()
        val store = InMemoryProviderConfigStore(
            ProviderSettingsConfig(
                primaryProvider = ParserProviderId.GROQ,
                groqApiKey = "gsk_test"
            )
        )
        val viewModel = TimetableImportViewModel(
            parserCoordinator = fakeCoordinator,
            repository = recordingRepo,
            configStore = store
        )

        viewModel.onFilePrepared(samplePreparedFile)
        viewModel.extractTimetable()
        advanceUntilIdle()

        // Must NOT save directly to the database after JSON returns
        assertEquals(0, recordingRepo.savedBatches.size)
        val staged = viewModel.uiState.value.draftSlots
        assertEquals(2, staged.size)
        assertEquals(ParserProviderId.GROQ, viewModel.uiState.value.lastProviderUsed)

        // User edits first class, fixes times, and deletes hallucinated second slot
        val firstId = staged[0].localId
        val secondId = staged[1].localId
        viewModel.updateSlotSubject(firstId, "Advanced Data Structures")
        viewModel.updateSlotDay(firstId, 2)
        viewModel.updateSlotStartTime(firstId, "09:30")
        viewModel.updateSlotEndTime(firstId, "10:30")
        viewModel.deleteSlot(secondId)

        assertEquals(0, recordingRepo.savedBatches.size)
        assertEquals(1, viewModel.uiState.value.draftSlots.size)
        assertTrue(viewModel.uiState.value.canConfirmSave)

        // User clicks Confirm & Save to Device
        viewModel.confirmAndSaveToDevice()
        advanceUntilIdle()

        assertEquals(1, recordingRepo.savedBatches.size)
        val saved = recordingRepo.savedBatches.single()
        assertEquals(1, saved.size)
        assertEquals("Advanced Data Structures", saved[0].subjectName)
        assertEquals(2, saved[0].dayOfWeek)
        assertEquals("09:30", saved[0].startTime)
        assertEquals("10:30", saved[0].endTime)
        assertTrue(viewModel.uiState.value.draftSlots.isEmpty())
        assertNotNull(viewModel.uiState.value.successMessage)
    }

    @Test
    fun confirmAndSaveToDevice_blocksInvalid24hTimes() = runTest(testDispatcher) {
        val fakeCoordinator = TimetableParserCoordinator(
            providers = listOf(
                object : TimetableParserProvider {
                    override val id: ParserProviderId = ParserProviderId.GROQ
                    override suspend fun parseTimetable(
                        image: PreparedImage,
                        apiKey: String
                    ): ParserOutcome = ParserOutcome.Success(
                        slots = listOf(ParsedClassSlot("Physics", 4, "14:00", "13:00")),
                        providerUsed = ParserProviderId.GROQ,
                        modelUsed = ParserProviderId.GROQ.defaultModel
                    )
                }
            ),
            delayMs = {}
        )
        val recordingRepo = RecordingAttendanceRepository()
        val viewModel = TimetableImportViewModel(
            parserCoordinator = fakeCoordinator,
            repository = recordingRepo,
            configStore = InMemoryProviderConfigStore(
                ProviderSettingsConfig(groqApiKey = "gsk_test")
            )
        )

        viewModel.onFilePrepared(samplePreparedFile)
        viewModel.extractTimetable()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.canConfirmSave)
        viewModel.confirmAndSaveToDevice()
        advanceUntilIdle()

        assertEquals(0, recordingRepo.savedBatches.size)
        assertNotNull(viewModel.uiState.value.errorMessage)
    }

    @Test
    fun groq429WithoutOpenRouterKey_populatesDiagnosticsWithFallbackHint() = runTest(testDispatcher) {
        val transport = TimetableHttpTransport { _, _, _ ->
            TimetableHttpResponse(429, """{"error":{"message":"Rate limit exceeded for gsk_private"}}""")
        }
        val coordinator = TimetableParserCoordinator(
            providers = listOf(
                GroqTimetableParserProvider(transport = transport),
                OpenRouterTimetableParserProvider(transport = transport)
            ),
            delayMs = {}
        )
        val viewModel = TimetableImportViewModel(
            parserCoordinator = coordinator,
            repository = RecordingAttendanceRepository(),
            configStore = InMemoryProviderConfigStore(
                ProviderSettingsConfig(
                    primaryProvider = ParserProviderId.GROQ,
                    groqApiKey = "gsk_private",
                    openRouterApiKey = ""
                )
            )
        )

        viewModel.onFilePrepared(samplePreparedFile)
        viewModel.extractTimetable()
        advanceUntilIdle()

        val diagnostics = viewModel.uiState.value.failureDiagnostics
        assertNotNull(diagnostics)
        assertTrue(diagnostics!!.suggestOpenRouterFallback)
        assertEquals(429, diagnostics.attempts.first().httpCode)
        val clipboardText = diagnostics.formatForClipboard()
        assertFalse(clipboardText.contains("gsk_private"))
        assertTrue(clipboardText.contains("HTTP 429"))
    }

    @Test
    fun cancelExtraction_unlocksUiAndCancelsInFlightRequest() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        val coordinator = TimetableParserCoordinator(
            providers = listOf(
                object : TimetableParserProvider {
                    override val id: ParserProviderId = ParserProviderId.GROQ
                    override suspend fun parseTimetable(
                        image: PreparedImage,
                        apiKey: String
                    ): ParserOutcome {
                        gate.await()
                        return ParserOutcome.Success(emptyList(), ParserProviderId.GROQ, "qwen/qwen3.8-27b")
                    }
                }
            ),
            delayMs = {}
        )

        val viewModel = TimetableImportViewModel(
            parserCoordinator = coordinator,
            repository = RecordingAttendanceRepository(),
            configStore = InMemoryProviderConfigStore(
                ProviderSettingsConfig(groqApiKey = "gsk_test")
            )
        )

        viewModel.onFilePrepared(samplePreparedFile)
        viewModel.extractTimetable()
        runCurrent()

        assertTrue(viewModel.uiState.value.isExtracting)
        assertFalse(viewModel.uiState.value.canExtract)

        viewModel.cancelExtraction()
        runCurrent()

        assertFalse(viewModel.uiState.value.isExtracting)
        assertTrue(viewModel.uiState.value.canExtract)
        assertNull(viewModel.uiState.value.failureDiagnostics)
    }

    private class RecordingAttendanceRepository : AttendanceRepository {
        val savedBatches = mutableListOf<List<ImportedTimetableEntry>>()

        override fun observeAllSubjects(): Flow<List<Subject>> = emptyFlow()
        override fun observeAllLogs(): Flow<List<AttendanceLog>> = emptyFlow()
        override fun observeLogsForDate(date: String): Flow<List<AttendanceLog>> = emptyFlow()
        override fun observeLogsForSubjectInMonth(
            subjectId: Long,
            startDate: String,
            endDate: String
        ): Flow<List<AttendanceLog>> = emptyFlow()
        override fun observeAllSchedules(): Flow<List<WeeklySchedule>> = emptyFlow()
        override fun observeSchedulesForDay(dayOfWeek: Int): Flow<List<WeeklySchedule>> = emptyFlow()
        override suspend fun addSubject(
            name: String,
            targetPercentage: Float,
            initialAttended: Int,
            initialTotal: Int,
            initialCancelled: Int
        ): Long = 1L
        override suspend fun updateSubject(subject: Subject) = Unit
        override suspend fun deleteSubject(subject: Subject) = Unit
        override suspend fun addSchedule(
            dayOfWeek: Int,
            subjectId: Long,
            startTime: String,
            endTime: String
        ): Long = 1L
        override suspend fun updateSchedule(schedule: WeeklySchedule) = Unit
        override suspend fun deleteSchedule(schedule: WeeklySchedule) = Unit
        override suspend fun recordAttendance(
            subjectId: Long,
            date: String,
            startTime: String,
            endTime: String,
            status: AttendanceStatus,
            isExtra: Boolean,
            scheduleSlotId: Long?
        ): Long = 1L
        override suspend fun markSlotAttendance(
            subjectId: Long,
            date: String,
            startTime: String,
            endTime: String,
            status: AttendanceStatus,
            existingLogId: Long?,
            isExtra: Boolean,
            scheduleSlotId: Long?
        ): Long = 1L
        override suspend fun updateLogStatus(logId: Long, newStatus: AttendanceStatus) = Unit
        override suspend fun deleteLog(log: AttendanceLog) = Unit

        override suspend fun saveImportedTimetable(
            entries: List<ImportedTimetableEntry>
        ): ImportSaveResult {
            savedBatches += entries
            return ImportSaveResult(
                subjectsCreated = entries.map { it.subjectName }.distinct().size,
                schedulesSaved = entries.size
            )
        }

        override suspend fun exportBackupPayload(
            appVersion: String,
            exportedAtEpochMillis: Long
        ): BackupPayload = BackupPayload(1, appVersion, exportedAtEpochMillis, emptyList(), emptyList(), emptyList())

        override suspend fun restoreBackup(validated: ValidatedBackupData) = Unit
    }
}
