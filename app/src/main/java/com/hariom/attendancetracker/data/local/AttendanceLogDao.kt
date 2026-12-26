package com.hariom.attendancetracker.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Projection of a pending [AttendanceLog] joined with its [Subject.name] for widget display.
 */
data class PendingAttendanceItem(
    val logId: Long,
    val subjectId: Long,
    val subjectName: String,
    val date: String,
    val startTime: String,
    val endTime: String,
    val isExtra: Boolean = false,
    val scheduleSlotId: Long? = null
)

/**
 * Data access object for [AttendanceLog] entries.
 */
@Dao
interface AttendanceLogDao {
    @Query("SELECT * FROM attendance_logs ORDER BY date DESC, startTime DESC, id DESC")
    fun observeAllLogs(): Flow<List<AttendanceLog>>

    @Query("SELECT * FROM attendance_logs ORDER BY date ASC, startTime ASC, id ASC")
    suspend fun getAllLogs(): List<AttendanceLog>

    @Query("SELECT * FROM attendance_logs WHERE subjectId = :subjectId ORDER BY date DESC, startTime DESC, id DESC")
    fun observeLogsForSubject(subjectId: Long): Flow<List<AttendanceLog>>

    @Query("SELECT * FROM attendance_logs WHERE subjectId = :subjectId")
    suspend fun getLogsForSubject(subjectId: Long): List<AttendanceLog>

    @Query("SELECT * FROM attendance_logs WHERE date = :date ORDER BY startTime ASC, id ASC")
    fun observeLogsForDate(date: String): Flow<List<AttendanceLog>>

    @Query(
        """
        SELECT * FROM attendance_logs
        WHERE subjectId = :subjectId AND date >= :startDate AND date <= :endDate
        ORDER BY date ASC, startTime ASC, id ASC
        """
    )
    fun observeLogsForSubjectInMonth(
        subjectId: Long,
        startDate: String,
        endDate: String
    ): Flow<List<AttendanceLog>>

    @Query(
        """
        SELECT attendance_logs.id AS logId,
               attendance_logs.subjectId AS subjectId,
               subjects.name AS subjectName,
               attendance_logs.date AS date,
               attendance_logs.startTime AS startTime,
               attendance_logs.endTime AS endTime,
               attendance_logs.isExtra AS isExtra,
               attendance_logs.scheduleSlotId AS scheduleSlotId
        FROM attendance_logs
        INNER JOIN subjects ON subjects.id = attendance_logs.subjectId
        WHERE attendance_logs.date = :date AND attendance_logs.status = :status
        ORDER BY attendance_logs.startTime ASC, attendance_logs.id ASC
        """
    )
    fun observePendingItemsForDate(
        date: String,
        status: AttendanceStatus = AttendanceStatus.PENDING
    ): Flow<List<PendingAttendanceItem>>

    @Query(
        """
        SELECT attendance_logs.id AS logId,
               attendance_logs.subjectId AS subjectId,
               subjects.name AS subjectName,
               attendance_logs.date AS date,
               attendance_logs.startTime AS startTime,
               attendance_logs.endTime AS endTime,
               attendance_logs.isExtra AS isExtra,
               attendance_logs.scheduleSlotId AS scheduleSlotId
        FROM attendance_logs
        INNER JOIN subjects ON subjects.id = attendance_logs.subjectId
        WHERE attendance_logs.date = :date AND attendance_logs.status = :status
        ORDER BY attendance_logs.startTime ASC, attendance_logs.id ASC
        """
    )
    suspend fun getPendingItemsForDate(
        date: String,
        status: AttendanceStatus = AttendanceStatus.PENDING
    ): List<PendingAttendanceItem>

    @Query("SELECT * FROM attendance_logs WHERE id = :logId")
    suspend fun getLogById(logId: Long): AttendanceLog?

    @Query("SELECT * FROM attendance_logs WHERE isExtra = 1 AND status = :status")
    suspend fun getPendingExtraLogs(
        status: AttendanceStatus = AttendanceStatus.PENDING
    ): List<AttendanceLog>

    @Query(
        """
        SELECT * FROM attendance_logs
        WHERE scheduleSlotId = :scheduleSlotId AND date = :date AND isExtra = 0
        ORDER BY id DESC
        LIMIT 1
        """
    )
    suspend fun findLogForScheduleSlotAndDate(
        scheduleSlotId: Long,
        date: String
    ): AttendanceLog?

    @Query(
        """
        SELECT * FROM attendance_logs
        WHERE subjectId = :subjectId AND date = :date AND startTime = :startTime AND endTime = :endTime AND isExtra = 0
        ORDER BY id DESC
        LIMIT 1
        """
    )
    suspend fun findLogForSlot(
        subjectId: Long,
        date: String,
        startTime: String,
        endTime: String
    ): AttendanceLog?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: AttendanceLog): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLogs(logs: List<AttendanceLog>)

    @Update
    suspend fun updateLog(log: AttendanceLog)

    @Delete
    suspend fun deleteLog(log: AttendanceLog)

    @Query("DELETE FROM attendance_logs")
    suspend fun deleteAllLogs()
}
