package com.hariom.attendancetracker

import android.app.Application
import com.hariom.attendancetracker.data.local.AttendanceDatabase
import com.hariom.attendancetracker.data.remote.GeminiTimetableScannerService
import com.hariom.attendancetracker.data.remote.TimetableScannerService
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.RoomAttendanceRepository
import com.hariom.attendancetracker.notifications.AttendanceNotificationHelper
import com.hariom.attendancetracker.notifications.ClassAlarmScheduler
import com.hariom.attendancetracker.notifications.TimetableAlarmScheduler

/**
 * Application entry point providing lazy access to the local Room database, repository,
 * and class-end alarm scheduler.
 */
class AttendanceApplication : Application() {
    val database: AttendanceDatabase by lazy {
        AttendanceDatabase.getInstance(this)
    }

    val alarmScheduler: TimetableAlarmScheduler by lazy {
        ClassAlarmScheduler(
            context = this,
            weeklyScheduleDao = database.weeklyScheduleDao()
        )
    }

    val repository: AttendanceRepository by lazy {
        RoomAttendanceRepository(
            database = database,
            alarmScheduler = alarmScheduler
        )
    }

    val timetableScannerService: TimetableScannerService by lazy {
        GeminiTimetableScannerService()
    }

    override fun onCreate() {
        super.onCreate()
        AttendanceNotificationHelper.ensureNotificationChannel(this)
    }
}
