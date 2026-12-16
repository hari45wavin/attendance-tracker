package com.hariom.attendancetracker.data.local

import androidx.room.TypeConverter

/**
 * Room type converters for persisting domain enums.
 */
class Converters {
    @TypeConverter
    fun fromAttendanceStatus(status: AttendanceStatus): String = status.name

    @TypeConverter
    fun toAttendanceStatus(value: String): AttendanceStatus =
        AttendanceStatus.entries.firstOrNull { it.name == value } ?: AttendanceStatus.PENDING
}
