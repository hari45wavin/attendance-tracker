package com.hariom.attendancetracker.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * Local Room database storing subjects, individual attendance logs, and weekly schedules.
 */
@Database(
    entities = [
        Subject::class,
        AttendanceLog::class,
        WeeklySchedule::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AttendanceDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun attendanceLogDao(): AttendanceLogDao
    abstract fun weeklyScheduleDao(): WeeklyScheduleDao

    companion object {
        private const val DATABASE_NAME = "attendance_tracker.db"

        @Volatile
        private var instance: AttendanceDatabase? = null

        fun getInstance(context: Context): AttendanceDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AttendanceDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }
        }
    }
}
