package com.hariom.attendancetracker.notifications

import com.hariom.attendancetracker.data.backup.BackupPayload
import com.hariom.attendancetracker.data.backup.ValidatedBackupData
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.ImportSaveResult
import com.hariom.attendancetracker.data.repository.ImportedTimetableEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AttendanceActionReceiverTest {

    @Test
    fun handleActionInBackground_updatesRoomAndDismissesNotification() = runTest {
        val recordedCalls = mutableListOf<Triple<Long, String, AttendanceStatus>>()
        var dismissed = false

        val fakeRepo = object : AttendanceRepository {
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
            override suspend fun addSchedule(dayOfWeek: Int, subjectId: Long, startTime: String, endTime: String): Long = 1L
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
            ): Long {
                recordedCalls += Triple(subjectId, "$date $startTime-$endTime", status)
                return 42L
            }
            override suspend fun updateLogStatus(logId: Long, newStatus: AttendanceStatus) = Unit
            override suspend fun deleteLog(log: AttendanceLog) = Unit
            override suspend fun saveImportedTimetable(entries: List<ImportedTimetableEntry>): ImportSaveResult =
                ImportSaveResult(0, 0)
            override suspend fun exportBackupPayload(appVersion: String, exportedAtEpochMillis: Long): BackupPayload =
                BackupPayload(1, appVersion, exportedAtEpochMillis, emptyList(), emptyList(), emptyList())
            override suspend fun restoreBackup(validated: ValidatedBackupData) = Unit
        }

        val receiver = AttendanceActionReceiver()
        receiver.handleActionInBackground(
            repository = fakeRepo,
            subjectId = 7L,
            date = "2026-12-17",
            startTime = "14:00",
            endTime = "15:00",
            status = AttendanceStatus.CANCELLED,
            dismissNotification = { dismissed = true }
        )

        assertEquals(1, recordedCalls.size)
        assertEquals(7L, recordedCalls[0].first)
        assertEquals("2026-12-17 14:00-15:00", recordedCalls[0].second)
        assertEquals(AttendanceStatus.CANCELLED, recordedCalls[0].third)
        assertTrue(dismissed)
    }
}
