package com.hariom.attendancetracker.data.local

/**
 * Attendance state for a single scheduled or logged class session.
 */
enum class AttendanceStatus {
    PENDING,
    PRESENT,
    ABSENT,
    CANCELLED
}
