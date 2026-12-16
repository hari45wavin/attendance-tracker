package com.hariom.attendancetracker.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Data access object for [AttendanceLog] entries.
 */
@Dao
interface AttendanceLogDao {
    @Query("SELECT * FROM attendance_logs ORDER BY date DESC, startTime DESC, id DESC")
    fun observeAllLogs(): Flow<List<AttendanceLog>>

    @Query("SELECT * FROM attendance_logs WHERE subjectId = :subjectId ORDER BY date DESC, startTime DESC, id DESC")
    fun observeLogsForSubject(subjectId: Long): Flow<List<AttendanceLog>>

    @Query("SELECT * FROM attendance_logs WHERE date = :date ORDER BY startTime ASC, id ASC")
    fun observeLogsForDate(date: String): Flow<List<AttendanceLog>>

    @Query("SELECT * FROM attendance_logs WHERE id = :logId")
    suspend fun getLogById(logId: Long): AttendanceLog?

    @Query(
        """
        SELECT * FROM attendance_logs
        WHERE subjectId = :subjectId AND date = :date AND startTime = :startTime AND endTime = :endTime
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

    @Update
    suspend fun updateLog(log: AttendanceLog)

    @Delete
    suspend fun deleteLog(log: AttendanceLog)
}
