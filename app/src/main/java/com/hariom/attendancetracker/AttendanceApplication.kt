package com.hariom.attendancetracker

import android.app.Application
import com.hariom.attendancetracker.data.local.AttendanceDatabase
import com.hariom.attendancetracker.data.remote.GeminiTimetableScannerService
import com.hariom.attendancetracker.data.remote.TimetableScannerService
import com.hariom.attendancetracker.data.repository.AttendanceRepository
import com.hariom.attendancetracker.data.repository.RoomAttendanceRepository

/**
 * Application entry point providing lazy access to the local Room database and repository.
 */
class AttendanceApplication : Application() {
    val database: AttendanceDatabase by lazy {
        AttendanceDatabase.getInstance(this)
    }

    val repository: AttendanceRepository by lazy {
        RoomAttendanceRepository(database)
    }

    val timetableScannerService: TimetableScannerService by lazy {
        GeminiTimetableScannerService()
    }
}
