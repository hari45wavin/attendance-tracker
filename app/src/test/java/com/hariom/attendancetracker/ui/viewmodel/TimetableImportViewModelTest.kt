package com.hariom.attendancetracker.ui.viewmodel

import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.data.remote.ExtractedClassSlot
import com.hariom.attendancetracker.data.remote.TimetableFilePayload
import com.hariom.attendancetracker.data.remote.TimetableScannerService
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.ImportSaveResult
import com.hariom.attendancetracker.data.repository.ImportedTimetableEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimetableImportViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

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
        val fakeScanner = object : TimetableScannerService {
            override suspend fun extractTimetable(
                file: TimetableFilePayload,
                apiKey: String
            ): List<ExtractedClassSlot> = listOf(
                ExtractedClassSlot("Data Structures", 1, "09:00", "10:00"),
                ExtractedClassSlot("Lunch Hallucination", 1, "12:00", "13:00")
            )
        }
        val recordingRepo = RecordingAttendanceRepository()
        val viewModel = TimetableImportViewModel(
            scannerService = fakeScanner,
            repository = recordingRepo,
            initialApiKey = "gemini-key"
        )

        viewModel.onFileSelected(
            TimetableFilePayload("tt.png", "image/png", byteArrayOf(1, 2, 3))
        )
        viewModel.extractTimetable()
        advanceUntilIdle()

        // Must NOT save directly to the database after JSON returns
        assertEquals(0, recordingRepo.savedBatches.size)
        val staged = viewModel.uiState.value.draftSlots
        assertEquals(2, staged.size)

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
        val fakeScanner = object : TimetableScannerService {
            override suspend fun extractTimetable(
                file: TimetableFilePayload,
                apiKey: String
            ): List<ExtractedClassSlot> = listOf(
                ExtractedClassSlot("Physics", 4, "14:00", "13:00")
            )
        }
        val recordingRepo = RecordingAttendanceRepository()
        val viewModel = TimetableImportViewModel(
            scannerService = fakeScanner,
            repository = recordingRepo,
            initialApiKey = "gemini-key"
        )

        viewModel.onFileSelected(
            TimetableFilePayload("tt.pdf", "application/pdf", byteArrayOf(1, 2, 3))
        )
        viewModel.extractTimetable()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.canConfirmSave)
        viewModel.confirmAndSaveToDevice()
        advanceUntilIdle()

        assertEquals(0, recordingRepo.savedBatches.size)
        assertNotNull(viewModel.uiState.value.errorMessage)
    }

    private class RecordingAttendanceRepository : AttendanceRepository {
        val savedBatches = mutableListOf<List<ImportedTimetableEntry>>()

        override fun observeAllSubjects(): Flow<List<Subject>> = emptyFlow()
        override fun observeAllLogs(): Flow<List<AttendanceLog>> = emptyFlow()
        override fun observeLogsForDate(date: String): Flow<List<AttendanceLog>> = emptyFlow()
        override fun observeAllSchedules(): Flow<List<WeeklySchedule>> = emptyFlow()
        override fun observeSchedulesForDay(dayOfWeek: Int): Flow<List<WeeklySchedule>> = emptyFlow()
        override suspend fun addSubject(name: String, targetPercentage: Float): Long = 1L
        override suspend fun updateSubject(subject: Subject) = Unit
        override suspend fun deleteSubject(subject: Subject) = Unit
        override suspend fun addSchedule(
            dayOfWeek: Int,
            subjectId: Long,
            startTime: String,
            endTime: String
        ): Long = 1L
        override suspend fun deleteSchedule(schedule: WeeklySchedule) = Unit
        override suspend fun recordAttendance(
            subjectId: Long,
            date: String,
            startTime: String,
            endTime: String,
            status: AttendanceStatus
        ): Long = 1L
        override suspend fun markSlotAttendance(
            subjectId: Long,
            date: String,
            startTime: String,
            endTime: String,
            status: AttendanceStatus,
            existingLogId: Long?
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
    }
}
