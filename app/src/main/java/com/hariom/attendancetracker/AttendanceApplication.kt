package com.hariom.attendancetracker

import android.app.Application
import com.hariom.attendancetracker.data.local.ApiKeyStore
import com.hariom.attendancetracker.data.local.AttendanceDatabase
import com.hariom.attendancetracker.data.local.AttendanceStatus
import com.hariom.attendancetracker.data.local.SharedPrefsApiKeyStore
import com.hariom.attendancetracker.data.remote.GeminiTimetableScannerService
import com.hariom.attendancetracker.data.remote.TimetableScannerService
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.RoomAttendanceRepository
import com.hariom.attendancetracker.notifications.AttendanceNotificationHelper
import com.hariom.attendancetracker.notifications.ClassAlarmScheduler
import com.hariom.attendancetracker.notifications.ClassAlarmTimeCalculator
import com.hariom.attendancetracker.notifications.TimetableAlarmScheduler
import com.hariom.attendancetracker.widget.PendingClassesWidget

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
            weeklyScheduleDao = database.weeklyScheduleDao(),
            attendanceLogDao = database.attendanceLogDao()
        )
    }

    val repository: AttendanceRepository by lazy {
        RoomAttendanceRepository(
            database = database,
            alarmScheduler = alarmScheduler,
            onAttendanceChanged = {
                PendingClassesWidget.refreshAll(this)
            },
            onSlotAnswered = { subjectId, date, startTime, endTime, status ->
                if (status != AttendanceStatus.PENDING) {
                    val notificationId = ClassAlarmTimeCalculator.notificationIdForOccurrence(
                        subjectId = subjectId,
                        date = date,
                        startTime = startTime,
                        endTime = endTime
                    )
                    AttendanceNotificationHelper.dismissNotification(this, notificationId)
                }
            },
            onCancelAllNotifications = { oldLogs ->
                AttendanceNotificationHelper.dismissAllNotifications(this, oldLogs)
            }
        )
    }

    val timetableScannerService: TimetableScannerService by lazy {
        GeminiTimetableScannerService()
    }

    val apiKeyStore: ApiKeyStore by lazy {
        SharedPrefsApiKeyStore(
            context = this,
            defaultSeedKey = BuildConfig.GEMINI_API_KEY
        )
    }

    override fun onCreate() {
        super.onCreate()
        AttendanceNotificationHelper.ensureNotificationChannel(this)
    }
}
