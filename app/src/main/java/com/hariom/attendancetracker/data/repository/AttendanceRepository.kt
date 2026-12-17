package com.hariom.attendancetracker.data.repository

import com.hariom.attendancetracker.data.backup.BackupPayload
import com.hariom.attendancetracker.data.backup.ValidatedBackupData
import com.hariom.attendancetracker.data.local.AttendanceLog
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.Subject
import com.hariom.attendancetracker.data.local.WeeklySchedule
import kotlinx.coroutines.flow.Flow

/**
 * Verified timetable entry ready to be persisted into local subjects and weekly schedule tables.
 */
data class ImportedTimetableEntry(
    val subjectName: String,
    val dayOfWeek: Int,
    val startTime: String,
    val endTime: String
)

/**
 * Summary of subjects and weekly slots created during a confirmed timetable import.
 */
data class ImportSaveResult(
    val subjectsCreated: Int,
    val schedulesSaved: Int
)

/**
 * Abstraction over local persistence for subjects, attendance logs, and weekly schedules.
 */
interface AttendanceRepository {
    fun observeAllSubjects(): Flow<List<Subject>>
    fun observeAllLogs(): Flow<List<AttendanceLog>>
    fun observeLogsForDate(date: String): Flow<List<AttendanceLog>>
    fun observeLogsForSubjectInMonth(
        subjectId: Long,
        startDate: String,
        endDate: String
    ): Flow<List<AttendanceLog>>
    fun observeAllSchedules(): Flow<List<WeeklySchedule>>
    fun observeSchedulesForDay(dayOfWeek: Int): Flow<List<WeeklySchedule>>

    suspend fun addSubject(
        name: String,
        targetPercentage: Float,
        initialAttended: Int = 0,
        initialTotal: Int = 0,
        initialCancelled: Int = 0
    ): Long
    suspend fun updateSubject(subject: Subject)
    suspend fun deleteSubject(subject: Subject)

    suspend fun addSchedule(
        dayOfWeek: Int,
        subjectId: Long,
        startTime: String,
        endTime: String
    ): Long

    suspend fun updateSchedule(schedule: WeeklySchedule)

    suspend fun deleteSchedule(schedule: WeeklySchedule)

    suspend fun recordAttendance(
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String,
        status: AttendanceStatus,
        isExtra: Boolean = false,
        scheduleSlotId: Long? = null
    ): Long

    suspend fun markSlotAttendance(
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String,
        status: AttendanceStatus,
        existingLogId: Long? = null,
        isExtra: Boolean = false,
        scheduleSlotId: Long? = null
    ): Long

    suspend fun updateLogStatus(logId: Long, newStatus: AttendanceStatus)
    suspend fun deleteLog(log: AttendanceLog)

    suspend fun saveImportedTimetable(entries: List<ImportedTimetableEntry>): ImportSaveResult

    suspend fun exportBackupPayload(
        appVersion: String,
        exportedAtEpochMillis: Long = System.currentTimeMillis()
    ): BackupPayload

    suspend fun restoreBackup(validated: ValidatedBackupData)
}
