package com.hariom.attendancetracker.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Data access object for [WeeklySchedule] timetable slots.
 */
@Dao
interface WeeklyScheduleDao {
    @Query("SELECT * FROM weekly_schedule ORDER BY dayOfWeek ASC, startTime ASC")
    fun observeAllSchedules(): Flow<List<WeeklySchedule>>

    @Query("SELECT * FROM weekly_schedule ORDER BY dayOfWeek ASC, startTime ASC")
    suspend fun getAllSchedules(): List<WeeklySchedule>

    @Query("SELECT * FROM weekly_schedule WHERE id = :scheduleId")
    suspend fun getScheduleById(scheduleId: Long): WeeklySchedule?

    @Query("SELECT * FROM weekly_schedule WHERE dayOfWeek = :dayOfWeek ORDER BY startTime ASC")
    fun observeSchedulesForDay(dayOfWeek: Int): Flow<List<WeeklySchedule>>

    @Query("SELECT * FROM weekly_schedule WHERE subjectId = :subjectId ORDER BY dayOfWeek ASC, startTime ASC")
    fun observeSchedulesForSubject(subjectId: Long): Flow<List<WeeklySchedule>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSchedule(schedule: WeeklySchedule): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSchedules(schedules: List<WeeklySchedule>)

    @Update
    suspend fun updateSchedule(schedule: WeeklySchedule)

    @Delete
    suspend fun deleteSchedule(schedule: WeeklySchedule)

    @Query("DELETE FROM weekly_schedule")
    suspend fun deleteAllSchedules()
}
