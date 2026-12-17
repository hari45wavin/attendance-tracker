package com.hariom.attendancetracker.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Records an individual class occurrence for a [Subject] on a specific calendar date.
 *
 * @property date ISO-8601 date string (`YYYY-MM-DD`).
 * @property startTime 24-hour time string (`HH:mm`).
 * @property endTime 24-hour time string (`HH:mm`).
 * @property isExtra True when the log represents an extra/unscheduled class outside the weekly timetable.
 * @property scheduleSlotId Nullable reference to the originating [WeeklySchedule.id] when logged from a recurring slot.
 */
@Entity(
    tableName = "attendance_logs",
    foreignKeys = [
        ForeignKey(
            entity = Subject::class,
            parentColumns = ["id"],
            childColumns = ["subjectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["date"])
    ]
)
data class AttendanceLog(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val subjectId: Long,
    val date: String,
    val startTime: String,
    val endTime: String,
    val status: AttendanceStatus = AttendanceStatus.PENDING,
    @ColumnInfo(defaultValue = "0")
    val isExtra: Boolean = false,
    val scheduleSlotId: Long? = null
)
