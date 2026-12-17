package com.hariom.attendancetracker.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Local Room database storing subjects, individual attendance logs, and weekly schedules.
 */
@Database(
    entities = [
        Subject::class,
        AttendanceLog::class,
        WeeklySchedule::class
    ],
    version = 2,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AttendanceDatabase : RoomDatabase() {
    abstract fun subjectDao(): SubjectDao
    abstract fun attendanceLogDao(): AttendanceLogDao
    abstract fun weeklyScheduleDao(): WeeklyScheduleDao

    companion object {
        private const val DATABASE_NAME = "attendance_tracker.db"

        /**
         * Preserves existing user data when upgrading from schema v1 to v2 by adding
         * baseline counter columns to `subjects` and extra/slot columns to `attendance_logs`.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE subjects ADD COLUMN initialAttended INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE subjects ADD COLUMN initialTotal INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE subjects ADD COLUMN initialCancelled INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE attendance_logs ADD COLUMN isExtra INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE attendance_logs ADD COLUMN scheduleSlotId INTEGER"
                )
            }
        }

        @Volatile
        private var instance: AttendanceDatabase? = null

        fun getInstance(context: Context): AttendanceDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AttendanceDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
