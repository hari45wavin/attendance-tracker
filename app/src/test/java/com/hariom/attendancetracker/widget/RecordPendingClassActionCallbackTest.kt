package com.hariom.attendancetracker.widget

import com.hariom.attendancetracker.data.backup.BackupPayload
import com.hariom.attendancetracker.data.backup.ValidatedBackupData
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.ImportSaveResult
import com.hariom.attendancetracker.data.repository.ImportedTimetableEntry
import com.hariom.attendancetracker.notifications.ClassAlarmTimeCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordPendingClassActionCallbackTest {

    @Test
    fun handleWidgetAction_updatesRoomCancelsMatchingNotificationAndRefreshesWidget() = runTest {
        var recordedLogId: Long? = null
        var recordedStatus: AttendanceStatus? = null
        var cancelledNotificationId: Int? = null
        var widgetRefreshed = false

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
                recordedLogId = existingLogId
                recordedStatus = status
                return existingLogId ?: 1L
            }
            override suspend fun updateLogStatus(logId: Long, newStatus: AttendanceStatus) = Unit
            override suspend fun deleteLog(log: AttendanceLog) = Unit
            override suspend fun saveImportedTimetable(entries: List<ImportedTimetableEntry>): ImportSaveResult =
                ImportSaveResult(0, 0)
            override suspend fun exportBackupPayload(appVersion: String, exportedAtEpochMillis: Long): BackupPayload =
                BackupPayload(1, appVersion, exportedAtEpochMillis, emptyList(), emptyList(), emptyList())
            override suspend fun restoreBackup(validated: ValidatedBackupData) = Unit
        }

        val callback = RecordPendingClassActionCallback()
        callback.handleWidgetAction(
            repository = fakeRepo,
            logId = 99L,
            subjectId = 5L,
            date = "2026-12-17",
            startTime = "09:00",
            endTime = "10:00",
            status = AttendanceStatus.PRESENT,
            cancelNotification = { cancelledNotificationId = it },
            refreshWidget = { widgetRefreshed = true }
        )

        assertEquals(99L, recordedLogId)
        assertEquals(AttendanceStatus.PRESENT, recordedStatus)
        assertEquals(
            ClassAlarmTimeCalculator.notificationIdForOccurrence(5L, "2026-12-17", "09:00", "10:00"),
            cancelledNotificationId
        )
        assertTrue(widgetRefreshed)
    }
}
